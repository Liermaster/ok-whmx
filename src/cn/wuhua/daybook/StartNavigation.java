package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import java.util.List;

/** Recover an in-game starting screen one frame at a time, until PhoneGate can identify the account. */
final class StartNavigation {
  private static final Rect HEADING = new Rect(65, 5, 218, 67);
  private String previous = "";
  private int attempts;
  private long next;
  private boolean gameRoot;

  void reset() {
    previous = "";
    attempts = 0;
    next = 0;
    gameRoot = false;
  }

  void atGameRoot() {
    reset();
    gameRoot = true;
  }

  void leave(Runner r) throws Exception {
    Point home = r.first(Runner.TOP, "@profileHome", "@zhuye", "@zhuye1", "@zhuye2", "@stockHome");
    Point back = r.tpl("readEventBack");
    if (gameRoot && home == null && back == null) {
      r.progress("已取消退出，等待识别登录页或主页");
      return;
    }
    gameRoot = false;
    List<Ocr.Word> heading = r.v.words(HEADING);
    String name = heading.isEmpty() ? "" : heading.get(0).text.trim();
    if (back == null && home == null)
      back = EventLayout.back(new GameReader.Screen(r.v.words(Runner.ALL)));
    String key = home == null && back == null ? "no-navigation" : name + "/" + home + "/" + back;
    long now = SystemClock.elapsedRealtime();
    if (!key.equals(previous)) {
      previous = key;
      attempts = 0;
      next = now + (home == null && back == null ? 4500 : 0);
    }
    if (now < next) return;
    if (home == null && back == null) {
      List<Ocr.Word> words = r.v.words(Runner.ALL);
      if ((words.isEmpty() && !hasScene(r.v.pixels))
          || r.first(Runner.ALL, "加载中", "正在加载", "正在连接", "正在登录", "获取服务器配置") != null) {
        r.progress("等待游戏画面加载");
        return;
      }
    }
    // A successfully dispatched tap can still be discarded by the game's display.
    // Re-evaluate its destination on the next frame and use Back if touches have no effect.
    Point target = attempts < 2 && home != null ? home : attempts < 3 ? back : null;
    String action = target == null ? "系统返回" : target == home ? "主页按钮" : "页面返回";
    String message = (name.isEmpty() ? "当前页面" : name) + " · " + action + "，返回后核对账号";
    r.progress(message);
    if (attempts < 4) r.log("启动导航 · " + message);
    attempts++;
    next = now + (target == null ? 3500 : 1500);
    if (target != null) r.navigate(target);
    else r.svc.backForAccount(r.token);
  }

  private static boolean hasScene(int[] pixels) {
    int dark = 255, bright = 0, variedRows = 0;
    for (int y = 85; y < 660; y += 60) {
      int lo = 255, hi = 0;
      for (int x = 90; x < 1210; x += 70) {
        int p = pixels[y * 1280 + x];
        int v = ((p >> 16 & 255) + 2 * (p >> 8 & 255) + (p & 255)) / 4;
        lo = Math.min(lo, v);
        hi = Math.max(hi, v);
      }
      if (hi - lo > 40) variedRows++;
      dark = Math.min(dark, lo);
      bright = Math.max(bright, hi);
    }
    return variedRows >= 4 && bright - dark > 80;
  }
}
