package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;

// Home controls are visible behind both the sign-in poster and the game's exit dialog.
final class LoginNotice {
  private static final Rect FOOTER = new Rect(140, 620, 420, 699);
  private static final Rect EXIT_TEXT = new Rect(452, 263, 830, 364);
  private long retryAfter;
  private String last = "";

  boolean handle(Runner r) throws Exception {
    Point button = null;
    String action = "";
    if (r.has("loginExitPrompt") || (r.has("sweepNoticeYes") && r.txt("是否退出游戏", EXIT_TEXT) != null)) {
      // The left cross cancels. The red check on the right would close the game.
      button = r.tpl("sweepNoticeNo");
      action = "取消退出游戏";
    } else {
      Point close = r.tpl("loginPosterClose");
      if (close != null && lit(r.v.pixels, close)
          && (r.has("loginPosterFooter") || r.first(FOOTER, "登录不再提示", "今日不再提示") != null)) {
        action = "关闭登录活动公告";
        if (r.p.optBoolean("popups", true)) button = close;
      }
    }
    if (action.isEmpty()) {
      last = "";
      return false;
    }
    boolean changed = !action.equals(last);
    if (changed) {
      last = action;
      retryAfter = 0;
    }
    if (button == null) {
      r.progress("等待" + action);
      return true;
    }
    long now = SystemClock.elapsedRealtime();
    if (now >= retryAfter) {
      if (changed) r.log("登录导航 · " + action);
      r.progress(action);
      r.navigate(button);
      retryAfter = now + 1450;
    }
    return true;
  }

  private static boolean lit(int[] pixels, Point close) {
    int bright = 0;
    for (int y = close.y - 16; y <= close.y + 16; y += 2)
      for (int x = close.x - 16; x <= close.x + 16; x += 2)
        if (Color.green(pixels[y * 1280 + x]) > 150) bright++;
    return bright >= 22;
  }
}
