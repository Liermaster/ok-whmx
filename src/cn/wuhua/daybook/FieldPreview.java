package cn.wuhua.daybook;

import android.graphics.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

final class FieldPreview {
  static final Rect CONTROLS = new Rect(0, 577, 293, 716);
  private static final int[] HOURS = {4, 8, 12, 20};
  private static final Pattern DURATION = Pattern.compile("^(4|8|12|20)(?:小时|小時)$");

  static boolean map(Runner r) throws Exception {
    return r.has("fieldMapTitle") || r.menu(new Rect(64, 5, 220, 68), "通识外勤") != null;
  }

  // Do not search the full image for “领取”. The lower-left map button
  // is still visible behind the reward sheet, even during its animation.
  static Point receive(Runner r) throws Exception {
    Rect box=r.v.anchored(new Rect(492,495,783,637),640,360);
    Point p=r.v.match("fieldCollect",box);
    if (p==null) p=r.v.match("lingqu_waiqin2",box);
    if (p==null) p=r.v.text("领取",box,true);
    if (p==null || Math.abs(p.x-640)>64*r.v.unitX()) return null;
    return p;
  }

  static Point ready(Runner r) throws Exception {
    if (!map(r)) return null;
    Point p=r.first(CONTROLS,"@fieldReady","=一键领取");
    if(p==null || receive(r)!=null) return null;
    return p;
  }

  static boolean running(Runner r) throws Exception {
    if (!map(r)) return false;
    if (r.menu(CONTROLS, "统一召回", Arrays.asList("统一外勤", "统一召回", "一键领取")) != null) return true;
    // A countdown is only meaningful when a map location explicitly labels it as ongoing.
    for (Ocr.Word word : r.v.words(new Rect(12, 71, 1268, 491))) {
      String status = MenuText.clean(word.text);
      if (status.matches("(?:外勤进行中|外勤中)(?:[0-9]{1,6})?")) return true;
    }
    return false;
  }

  static Point dispatch(Runner r) throws Exception {
    Point button = r.tpl("fieldDispatch");
    if (button == null) button = r.v.matchLayout("tongyiwaiqin", CONTROLS);
    if (button == null) button = r.menu(CONTROLS, "统一外勤", Arrays.asList("统一外勤", "统一召回", "一键领取"));
    if (button == null) return null;
    // The dimmed map remains visible behind the preview and reward dialogs.
    int light = 0;
    for (int y = button.y - 10; y <= button.y + 10; y += 3)
      for (int x = button.x - 35; x <= button.x + 35; x += 5) {
        int c = r.v.pixels[y * 1280 + x];
        if (Color.red(c) > 180 && Color.green(c) > 170 && Color.blue(c) > 145) light++;
      }
    if (light < 25) return null;
    return map(r) ? button : null;
  }

  static Point anchor(Runner r) throws Exception {
    Point at = r.tpl("fieldTimeLabel");
    if (at == null) at = r.menu(new Rect(140, 68, 360, 435), "外勤时间");
    return at;
  }

  static int hour(String raw) {
    Matcher m =
        DURATION.matcher(Normalizer.normalize(raw, Normalizer.Form.NFKC).replaceAll("\\s+", ""));
    return m.matches() ? Integer.parseInt(m.group(1)) : -1;
  }

  static FieldPreview read(Runner r, Point anchor) throws Exception {
    if (anchor == null) return null;
    float sx = r.v.unitX(), sy = r.v.unitY();
    if (Math.min(sx, sy) < .985f) {
      FieldPreview fit = read(r, anchor, sx, sy);
      if (fit != null) return fit;
    }
    return read(r, anchor, 1, 1);
  }

  private static FieldPreview read(Runner r, Point anchor, float sx, float sy) throws Exception {
    int[] recognized = new int[4];
    int[] centers = new int[4];
    int selected = -1, valid = 0, highlighted = 0;
    for (int i = 0; i < HOURS.length; i++) {
      int x = centers[i] = anchor.x + Math.round((192 + 188 * i) * sx), y = anchor.y;
      int tw = Math.max(1, Math.round(53 * sx)), th = Math.max(1, Math.round(15 * sy));
      int margin = Math.round(64 * sx) + 1;
      if (x < margin || x >= 1280 - margin || y < th || y + th >= 720) return null;
      int votes = 0;
      for (int dx : new int[] {-63, -57, 53, 61})
        for (int dy : new int[] {-6, 0, 6}) {
          int c = r.v.pixels[(y + Math.round(dy * sy)) * 1280 + x + Math.round(dx * sx)];
          if (Color.green(c) > Color.red(c) + 5 && Color.green(c) > Color.blue(c) + 45) votes++;
        }
      if (votes >= 8) {
        selected = i;
        highlighted++;
      }
      Bitmap tile = Bitmap.createBitmap(r.v.image, x - tw, y - th, 2 * tw, 2 * th + 1);
      try {
        recognized[i] = hour(r.v.ocr.line(tile, .32f, sy / sx));
      } finally {
        tile.recycle();
      }
      if (recognized[i] == HOURS[i]) valid++;
      else if (recognized[i] > 0) return null;
    }
    // An unreadable label can only use its place in the fixed row when the other three agree.
    if (valid < 2 || highlighted > 1) return null;
    return new FieldPreview(anchor, centers, recognized, valid, selected);
  }

  final Point row;
  final int[] centers;
  final int[] recognized;
  final int valid, selected;

  private FieldPreview(Point row, int[] centers, int[] recognized, int valid, int selected) {
    this.row = row;
    this.centers = centers;
    this.recognized = recognized;
    this.valid = valid;
    this.selected = selected;
  }

  Point option(int hours) {
    for (int i = 0; i < HOURS.length; i++)
      if (HOURS[i] == hours && (recognized[i] == hours || valid == 3))
        return new Point(centers[i], row.y);
    return null;
  }

  boolean selected(int hours) {
    return selected >= 0 && HOURS[selected] == hours && option(hours) != null;
  }
}
