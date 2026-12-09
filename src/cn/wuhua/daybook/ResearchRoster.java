package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import java.util.regex.*;

final class ResearchRoster {
  final Runner r;
  final ResearchScreen s;
  final String[] team;

  ResearchRoster(Runner runner, ResearchScreen screen, String[] names) {
    r = runner;
    s = screen;
    team = names;
  }

  int count() throws Exception {
    if (!s.has("counter")) return -1;
    int count = -1;
    double best = .80;
    for (int n = 0; n <= 4; n++) {
      double score = s.score("count" + n, 0, 0, 3);
      if (score > best) {
        best = score;
        count = n;
      }
    }
    if (count >= 0) return count;
    Matcher m = Pattern.compile("([0-4])/4").matcher(s.line(new Rect(571, 665, 631, 711)));
    if (!m.find()) throw new Exception("无法核对初始编队人数");
    return Integer.parseInt(m.group(1));
  }

  boolean cyan(int x, int y) {
    int z = s.v.pixels[1280 * y + x],
        red = Color.red(z),
        green = Color.green(z),
        blue = Color.blue(z);
    return green > 142 && blue > 152 && green - red > 38 && blue - red > 48;
  }

  Point marked() {
    // Selected cards have two long cyan side rails; do not use cyan portrait pixels as a badge.
    for (int top : new int[] {70, 380})
      for (int x = 483; x < 1260; x++) {
        int hits = 0;
        for (int y = top + 13; y < top + 228; y += 10) if (cyan(x, y)) hits++;
        if (hits >= 18) {
          for (int w = 119; w <= 143 && x + w < 1275; w++) {
            int other = 0;
            for (int y = top + 13; y < top + 228; y += 10) if (cyan(x + w, y)) other++;
            if (other >= 17) return new Point(x + w / 2, top + 105);
          }
        }
      }
    return null;
  }

  Point named(String name) throws Exception {
    for (Rect row : new Rect[] {new Rect(479, 309, 1280, 360), new Rect(479, 614, 1280, 665)}) {
      for (Ocr.Word w : s.v.words(row)) {
        if (Vision.norm(w.text).equals(Vision.norm(name))
            && w.box.centerX() > 492
            && w.box.centerX() < 1268) return new Point(w.box.centerX(), w.box.centerY() - 84);
      }
    }
    // The six recorded names also have reference labels taken from the game's own lineup.
    for (int i = 0; i < ResearchProject.DEFAULT.length; i++)
      if (name.equals(ResearchProject.DEFAULT[i])) {
        String key = "listName" + i;
        Vision.Patch p = s.patch(key);
        for (int yy : new int[] {321, 629})
          for (int y = yy - 8; y <= yy + 8; y++) {
            for (int x = 478; x <= 1280 - p.w; x += 2)
              if (p.score(s.v.pixels, x, y) > .83) return new Point(x + p.w / 2, y - 75);
          }
      }
    return null;
  }

  long signature() {
    long h = 13;
    for (int y : new int[] {330, 640})
      for (int x = 495; x < 1260; x += 9) {
        int z = s.v.pixels[y * 1280 + x];
        h = 31 * h + (Color.red(z) > 155 ? 1 : 0) + (Color.green(z) > 155 ? 2 : 0);
      }
    return h;
  }

  String rememberedName = "";
  final int[] portrait = new int[90];

  int average(int x, int y) {
    int red = 0, green = 0, blue = 0;
    for (int dy = -2; dy <= 2; dy += 2)
      for (int dx = -2; dx <= 2; dx += 2) {
        int pixel = s.v.pixels[(y + dy) * 1280 + x + dx];
        red += Color.red(pixel);
        green += Color.green(pixel);
        blue += Color.blue(pixel);
      }
    return Color.rgb(red / 9, green / 9, blue / 9);
  }

  void remember(String name, Point center) {
    rememberedName = name;
    int base = center.y < 350 ? 318 : 626, index = 0;
    for (int dy = 50; dy <= 194; dy += 16)
      for (int dx = -40; dx <= 40; dx += 10) portrait[index++] = average(center.x + dx, base - dy);
  }

  boolean previewMatches(String name) {
    if (!name.equals(rememberedName)) return false;
    // The preview uses the same card art at a larger scale. Sample away from the level,
    // badges and name strip so a custom character and alternate outfits can be verified.
    for (double scale : new double[] {1.08, 1.12, 1.16})
      for (int ox = -6; ox <= 6; ox += 3)
        for (int oy = -6; oy <= 6; oy += 3) {
          int index = 0, error = 0;
          for (int dy = 50; dy <= 194; dy += 16)
            for (int dx = -40; dx <= 40; dx += 10) {
              int a = portrait[index++],
                  b =
                      average(
                          826 + ox + (int) Math.round(dx * scale),
                          436 + oy - (int) Math.round(dy * scale));
              error +=
                  Math.abs(Color.red(a) - Color.red(b))
                      + Math.abs(Color.green(a) - Color.green(b))
                      + Math.abs(Color.blue(a) - Color.blue(b));
            }
          if (error < portrait.length * 3 * 17) return true;
        }
    return false;
  }

  void findAndTap(String name) throws Exception {
    boolean left = true;
    int edges = 0, same = 0;
    for (int turn = 0; turn < 100; turn++) {
      if (!s.roster()) throw new Exception("器者列表已切换，未确认选择");
      Point found = name == null ? marked() : named(name);
      if (found != null) {
        // A tap during carousel inertia only brakes the list. Require the same label at rest.
        r.sleep(170);
        r.shot();
        Point stable = name == null ? marked() : named(name);
        if (stable == null || Math.abs(found.x - stable.x) > 4 || Math.abs(found.y - stable.y) > 5)
          continue;
        if (name != null) remember(name, stable);
        r.touch(stable);
        r.sleep(380);
        r.shot();
        return;
      }
      long before = signature();
      int start = left ? 1000 : 670, end = left ? 670 : 1000;
      r.svc.gesture(
          r.token,
          s.v.sx(start),
          s.v.sy(390),
          s.v.sx(end),
          s.v.sy(390),
          560,
          false,
          s.v.recognizedAt);
      r.sleep(540);
      r.shot();
      same = signature() == before ? same + 1 : 0;
      if (same >= 2) {
        if (++edges == 2) break;
        left = !left;
        same = 0;
      }
    }
    throw new Exception(name == null ? "未找到已有的选中标记" : "器者列表已查找两端，未找到「" + name + "」");
  }

  void changeCount(String name, int before, int after) throws Exception {
    for (int attempt = 0; attempt < 4; attempt++) {
      findAndTap(name);
      for (int settle = 0; settle < 3; settle++) {
        int value = count();
        if (value == after) return;
        if (value >= 0 && value != before) throw new Exception("编队人数发生意外变化");
        r.sleep(210);
        r.shot();
      }
    }
    throw new Exception(name == null ? "未确认取消原有选择" : "未确认已选中「" + name + "」");
  }

  boolean selected(Point center) {
    int top = center.y < 356 ? 70 : 380;
    boolean left = false, right = false;
    for (int x = Math.max(479, center.x - 75); x <= Math.min(1279, center.x + 75); x++) {
      if (Math.abs(x - center.x) < 45) continue;
      int hits = 0;
      for (int y = top + 14; y < top + 226; y += 10) if (cyan(x, y)) hits++;
      if (hits >= 18) {
        if (x < center.x) left = true;
        else right = true;
      }
    }
    return left && right;
  }

  void combat() throws Exception {
    r.progress("核对当前可上阵器者");
    // This picker contains only already imported members. Leave existing combat slots filled.
    for (String name : team) {
      Point p = named(name);
      if (p != null && !selected(p)) {
        r.touch(p);
        r.sleep(320);
        r.shot();
        if (!s.roster()) return;
      }
    }
    r.xy(1188, 688);
  }

  void initial() throws Exception {
    int n = count();
    // Normalize a partially configured or manually ordered roster before applying the saved order.
    while (n > 0) {
      r.progress("核对并重排初始编队");
      changeCount(null, n, n - 1);
      n--;
    }
    for (int i = 0; i < 4; i++) {
      r.progress("选择第 " + (i + 1) + " 位 · " + team[i]);
      changeCount(team[i], i, i + 1);
    }
    r.xy(1188, 688);
  }

  void join(int slot) throws Exception {
    r.progress("导入第 " + (slot + 1) + " 位 · " + team[slot]);
    findAndTap(team[slot]);
    if (!s.has("rosterMark")) throw new Exception("未找到器者选择确认键");
    r.xy(1188, 688);
  }
}
