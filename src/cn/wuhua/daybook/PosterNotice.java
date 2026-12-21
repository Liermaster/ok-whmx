package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

/** Game promotion with an outlined cross and a separate "do not show again" footer. */
final class PosterNotice {
  private Point previous;
  private long nextTap;
  private int attempts;
  private boolean checked;

  static Point closeButton(Vision v) throws Exception {
    float ux = v.unitX(), uy = v.unitY();
    Point found = scan(v, ux, uy);
    if (found == null) found = scan(v, .78f*ux, .78f*uy);
    if (found == null) found = scan(v, 1.24f*ux, 1.24f*uy);
    if (found == null && (ux < .96f || uy < .96f)) found = scan(v, 1f, 1f);
    return found;
  }

  private static boolean light(int c) {
    return (c >> 16 & 255) > 183 && (c >> 8 & 255) > 183 && (c & 255) > 166;
  }

  private static boolean ink(int c) {
    int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
    return r < 147 && g < 147 && b < 147 && Math.abs(r-g) < 36 && Math.abs(g-b) < 36;
  }

  // Sample the dark diagonal strokes and their light outline before requesting any OCR.
  // The surrounding artwork and the position of the poster change between promotions.
  private static Point scan(Vision v, float sx, float sy) throws Exception {
    int[] p = v.pixels;
    int dx = Math.max(1, Math.round(10*sx)), up = Math.round(9*sy)*1280, down = Math.round(8*sy)*1280;
    int ax = Math.round(7*sx), ay = Math.round(7*sy)*1280;
    int tip = Math.round(14*sx), top = Math.round(18*sy)*1280, bottom = Math.round(16*sy)*1280;
    int stepX = Math.max(1, Math.round(3*sx)), stepY = Math.max(1, Math.round(3*sy));
    int margin = Math.round(20*sy);
    Rect rejected = new Rect();
    for (int y = margin; y < 720-margin; y += stepY) {
      for (int x = tip; x < 1280-tip; x += stepX) {
        int i = y*1280+x;
        if (!light(p[i-dx]) || !ink(p[i]) || !light(p[i+dx])
            || !light(p[i-up]) || !light(p[i+down])) continue;
        if (!ink(p[i-ay-ax]) || !ink(p[i-ay+ax]) || !ink(p[i+ay-ax]) || !ink(p[i+ay+ax])) continue;
        int tips = (light(p[i-top-tip]) ? 1 : 0) + (light(p[i-top+tip]) ? 1 : 0)
            + (light(p[i+bottom-tip]) ? 1 : 0) + (light(p[i+bottom+tip]) ? 1 : 0);
        if (tips < 3 || rejected.contains(x,y)) continue;
        Point close = v.scaledMatchNear("loginPosterClose", x, y, sx, sy);
        if (close != null && hasFooter(v, close.x, close.y, sx, sy)) return close;
        rejected.set(x-dx, y-margin, x+dx+1, y+margin+1);
      }
    }
    return null;
  }

  private static boolean hasFooter(Vision v, int x, int y, float sx, float sy) throws Exception {
    Rect nearby = new Rect(x-Math.round(1000*sx), y+Math.round(510*sy),
        x-Math.round(780*sx), y+Math.round(578*sy));
    if (nearby.intersect(Vision.ALL) && (v.match("loginPosterFooter", nearby) != null
        || footerText(v, nearby))) return true;
    Rect below = new Rect(0, y+Math.round(20*sy), Math.min(1280,x+Math.round(20*sx)), 720);
    return !below.isEmpty() && footerText(v, below);
  }

  private static boolean footerText(Vision v, Rect region) throws Exception {
    for (Ocr.Word w : v.words(region)) {
      String text = Vision.norm(w.text);
      if (text.contains("登录不再提示") || text.contains("今日不再提示")) return true;
    }
    return false;
  }

  boolean handle(Runner r, Point close) throws Exception {
    if (close == null) {
      previous = null;
      return false;
    }
    boolean changed = previous == null || Math.abs(close.x-previous.x) > 12 || Math.abs(close.y-previous.y) > 12;
    if (changed) {
      nextTap = 0;
      attempts = 0;
      checked = false;
      r.log("识别到活动海报");
    }
    previous = close;
    if (!r.p.optBoolean("popups", true)) {
      r.progress("等待手动关闭活动海报");
    } else if (r.elapsed() >= nextTap) {
      if (attempts == 2 && !checked) {
        r.checkStalledTouch("关闭活动海报", close);
        checked = true;
        return true;
      }
      if (attempts >= 4)
        throw new TouchCheck.Failure("触摸检测通过，活动海报仍未关闭，已停止重复点击");
      r.progress("关闭活动海报");
      r.navigate(close);
      attempts++;
      nextTap = r.elapsed() + 1000;
    }
    return true;
  }
}
