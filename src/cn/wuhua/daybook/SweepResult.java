package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import java.util.Arrays;
import java.util.concurrent.TimeoutException;

final class SweepResult {
  private static final Rect TITLE = new Rect(680, 0, 1278, 220);
  private static final Rect FINISH = new Rect(1002, 571, 1255, 703);
  private static final Rect PROMPT = new Rect(298, 179, 990, 391);
  private static final Rect RECONNECT = new Rect(315, 374, 965, 551);

  static boolean visible(Runner r) throws Exception {
    return r.has("settledStage") || r.exact("结算完成", TITLE) != null
        || r.has("sweepFinish") && r.exact("结算完成", Runner.ALL) != null;
  }

  static Point finishButton(Runner r) throws Exception {
    Point hit = r.tpl("sweepFinish");
    if (hit == null) hit = r.exact("完成", FINISH);
    return enabledRed(r, hit);
  }

  static Point enabledRed(Runner r, Point hit) {
    if (hit == null || hit.x < 41 || hit.x + 41 >= 1280 || hit.y < 0 || hit.y >= 720) return null;
    for (int dx : new int[]{-41, 41}) {
      int c = r.v.pixels[hit.y * 1280 + hit.x + dx];
      int red = Color.red(c);
      if (red < 105 || red - Color.green(c) < 45 || red - Color.blue(c) < 40) return null;
    }
    return hit;
  }

  static boolean tapNavigation(Runner r, Point button) throws Exception {
    try {
      r.touch(button);
      return true;
    } catch (DailyService.ScreenChanged | TimeoutException e) {
      r.svc.check(r.token);
      r.progress("点击回执中断，重新识别当前画面");
      return false;
    }
  }

  // Retry only a specifically labelled connection dialog. Loading screens need no input.
  static final class Connection {
    long nextRetry;

    boolean handle(Runner r) throws Exception {
      Point retry = r.first(RECONNECT, "=重试", "=重新连接", "=重连");
      if (retry == null || r.first(PROMPT, "网络连接失败", "网络连接中断", "连接服务器失败",
          "网络异常", "连接超时", "网络连接超时") == null) return false;
      if (SystemClock.elapsedRealtime() >= nextRetry) {
        if (tapNavigation(r, retry)) r.progress("正在重新连接，等待游戏响应");
        nextRetry = SystemClock.elapsedRealtime() + 4000;
      }
      return true;
    }
  }

  private static String landing(Runner r) throws Exception {
    if (r.has("sweepDialog") || SweepNotice.read(r) != null) return "";
    if (r.homeScreen()) return "主界面";
    Rect nav = new Rect(5, 2, 500, 78);
    String prep = EventLayout.heading(new GameReader.Screen(r.v.words(nav)),
        Arrays.asList("战前准备", "战斗准备", "关卡详情", "演训", "执行", "关卡选择"));
    if (!prep.isEmpty()) return prep;
    return r.has("readEventBack") ? r.eventReturnTitle() : "";
  }

  // Called on the first result frame. Some frames show the heading while rewards are still animating.
  static void leave(Runner r) throws Exception {
    r.progress("等待结算动画播放完毕");
    int attempts = 0;
    long nextTap = 0;
    Connection connection = new Connection();
    Point previous = null;
    String previousPage = "";
    while (true) {
      r.svc.check(r.token);
      if (visible(r)) {
        previousPage = "";
        Point button = finishButton(r);
        if (button == null) {
          connection.handle(r);
        } else if (previous != null && Math.abs(button.x - previous.x) <= 10
            && Math.abs(button.y - previous.y) <= 10 && SystemClock.elapsedRealtime() >= nextTap) {
          attempts++;
          if (tapNavigation(r, button)) {
            r.progress("已点完成，等待退出结算页");
            r.log("速通结算 · 已点完成，第 " + attempts + " 次");
          }
          nextTap = SystemClock.elapsedRealtime() + Math.min(8000L, 1500L * attempts);
          button = null;
        }
        previous = button;
      } else {
        previous = null;
        String page = connection.handle(r) ? "" : landing(r);
        if (!page.isEmpty() && page.equals(previousPage)) {
          r.log("速通结算 · 已退出到" + page);
          return;
        }
        previousPage = page;
      }
      r.shot();
    }
  }
}
