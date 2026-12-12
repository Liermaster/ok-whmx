package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** The SDK dialog uses its own size and can leave the game's settings visible behind it. */
final class UserCenter {
  final Rect phone, menu;
  final Point close;

  private UserCenter(Rect panel, Point close) {
    phone = section(panel, .045f, .20f, .95f, .395f);
    menu = section(panel, .025f, .40f, .975f, .90f);
    this.close = close;
  }

  static UserCenter find(Runner r) throws Exception {
    return find(r, panel(r.v));
  }

  static UserCenter find(Runner r, Rect panel) throws Exception {
    if (panel == null) return null;
    Rect title = section(panel, .20f, .035f, .80f, .20f);
    boolean titled = r.v.match("sdkUserTitle", title) != null || label(r, "用户中心", title) != null;
    Rect corner = section(panel, .79f, .007f, 1f, .18f);
    Point close = r.v.match("sdkCloseAccount", corner);
    if (close == null) close = goldCross(r.v, corner, panel);
    UserCenter center = new UserCenter(panel, close);
    if (titled && close != null) return center;
    if (!titled && close == null) return null;
    int controls = center.switchAccount(r) == null ? 0 : 1;
    for (String name : new String[]{"账号信息", "安全设置", "登录设备", "公告信息"}) {
      if (controls >= (titled ? 1 : 2)) break;
      if (label(r, name, center.menu) != null) controls++;
    }
    return controls >= (titled ? 1 : 2) ? center : null;
  }

  static final class SwitchPrompt {
    final Point cancel, confirm;
    SwitchPrompt(Point cancel, Point confirm) { this.cancel = cancel; this.confirm = confirm; }
  }

  static SwitchPrompt switchPrompt(Runner r, Rect front) throws Exception {
    if (front == null) return null;
    Rect question = section(front, .10f, .12f, .90f, .49f);
    if (label(r, question, "是否切换账号", "是否切换帐号", "是否切换账号？", "是否切换帐号？") == null)
      return null;
    Point cancel = label(r, section(front, .04f,.53f,.49f,.96f), "取消");
    Point confirm = label(r, section(front, .51f,.53f,.96f,.96f), "确定","确认");
    // A recognized question still owns this frame while the controls are loading.
    return new SwitchPrompt(cancel, confirm);
  }

  Point switchAccount(Runner r) throws Exception {
    Point row = r.v.match("sdkSwitchRow", menu);
    return row != null ? row : label(r, "切换账号", menu);
  }

  private static Point label(Runner r, String name, Rect area) throws Exception {
    return label(r, area, name);
  }

  private static Point label(Runner r, Rect area, String... names) throws Exception {
    AccessibilityNodeInfo root = r.svc.capturedGameRoot();
    if (root != null) {
      Rect bounds = new Rect();
      for (String name : names) for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(name)) {
        if (!node.isVisibleToUser() || !(name.contentEquals(String.valueOf(node.getText()))
            || name.contentEquals(String.valueOf(node.getContentDescription())))) continue;
        node.getBoundsInScreen(bounds);
        int x = (bounds.centerX() - r.v.left) * 1280 / r.v.viewW;
        int y = (bounds.centerY() - r.v.top) * 720 / r.v.viewH;
        if (area.contains(x,y)) return new Point(x,y);
      }
    }
    for (String name : names) {
      Point point = r.v.text(name, area, true);
      if (point != null) return point;
    }
    return null;
  }

  private static Rect section(Rect r, float l, float t, float right, float bottom) {
    return new Rect(r.left + Math.round(l * r.width()), r.top + Math.round(t * r.height()),
        r.left + Math.round(right * r.width()), r.top + Math.round(bottom * r.height()));
  }

  private static boolean paper(Vision v, int x, int y) {
    int c = v.pixels[1280*y+x];
    return Color.red(c) > 232 && Color.green(c) > 232 && Color.blue(c) > 232;
  }

  static Rect panel(Vision v) {
    int left = 0, right = 0, row = 0;
    for (int y = 224; y < 480; y += 4) {
      if (!paper(v, 640, y)) continue;
      int l = 640, r = 640;
      while (l >= 4 && paper(v, l-4, y)) l -= 4;
      while (r < 1276 && paper(v, r+4, y)) r += 4;
      int width = r-l;
      if (width > Math.max(180, right-left) && Math.abs(l+r-1280) < 105) {
        left = l; right = r; row = y;
      }
    }
    if (row == 0) return null;
    int top = edge(v, left, right, row, -2), bottom = edge(v, left, right, row, 2);
    if (bottom-top < 185 || top+bottom < 605 || top+bottom > 835) return null;
    return new Rect(left, top, right == 1276 ? 1280 : right+1, bottom+1);
  }

  private static int edge(Vision v, int l, int r, int y, int step) {
    int gaps = 0;
    for (; y >= 0 && y < 720; y += step) {
      int white = 0;
      for (int i = 1; i < 10; i++) if (paper(v, l+(r-l)*i/10, y)) white++;
      gaps = white >= 4 ? 0 : gaps+1;
      if (gaps == 3) return y - 3*step;
    }
    // A dialog captured as its own window has no contrasting pixels beyond the card.
    return step < 0 ? 0 : 719;
  }

  private static Point goldCross(Vision v, Rect area, Rect panel) {
    int stride = area.width() + 2;
    // A blank border lets the four neighbours be visited without crossing the search area.
    boolean[] gold = new boolean[stride * (area.height() + 2)];
    for (int y = 0; y < area.height(); y++) for (int x = 0; x < area.width(); x++) {
      int c = v.pixels[(area.top+y)*1280+area.left+x], red = Color.red(c), green = Color.green(c);
      gold[(y+1)*stride+x+1] = red > 147 && red-green > 14 && green-Color.blue(c) > 36;
    }
    int[] queue = new int[gold.length], offsets = {-stride, stride, -1, 1};
    Point found = null;
    for (int i = stride; i < gold.length - stride; i++) {
      if (!gold[i]) continue;
      int count = 1, l = area.right, t = area.bottom, r = area.left, b = area.top;
      gold[i] = false;
      queue[0] = i;
      for (int j = 0; j < count; j++) {
        int p = queue[j], x = area.left + p % stride - 1, y = area.top + p / stride - 1;
        l = Math.min(l,x); r = Math.max(r,x); t = Math.min(t,y); b = Math.max(b,y);
        for (int offset : offsets) if (gold[p+offset]) {
          gold[p+offset] = false;
          queue[count++] = p+offset;
        }
      }
      int w = r-l+1, h = b-t+1;
      if (count < 12 || w < 4 || h < 5 || w > panel.width()*.10 || h > panel.height()*.13
          || count < w*h*.23 || count > w*h*.91) continue;
      float ratio = (w * v.viewW / 1280f) / (h * v.viewH / 720f);
      if (ratio < .65f || ratio > 1.5f) continue;
      Point at = new Point((l+r)/2, (t+b)/2);
      if (!paper(v, at.x, at.y)) continue;
      if (found != null) return null;
      found = at;
    }
    return found;
  }
}
