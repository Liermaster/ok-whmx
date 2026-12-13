package cn.wuhua.daybook;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import java.util.ArrayList;
import java.util.List;

/** The tea carousel is open before any card has a quantity or a confirm button. */
final class TeaShelf {
  private final Runner runner;
  private final Vision vision;
  private final String tea;

  TeaShelf(Runner runner, String tea) {
    this.runner = runner;
    this.vision = runner.v;
    this.tea = tea;
  }

  private boolean jade(int pixel) {
    int r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
    return r < 50 && g > r + 19 && g < 110 && Math.abs(g - b) < 29;
  }

  private boolean paper(int pixel) {
    int r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
    return r > 160 && g > 150 && b > 120 && r > b + 7 && Math.abs(r - g) < 34;
  }

  List<Rect> labels() {
    List<Rect> found = new ArrayList<>();
    int start = -1, last = -1;
    float sx=vision.unitX(),sy=vision.unitY();
    int top=720-Math.round(322*sy),bottom=720-Math.round(193*sy);
    int above=720-Math.round(331*sy),below=720-Math.round(178*sy);
    for (int x = 0; x <= 1280; x++) {
      int[] p = vision.pixels;
      boolean strip = x < 1280 && jade(p[top * 1280 + x]) && jade(p[bottom * 1280 + x])
          && paper(p[above * 1280 + x]) && paper(p[below * 1280 + x]);
      if (strip) {
        if (start < 0) start = x;
        last = x;
      } else if (start >= 0 && (x - last > 7 || x == 1280)) {
        // Selection sparkles can interrupt a nameplate with a narrow bright stroke.
        int width = last + 1 - start;
        if (width >= 73*sx && width <= 99*sx) found.add(new Rect(start, top-3, last + 1, bottom+6));
        start = -1;
      }
    }
    return found;
  }

  boolean visible() {
    return !labels().isEmpty();
  }

  private Rect target(List<Rect> labels) throws Exception {
    for (Rect label : labels) {
      if (label.centerX() < 80 || label.centerX() > 1168) continue;
      Rect area = new Rect(label.left - 10,386,label.right + 10,548);
      if (vision.match("cup_" + tea, area) != null) return label;
    }
    for (Rect label : labels) {
      if (label.centerX() >= 80 && label.centerX() <= 1168 &&
          (Vision.norm(tea).equals(readName(label))||Vision.norm(tea).equals(vertical(label))))return label;
    }
    return null;
  }

  // Read the gold lettering in visual row order for teas without a picture in the catalog.
  private String vertical(Rect label)throws Exception{
    StringBuilder text=new StringBuilder();
    for(Ocr.Word word:vision.words(label))text.append(Vision.norm(word.text));
    return text.toString();
  }

  String leaf(Rect label,java.util.Set<String> known)throws Exception{
    String name=readName(label);
    if(known.contains(name))return name;
    Rect area=new Rect(Math.max(0,label.left-10),label.top-9,Math.min(1280,label.right+10),label.bottom+15);
    for(String k:known)if(vision.match("cup_"+k,area)!=null)return k;
    name=vertical(label);
    return known.contains(name)?name:"";
  }

  private String readName(Rect label) throws Exception {
    List<Rect> rows = new ArrayList<>();
    Rect row = null;
    for (int y = label.top + 4; y < label.bottom - 4; y++) {
      int left = label.right, right = label.left;
      for (int x = label.left + 2; x < label.right - 2; x++) {
        int p = vision.pixels[y * 1280 + x];
        if (Color.red(p) < 143 || Color.green(p) < 126 || Color.red(p) + 2 < Color.green(p)) continue;
        left = Math.min(left, x); right = x + 1;
      }
      if (right <= left) continue;
      if (row == null || y > row.bottom + 3) {
        row = new Rect(left,y,right,y+1); rows.add(row);
      } else row.union(left,y,right,y+1);
    }
    if (rows.isEmpty()) return "";
    int width = 8;
    for (Rect line : rows) width += 5 + line.width() * 40 / line.height();
    Bitmap ribbon = Bitmap.createBitmap(width,48,Bitmap.Config.ARGB_8888);
    try {
      Canvas canvas = new Canvas(ribbon); canvas.drawColor(Color.rgb(5,54,50));
      int x = 4;
      for (Rect line : rows) {
        int end = x + line.width() * 40 / line.height();
        canvas.drawBitmap(vision.image,line,new Rect(x,4,end,44),null); x = end + 5;
      }
      return Vision.norm(vision.ocr.line(ribbon));
    } finally { ribbon.recycle(); }
  }

  Point confirm(Rect label) throws Exception {
    if (label == null) return null;
    Rect button = new Rect(Math.max(0,label.left-35),720-Math.round(79*vision.unitY()),Math.min(1280,label.right+133),715);
    Point hit = vision.match("tea_queren",button);
    return hit == null ? runner.exact("确认",button) : hit;
  }

  Point selected() throws Exception {
    return confirm(target(labels()));
  }

  int selectMaximum() throws Exception {
    runner.progress("选择" + tea + "的最大份数");
    int before = -1, previous = -1, stable = 0, receipts = 0;
    long settleUntil = 0, started = runner.elapsed();
    while (runner.elapsed() - started < 20000) {
      runner.watch();
      Point card = selected();
      if (card == null) { stable = 0; continue; }
      Rect counter = new Rect(card.x-23, 596, card.x+24, 648);
      int n = runner.number(counter);
      long now = runner.elapsed();
      if (n < 1 || n > 99 || now < settleUntil) { stable = 0; continue; }
      stable = n == previous ? stable + 1 : 1;
      previous = n;
      if (stable < 2) continue;
      // If the value already matched the cap, repeat the idempotent selector once.
      if (receipts > 0 && (n != before || receipts >= 2)) return n;
      Rect area = new Rect(card.x+73, 601, Math.min(1280, card.x+122), 651);
      Point max = vision.match("teaMaxQuantity", area);
      if (max == null) max = runner.exact("最大", area);
      if (max == null) continue;
      if (receipts == 0) before = n;
      if (SweepResult.tapNavigation(runner, max)) receipts++;
      settleUntil = runner.elapsed() + 850;
      stable = 0;
    }
    throw new Exception("未能核对" + tea + "的最大份数");
  }

  int[] sample() {
    int[] result = new int[68 * 8]; int i = 0;
    for (int y = 404; y <= 516; y += 16)
      for (int x = 152; x <= 1224; x += 16) result[i++] = vision.pixels[y * 1280 + x];
    return result;
  }

  boolean same(int[] a, int[] b) {
    if (a == null || b == null) return false;
    int changed = 0;
    for (int i = 0; i < a.length; i++) {
      int d = Math.abs(Color.red(a[i])-Color.red(b[i])) + Math.abs(Color.green(a[i])-Color.green(b[i]))
          + Math.abs(Color.blue(a[i])-Color.blue(b[i]));
      if (d > 48) changed++;
    }
    return changed < a.length / 24;
  }

  Point choose() throws Exception {
    runner.progress("滑动茶单，寻找" + tea);
    int[] previous = null, beforeSwipe = null;
    boolean forward = true;
    int stationary = 0;
    long nextTap = 0, started=runner.elapsed();
    while (runner.elapsed()-started<90000) {
      runner.watch();
      List<Rect> labels = labels();
      if (labels.isEmpty()) {
        previous = null;
        if (runner.first(Runner.MODAL,"茶叶不足","今日品茗次数已用尽","今日饮茶次数已用尽") != null)
          return null;
        continue;
      }
      int[] current = sample();
      boolean settled = same(previous,current);
      previous = current;
      if (!settled) continue;
      Rect leaf = target(labels);
      if (leaf != null) {
        Point ready = confirm(leaf);
        if (ready != null) return ready;
        if (runner.elapsed() >= nextTap) {
          runner.navigate(new Point(leaf.centerX(),leaf.centerY()));
          nextTap = runner.elapsed() + 1100;
        }
        continue;
      }
      if (beforeSwipe != null) {
        stationary = same(beforeSwipe,current) ? stationary + 1 : 0;
        if (stationary >= 2) { forward = !forward; stationary = 0; }
      }
      beforeSwipe = current;
      int from = forward ? 860 : 490, to = forward ? 490 : 860;
      runner.swipe(from,480,to,480);
      runner.sleep(550);
      previous = null;
    }
    throw new Exception("未在茶单中确认"+tea+"，未提交品茗");
  }
}
