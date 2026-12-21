package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.List;

/** Recover an in-game starting screen one frame at a time, until PhoneGate can identify the account. */
final class StartNavigation {
  private static final Rect HEADING = new Rect(65, 5, 218, 67);
  private String previous = "";
  private int attempts;
  private long next;
  private boolean gameRoot;
  private long arrivalUntil, startupUntil;

  void starting(Runner r) {
    arrived();
    // Give the game's initial splash time to reveal a real navigation control.
    if(r.p.optBoolean("batchRun") && r.p.optBoolean("launch",true))
      startupUntil=r.elapsed()+15000;
  }

  // A loading illustration may have readable text and no navigation controls.
  // System Back here cancels loading, closes sign-in or opens the exit prompt.
  void entering(Runner r) {
    reset();
    arrivalUntil=r.elapsed()+45000;
  }

  void arrived() {
    startupUntil=arrivalUntil=0;
    reset();
  }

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

  interface Destination { boolean here() throws Exception; }

  // Standalone tasks keep the currently logged-in account. Prefer an existing
  // destination before unwinding other pages, including on slow scene changes.
  boolean reach(Runner r,TrialScreen s,String task,Destination destination) throws Exception {
    arrived();
    long deadline=r.elapsed()+90000, epoch=r.svc.focusEpoch;
    long nextTitle=0;
    while(r.elapsed()<deadline){
      r.shot();
      long now=r.elapsed();
      if(epoch!=r.svc.focusEpoch){
        reset();epoch=r.svc.focusEpoch;deadline=now+90000;
      }
      if(r.loginNotice.handle(r)){
        if(r.loginNotice.atExitPrompt())atGameRoot();
        r.sleep(480);continue;
      }
      if(r.signPanel()){
        r.navigate(r.tpl("signX"));r.sleep(880);continue;
      }
      if(s.rewards()){
        r.navigate(s.pos(1081,106));r.sleep(980);continue;
      }
      if(s.field()){
        // The same field dialog also appears in training. Identify its parent first.
        r.navigate(s.pos(1148,345));r.sleep(850);continue;
      }
      if(s.stats() || s.has("eventOK") && (s.has("eventWin") || s.has("eventLoot"))){
        r.progress("收起已完成的战斗结算");
        r.navigate(s.pos(976,656));r.sleep(1700);continue;
      }
      if(s.deploy() || s.auto()!=TrialScreen.Auto.UNKNOWN && s.error("pause",0,0)<36){
        r.progress("等待当前战斗结束，不退出战斗");r.sleep(1500);continue;
      }
      Point cancel=SweepNotice.cancelForHome(r);
      if(cancel!=null){r.navigate(cancel);r.sleep(700);continue;}
      if(r.closeRecruitResults(false)){reset();continue;}
      if(SweepResult.visible(r)){SweepResult.leave(r);reset();continue;}
      if(r.rewardVisible()){r.dismissReward();reset();continue;}
      if(destination.here())return true;
      if(r.homeScreen())return false;
      if(r.loginBox() || r.has("loginSdkHeader") || r.has("loginTitle") && LoginNotice.sheet(r)){
        r.progress("请完成游戏登录，随后继续"+task);r.sleep(1050);continue;
      }
      if(r.loginTitle()){
        if(now>=nextTitle && r.p.optBoolean("login",true)){
          if(LoginNotice.enterTitle(r)){entering(r);nextTitle=r.elapsed()+4200;}
        }
        r.progress("等待游戏登录");r.sleep(900);continue;
      }
      if(r.first(Runner.ALL,"正在重新","正在连接","加载中","正在加载","获取服务器配置")!=null){
        r.progress("等待游戏画面加载");r.sleep(700);continue;
      }
      if(s.trialPicker()){
        r.navigate(s.pos(606,659));r.sleep(750);continue;
      }
      if(RecruitPicker.cancelIfOpen(r)){r.sleep(660);continue;}
      if(r.senseResult()){r.leaveSenseResult();reset();continue;}
      if(r.p.optBoolean("popups",true) && r.closeNotice()){r.sleep(650);continue;}
      leave(r,"继续"+task);
      r.sleep(630);
    }
    throw new Exception(task+"启动超时，未退出战斗或确认消费，请检查当前游戏画面");
  }

  void leave(Runner r) throws Exception {
    leave(r,"返回后核对账号");
  }

  private void leave(Runner r,String purpose) throws Exception {
    if(arrivalUntil>0){
      if(r.elapsed()>=arrivalUntil)
        throw new Exception("登录后未确认主页，已停止等待，未发送系统返回");
      r.progress("等待登录和主页加载");
      r.sleep(400);
      return;
    }
    Point home = r.first(Runner.TOP, "@profileHome", "@zhuye", "@zhuye1", "@zhuye2", "@stockHome");
    Point back = r.tpl("readEventBack");
    WeeklyActions detail=new WeeklyActions(r);
    Point closeStory=detail.exact("关闭回顾",988,658,97,29);
    if(closeStory!=null&&(detail.title("焕彰")||detail.title("煥彰"))){
      r.progress("收起器者感闻回顾");r.navigate(closeStory);r.sleep(620);return;
    }
    if(FavorBook.awakeningPage(r)){home=null;back=r.pageBack();}
    if(r.exact("物资库",new Rect(30,6,233,62))!=null){
      WeeklyActions a=new WeeklyActions(r);
      if(a.exact("强化",907,574,45,24)!=null&&a.text("副属性")&&a.text("主属性")||
          a.text("获取途径")&&a.text("库存")){
        home=null;back=r.v.middle.at(1190,360);
      }
    }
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
    long now = r.elapsed();
    if (!key.equals(previous)) {
      previous = key;
      attempts = 0;
      next = now + (home == null && back == null ? 4500 : 0);
    }
    if (now < next) return;
    if (home == null && back == null) {
      if(now<startupUntil){
        r.progress("等待游戏启动画面稳定");
        r.sleep(400);
        return;
      }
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
    String message = (name.isEmpty() ? "当前页面" : name) + " · " + action + "，" + purpose;
    r.progress(message);
    if (attempts < 4) r.log("启动导航 · " + message);
    attempts++;
    next = now + (target == null ? 3500 : 1500);
    if (target != null) r.navigate(target);
    else {r.v.input.verify(r,null,false,false);r.svc.backForAccount(r.token);}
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
