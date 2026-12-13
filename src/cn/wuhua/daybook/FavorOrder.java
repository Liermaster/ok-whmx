package cn.wuhua.daybook;

import android.graphics.*;

/** Read the roster toolbar and its sort dialog. Never touch a per-character heart. */
final class FavorOrder {
  private final Runner r;
  private final Vision v;
  private final WeeklyActions a;

  FavorOrder(WeeklyActions actions) {
    a = actions;
    r = a.r;
    v = r.v;
  }

  private boolean label(String s, int x, int y) throws Exception {
    Point c = v.anchored(x, y, 640, 360);
    return a.exact(s, c.x, c.y, Math.round(34 * v.unitX()), Math.round(16 * v.unitY())) != null;
  }

  boolean dialog() throws Exception {
    return label("好感度", 729, 423) && label("全部", 515, 234)
        && label("确定", 849, 551) && label("返回", 518, 551);
  }

  // The interiors are teal when enabled, charcoal when off. A dimmed toolbar,
  // a loading frame or a covered control must not be treated as disabled.
  private int state(int x, int y, boolean toolbar) {
    int on = 0, off = 0;
    for (int dx = -18; dx <= 18; dx += 3) {
      Point p = v.anchored(x + dx, y, toolbar ? 1280 : 640, toolbar ? 0 : 360);
      int c = v.pixels[p.y * 1280 + p.x];
      int red = Color.red(c), g = Color.green(c), b = Color.blue(c);
      if (g > 82 && b > 80 && Math.min(g,b) - red > 42 && Math.abs(g-b) < 22) on++;
      if (red >= 24 && red < 63 && Math.abs(g-red) < 11 && Math.abs(b-red) < 14) off++;
    }
    return on >= 9 ? 1 : off >= 9 ? 0 : -1;
  }

  int pinned() { return state(809, 18, true); }
  private int awakened() { return state(925, 18, true); }
  private int allJobs() { return state(514, 221, false); }

  private int width(int y) {
    int n = 0;
    for (int dy = 0; dy < 4; dy++) {
      for (int x = 683; x <= 705; x++) {
        Point p = v.anchored(x, y + dy, 640, 360);
        int c = v.pixels[p.y * 1280 + p.x];
        if (Color.red(c) > 165 && Color.green(c) > 155 && Color.blue(c) > 134) n++;
      }
    }
    return n;
  }

  enum Sort { OTHER, UP, DOWN, UNKNOWN }

  Sort sort() {
    int enabled = state(723, 411, false);
    if (enabled == 0) return Sort.OTHER;
    if (enabled != 1) return Sort.UNKNOWN;
    // The OCR result for both arrows is just 好感度. Read the triangle itself.
    int diff = width(418) - width(425);
    return diff >= 19 ? Sort.DOWN : diff <= -19 ? Sort.UP : Sort.UNKNOWN;
  }

  private boolean ready() throws Exception {
    if (pinned() < 0 || awakened() < 0 || dialog()) return false;
    Point rarity = v.anchored(1139, 31, 1280, 0);
    return FavorBook.roster(a) && a.exact("稀有度", rarity.x, rarity.y, 42, 17) != null;
  }

  private interface Check { boolean ok() throws Exception; }

  private void waitFor(Check test, String message) throws Exception {
    for (int i = 0; i < 6; i++) {
      if (test.ok()) return;
      if (i < 5) { r.sleep(310); r.shot(); }
    }
    throw new Exception("好感度 · " + message);
  }

  private void press(Point p, Check done, String message) throws Exception {
    r.navigate(p);
    r.sleep(480);
    r.shot();
    waitFor(done, message);
  }

  Point cancel() { return v.anchored(518, 551, 640, 360); }

  boolean sorted() throws Exception {
    return ready() && pinned() == 0 && awakened() == 0
        && state(1028, 18, true) == 0 && state(1139, 18, true) == 0;
  }

  void apply() throws Exception {
    r.progress("器者列表 · 好感度从低到高");
    if (dialog()) press(cancel(), this::ready, "未返回器者列表");
    waitFor(this::ready, "未确认列表筛选栏");
    if (pinned() == 1) {
      press(v.anchored(809, 31, 1280, 0), () -> ready() && pinned() == 0, "未确认关闭关心置顶");
    }
    if (awakened() == 1) {
      press(v.anchored(925, 31, 1280, 0), () -> ready() && awakened() == 0 && pinned() == 0,
          "未确认关闭焕彰筛选");
    }
    press(v.anchored(1224, 31, 1280, 0),
        () -> dialog() && allJobs() >= 0 && sort() != Sort.UNKNOWN, "未确认筛选排序");
    if (allJobs() == 0) {
      press(v.anchored(515, 234, 640, 360),
          () -> dialog() && allJobs() == 1 && sort() != Sort.UNKNOWN, "未确认全部职业");
    }
    for (int i = 0; i < 2 && sort() != Sort.UP; i++) {
      Sort before = sort();
      press(v.anchored(724, 423, 640, 360), () -> dialog() && allJobs() == 1
          && sort() != Sort.UNKNOWN && sort() != before, "未确认好感度排序箭头");
    }
    if (sort() != Sort.UP) throw new Exception("好感度 · 未确认 ▲ 好感度");
    press(v.anchored(849, 551, 640, 360), this::sorted, "未确认排序生效");
    r.log("好感度 · 关心置顶已关闭，按 ▲ 好感度从左往右读取");
  }
}
