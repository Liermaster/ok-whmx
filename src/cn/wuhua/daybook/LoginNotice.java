package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import java.util.Collections;
import java.util.List;

// The game's exit dialog and update bulletin can cover the home controls.
final class LoginNotice {
  private static final Rect EXIT_TEXT = new Rect(452, 263, 830, 364);
  private static final Rect BULLETIN_HEADER = new Rect(255, 55, 1001, 161);
  private static final String EXIT_ACTION = "取消退出游戏";
  private long retryAfter;
  private String last = "";

  // The title prompt remains visible underneath both SDK dialogs. An
  // incomplete white sheet is a blocker even before its own text renders.
  static boolean sheet(Runner r) throws Exception {
    Vision v=r.v;
    if(r.has("loginSdkHeader")||r.has("loginEnter")||UserCenter.panel(v)!=null)return true;
    int rows=0;
    for(int y=225;y<=475;y+=25){
      int white=0;
      for(int x=452;x<=828;x+=16){
        int c=v.pixels[v.middleY(y)*1280+v.middleX(x)];
        if((c>>16&255)>239&&(c>>8&255)>239&&(c&255)>239)white++;
      }
      if(white>=20&&++rows>=4)return true;
    }
    return false;
  }

  // The first row can be a fixed "recent" summary. The grey removal
  // glyph moves with its account row; it is a landmark, never a tap target.
  static List<Point> savedMarkers(Runner r)throws Exception{
    if(!r.has("loginSdkHeader") || r.has("loginEnter"))return Collections.emptyList();
    Rect strip=r.v.anchored(new Rect(819,298,900,540),640,360);
    return r.v.find("loginSavedRows",strip,5);
  }

  static boolean saved(Runner r)throws Exception{
    return !savedMarkers(r).isEmpty();
  }

  static Point titlePrompt(Runner r) throws Exception {
    Point p=r.tpl("loginTitle");
    if(p!=null)p=new Point(p.x,p.y-Math.round(9*r.v.unitY()));
    else p=r.exact("点击任意处进入游戏",new Rect(230,487,1050,655));
    if(p==null||sheet(r)||r.has("bulletinTabs")||r.has("loginExitPrompt")
        ||Math.abs(p.x-640)>125||Math.min(Math.abs(r.v.footer.localY(p.y)-590),
            Math.abs(r.v.middle.localY(p.y)-590))>45)return null;
    return p;
  }

  static boolean enterTitle(Runner r) throws Exception {
    Point p=titlePrompt(r);
    if(p==null)return false;
    long epoch=r.svc.focusEpoch;
    r.sleep(280);
    r.watch();
    Point again=titlePrompt(r);
    if(again==null||epoch!=r.svc.focusEpoch||
        Math.abs(p.x-again.x)>8||Math.abs(p.y-again.y)>8)return false;
    r.navigate(again);
    r.log("登录导航 · 已核对标题提示，等待登录窗口");
    return true;
  }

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

}
