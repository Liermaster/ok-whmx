package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;

// Home controls are visible behind both the sign-in poster and the game's exit dialog.
final class LoginNotice {
  private static final Rect FOOTER = new Rect(140, 620, 420, 699);
  private static final Rect EXIT_TEXT = new Rect(452, 263, 830, 364);
  private static final Rect BULLETIN_HEADER = new Rect(255, 55, 1001, 161);
  private static final String EXIT_ACTION = "取消退出游戏";
  private long retryAfter;
  private String last = "";

  static boolean exitPrompt(Runner r) throws Exception {
    return r.has("loginExitPrompt") || (r.has("sweepNoticeYes") && r.txt("是否退出游戏", EXIT_TEXT) != null);
  }

  boolean atExitPrompt() {
    return EXIT_ACTION.equals(last);
  }

  boolean handle(Runner r) throws Exception {
    Point button = null;
    String action = "";
    if (r.has("loginConfigLoading") || r.v.viewW > r.v.viewH * 2 && r.has("loginConfigWide")) {
      last = "";
      r.progress("等待游戏获取服务器配置");
      return true;
    }
    if (exitPrompt(r)) {
      // The left cross cancels. The red check on the right would close the game.
      button = r.tpl("sweepNoticeNo");
      action = EXIT_ACTION;
    } else {
      Point close = r.tpl("loginPosterClose");
      if (close != null && lit(r.v.pixels, close)
          && (r.has("loginPosterFooter") || r.first(FOOTER, "登录不再提示", "今日不再提示") != null)) {
        action = "关闭登录活动公告";
        if (r.p.optBoolean("popups", true)) button = close;
      } else {
        Point cross = r.tpl("bulletinClose");
        boolean header = r.has("bulletinTabs") && r.has("bulletinNews");
        if (!header && cross != null) {
          header = r.first(BULLETIN_HEADER, "活动公告", "冬谷资讯", "系统公告") != null;
        }
        if (header) {
          action = "关闭游戏更新公告";
          if (cross != null && r.p.optBoolean("popups", true)) button = cross;
        }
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
