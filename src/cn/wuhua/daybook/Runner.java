package cn.wuhua.daybook;

import android.graphics.*;
import android.os.SystemClock;
import java.util.*;
import org.json.*;

class Runner {
  static final Rect ALL = Vision.ALL,
      TOP = new Rect(0, 0, 1280, 160),
      BOTTOM = new Rect(0, 510, 1280, 720),
      MODAL = new Rect(220, 105, 1065, 626),
      LEFT = new Rect(0, 40, 385, 690);
  final DailyService svc;
  final JSONObject p;
  final long token;
  Vision v;
  ResearchViewport researchViewport;
  StockViewport stockViewport;
  final Store store;
  final RunScope scope;
  final long stockStartedAt=System.currentTimeMillis();
  final Set<String> gainedFavor = new LinkedHashSet<>();
  long nextRead;
  private long reportedLayout;
  Set<String> eventReturnLabels;
  DailyProgress daily;
  String stepPrefix="";
  String task = "", stageTitle = "正在准备", endTitle = "执行完成", endDetail = "";

  void stage(String title, String line) {
    stageTitle = title;
    progress(line);
  }

  void progress(String line) {
    svc.status(token, stepPrefix+stageTitle, line);
  }

  Runner(DailyService s, JSONObject profile, long t) {
    svc = s;
    p = profile;
    token = t;
    store = new Store(s);
    scope = new RunScope(p);
  }

  void log(String s) {
    Store.log(svc, s);
  }

  void sleep(long d) throws Exception {
    svc.pause(token, d);
  }

  void shot() throws Exception {
    String previous = svc.detail;
    boolean interrupted = false, firstClear = false, rotating = false;
    long rotationSince=-1;
    while (true) {
      sleep(Math.max(0, nextRead - SystemClock.elapsedRealtime()));
      Bitmap frame = captureFrame();
      Rect game = Vision.viewport(frame);
      if (game.width() < game.height() && !svc.portraitDialogOnLandscape) {
        if(!rotating)progress("等待游戏切换到横屏");
        rotating = true;
        frame.recycle();
        if(rotationSince<0)rotationSince=elapsed();
        if(elapsed()-rotationSince>45000)throw new PageTimeout("等待横屏");
        sleep(300);
        continue;
      }
      Rect taskView = game;
      if (stockViewport != null) taskView = stockViewport.locate(frame, game);
      if (researchViewport != null) taskView = researchViewport.locate(frame, taskView);
      // A wide or tablet task can use a smaller panel. Check for the poster on the entire
      // game first, including any part outside that panel.
      Bitmap taskFrame = taskView.equals(game) ? null
          : Bitmap.createBitmap(frame, taskView.left, taskView.top, taskView.width(), taskView.height());
      try {
        v.frame(frame, game, svc.portraitDialogOnLandscape);
        v.left += svc.shotCrop.left;
        v.top += svc.shotCrop.top;
        if(taskFrame==null)v.panel(game,game,svc.shotCrop);
        else v.input.remember(game,game,svc.shotCrop);
      if (WinterRun.mode(p.optString("winterAction"))) return;
        if (connection.hold(this)) {
          interrupted=true;
          firstClear=true; // hold already verifies two clear full-game frames
          continue;
        }
        if (poster.handle(this, PosterNotice.closeButton(v))) {
          interrupted = true;
          firstClear = false;
          sleep(350);
          continue;
        }
        if (interrupted && !firstClear) {
          firstClear = true;
          sleep(180);
          continue;
        }
        if (taskFrame != null) {
          v.frame(taskFrame, new Rect(0,0,taskFrame.getWidth(),taskFrame.getHeight()));
          taskFrame = null;
          v.left += taskView.left + svc.shotCrop.left;
          v.top += taskView.top + svc.shotCrop.top;
          v.panel(game,taskView,svc.shotCrop);
        }
        if(svc.active&&reportedLayout!=v.layoutVersion){
          reportedLayout=v.layoutVersion;
          log("画面适配 · 窗口 "+svc.shotCrop.width()+"×"+svc.shotCrop.height()
              +"，游戏 "+game.width()+"×"+game.height()+"，识别区 "+v.viewW+"×"+v.viewH
              +"，起点 ("+v.left+", "+v.top+")");
        }
        if (interrupted || rotating) progress(previous);
        return;
      } finally {
        if (taskFrame != null) taskFrame.recycle();
      }
    }
  }

  private boolean trackingCat;

  // Keep the ordinary network, overlay, viewport and focus checks on every frame.
  void catShot() throws Exception {
    trackingCat = true;
    try {
      shot();
    } finally {
      trackingCat = false;
    }
  }

  Bitmap captureFrame() throws Exception {
    Bitmap raw=svc.screenshot(token, trackingCat);
    v.input.capture(svc);
    return raw;
  }

  // A review must not replace the evidence or its original capture timestamp.
  Bitmap reviewFrame()throws Exception{return svc.screenshot(token,false);}
  private boolean committing,reviewNavigation;
  boolean listReview;
  boolean navigationDeferred,navigationAcknowledged;
  void checkedTouch(Point target)throws Exception{
    boolean before=committing;
    committing=true;
    try{touch(target);}finally{committing=before;}
  }

  void touch(Point pt) throws Exception {
    if (pt == null || !Vision.ALL.contains(pt.x,pt.y)) throw new Exception("按钮不在可见游戏区域，已停止点击");
    if(pt!=preparedButton || !committing){
      try{
        if(!committing&&!reviewNavigation)v.input.reviewNavigation(this,pt);
        else v.input.verify(this,pt,committing,reviewNavigation);
      }
      catch(DailyService.ScreenChanged ex){navigationDeferred=true;throw ex;}
    }
    preparedButton=null;
    DailyService.Delivery delivery=new DailyService.Delivery();
    boolean created=false;
    try{
      if(committing&&daily!=null)created=daily.beforeCommit();
      dispatchTouch(pt,delivery);
    }finally{
      if(delivery.unsent()){
        if(committing)definitelyUnsent=true;
        else navigationDeferred=true;
        if(created)daily.cancelled(true);
      }
    }
    nextRead = SystemClock.elapsedRealtime() + 120;
  }

  void dispatchTouch(Point pt,DailyService.Delivery delivery)throws Exception{
    svc.gesture(token,v.sx(pt.x),v.sy(pt.y),v.sx(pt.x),v.sy(pt.y),42,false,v.recognizedAt,
        CatTrack.MOVING,delivery);
  }

  boolean tapCat(CatFinder finder, Point cat) throws Exception {
    if(!v.input.trackedFrame(this,cat)||CatLetter.likely(this)||successReward()){
      finder.track.reset();return false;
    }
    long epoch=svc.focusEpoch,layout=v.layoutVersion;
    int display=svc.shotDisplay,window=svc.shotWindowId,network=connection.recoveries;
    for(int attempt=0;attempt<2;attempt++){
      int budget=finder.track.observe(v,cat,svc.frameUptime,finder.restingPose());
      boolean fresh=v.input.tracking(this,cat);
      if(fresh||budget==CatTrack.STILL&&v.input.trackedFrame(this,cat)
          &&CatTrack.current(SystemClock.uptimeMillis()-svc.frameUptime,budget)){
        v.recognized();
        if(sendCat(cat,budget)){
          finder.tapped(cat);
          if(finder.foundOnShelf())log("抓猫 · 工作间柜内已点击猫身，等待感谢信");
          return true;
        }
        // false is only returned for expiry before dispatch, never a lost receipt.
      }
      if(attempt!=0)return false;
      long old=svc.frameUptime;
      int[] heading=CatTrack.header(v);
      catShot();
      if(epoch!=svc.focusEpoch||display!=svc.shotDisplay||window!=svc.shotWindowId)
        throw new DailyService.ScreenChanged();
      if(layout!=v.layoutVersion||connection.recoveries!=network||svc.frameUptime<=old
          ||!FrameGuard.stable(heading,CatTrack.header(v))
          ||!CatTrack.current(SystemClock.uptimeMillis()-svc.frameUptime,CatTrack.STILL)
          ||CatLetter.likely(this)||successReward()){
        finder.resetView();return false;
      }
      Point current=finder.reacquire(v,svc.frameUptime);
      if(!v.input.trackedFrame(this,current)){finder.track.reset();return false;}
      cat=current;
    }
    return false;
  }

  boolean sendCat(Point cat,int budget)throws Exception{
    return trackedTap(cat,budget);
  }

  boolean trackedTap(Point p,int budget)throws Exception{
    if(!v.input.trackedFrame(this,p))return false;
    float x=v.sx(p.x),y=v.sy(p.y);
    return svc.gesture(token,x,y,x,y,34,true,v.recognizedAt,budget);
  }

  // Only on a known page with a top-left return control. The game can inset
  // its HUD while still painting the full width (no removable black bars).
  Point pageBack() throws Exception {
    if (v.unitX() < .985f || v.unitY() < .985f) {
      Point arrow = tpl("readEventBack");
      if (arrow != null) return arrow;
      // Same title strip: the home glyph is 182 UI units right of the arrow.
      Point house = first(TOP,"@zhuye","@zhuye1","@zhuye2");
      if (house != null && house.y < 61 && house.x < 385) {
        int x = house.x - Math.round(182 * v.unitX());
        Rect band = v.layoutArea(new Rect(16,4,85,64));
        if (band.contains(x,house.y)) return new Point(x,house.y);
      }
      if (v.unitX() < .985f)
        throw new Exception("当前页的返回箭头未读清，未点击屏幕边缘");
    }
    return v.anchored(55,32,0,0);
  }

  Point profileEntry() throws Exception {
    if (v.unitX()<.985f) HomeMenu.field(v);
    return v.anchored(45,45,0,0);
  }

  void back() throws Exception {
    v.input.reviewNavigation(this,null);
    svc.checkedBack(token);
  }

  void xy(int x, int y) throws Exception {
    touch(new Point(x, y));
  }

  void swipe(int x, int y, int X, int Y) throws Exception {
    drag(x, y, X, Y, 285);
  }

  void drag(int x, int y, int X, int Y, int duration) throws Exception {
    if(!Vision.ALL.contains(x,y)||!Vision.ALL.contains(X,Y))throw new Exception("滑动范围超出当前页面");
    v.input.verifySlide(this,new Point(x,y),new Point(X,Y));
    svc.gesture(token, v.sx(x), v.sy(y), v.sx(X), v.sy(Y), duration, false, v.recognizedAt);
    nextRead = SystemClock.elapsedRealtime() + 160;
  }

  interface PageProof {boolean present()throws Exception;}
  interface ScrollMove {void move()throws Exception;}
  // Only for non-consuming lists. If the first reference itself was moving,
  // discard it, check the same page again and compute the path from the new frame.
  void scrollList(PageProof samePage,ScrollMove move)throws Exception{
    long epoch=svc.focusEpoch;
    int display=svc.shotDisplay,window=svc.shotWindowId;
    for(int attempt=0;;attempt++){
      try{
        boolean previous=listReview;
        listReview=true;
        try{move.move();return;}finally{listReview=previous;}
      }
      catch(FrameGuard.SlideBusy|FrameGuard.NotSent busy){
        if(attempt>=2)throw busy;
        progress("列表仍在移动，重新定位后再滑动");
        sleep(280);watch();
        if(epoch!=svc.focusEpoch||display!=svc.shotDisplay||window!=svc.shotWindowId)
          throw new DailyService.ScreenChanged();
        if(!samePage.present()||rewardVisible())throw new Exception("翻页时列表已改变，未再次滑动");
        log("翻页 · 初次手势未发出，已重新核对列表，第 "+(attempt+1)+" 次");
      }
    }
  }

  // Reuse a gesture lane only while its coordinate system is still valid.
  // Re-evaluate the page after a local veto. Never retry an ambiguous gesture.
  private PageProof sameLane(PageProof page){
    long layout=v.layoutVersion;
    int inset=v.margin(),right=v.rightMargin();
    return ()->page.present()&&v.layoutVersion==layout&&v.margin()==inset&&v.rightMargin()==right;
  }
  void listDrag(PageProof page,int x,int y,int endX,int endY,int duration)throws Exception{
    scrollList(sameLane(page),()->drag(x,y,endX,endY,duration));
  }
  void listSwipe(PageProof page,int x,int y,int endX,int endY)throws Exception{
    scrollList(sameLane(page),()->swipe(x,y,endX,endY));
  }

  Point tpl(String name) throws Exception {
    Point themed = HomeMenu.button(v, name);
    return themed != null ? themed : v.match(name, null);
  }

  boolean has(String name) throws Exception {
    return tpl(name) != null;
  }

  Point txt(String s, Rect roi) throws Exception {
    return v.layoutText(s, roi, false);
  }

  Point exact(String s, Rect roi) throws Exception {
    return v.layoutText(s, roi, true);
  }

  Point menu(Rect area, String label, Collection<String> alternatives) throws Exception {
    Ocr.Word w=MenuText.word(v.words(v.controlArea(area)),label,alternatives);
    return w==null?null:ScreenGeometry.inside(w.box);
  }

  Point menu(Rect area, String label) throws Exception {
    return menu(area, label, Collections.singleton(label));
  }

  Point first(Rect roi, String... spec) throws Exception {
    for (String key : spec) {
      Point pt =
          key.startsWith("@")
              ? tpl(key.substring(1))
              : key.startsWith("~")
                  ? menu(roi, key.substring(1))
                  : key.startsWith("=") ? exact(key.substring(1), roi) : txt(key, roi);
      // Template metadata and the caller's semantic region are independent.
      // A matching glyph elsewhere on the screen is not this page's control.
      if (pt != null && (!key.startsWith("@") || v.controlArea(roi).contains(pt.x,pt.y)))return pt;
    }
    return null;
  }

  static final class PageTimeout extends Exception {
    PageTimeout(String name) {super("未能确认" + name + "页面，请检查游戏画面是否被遮挡");}
  }

  interface ScreenButton {
    Point read() throws Exception;
  }

  final PosterNotice poster = new PosterNotice();
  final LoginNotice loginNotice = new LoginNotice();
  final GameConnection connection = new GameConnection();

  long elapsed() { return connection.elapsed(); }
  long wallTime(){return SystemClock.elapsedRealtime();}

  // Each check uses a fresh frame. A connection dialog takes priority over controls behind it.
  void watch() throws Exception {
    svc.check(token);
    shot();
    svc.check(token);
  }

  Point await(String label, ScreenButton button) throws Exception {
    progress(label);
    ActionWindow waiting=new ActionWindow(this,45000);
    while (true) {
      watch();waiting.check(label);
      Point pt = button.read();
      if (pt != null) return pt;
      if (p.optBoolean("popups", true)) closeNotice();
    }
  }

  private Point preparedButton;
  private boolean definitelyUnsent;
  private Runnable cancelReservation;
  void onUnsent(Runnable action){cancelReservation=action;}
  // Finish the visual preflight before opening a durable receipt. Any uncertainty
  // after this boundary leaves the receipt pending and never resends the tap.
  private void preflight(Point button,Point... evidence)throws Exception{
    if(button==null||!Vision.ALL.contains(button.x,button.y))throw new Exception("提交按钮不在可见区域");
    v.input.verify(this,button,true,true,evidence);
    svc.check(token);
    cancelReservation=null;definitelyUnsent=false;
  }
  private void sendPrepared(Point button)throws Exception{
    preparedButton=button;
    try{submit(button);}
    catch(Exception failure){
      if((definitelyUnsent||failure instanceof FrameGuard.NotSent)&&cancelReservation!=null)cancelReservation.run();
      throw failure;
    }finally{preparedButton=null;cancelReservation=null;}
  }
  void verifiedSubmit(Point button,Runnable begin,Point... evidence)throws Exception{
    preflight(button,evidence);
    if(begin!=null)begin.run();
    sendPrepared(button);
  }

  // A rejected preview must not invalidate confirmed stock. After the durable
  // write the outcome can be ambiguous, so only a game receipt may settle it.
  MaterialLedger change(Point button,String source,Map<String,Integer> delta,Runnable begin,
      Point... evidence)throws Exception{
    preflight(button,evidence);
    MaterialLedger receipt=new MaterialLedger(this,source,delta);
    boolean reserved=false;
    try{
      if(begin!=null)begin.run();
      reserved=true;
      sendPrepared(button);
      return receipt;
    }catch(Exception failure){
      if(!reserved||definitelyUnsent||failure instanceof FrameGuard.NotSent)receipt.cancelBeforeSend();
      throw failure;
    }
  }
  void checkGame()throws Exception{svc.guard(token);}

  // A missing gesture receipt is ambiguous. Hand control to the result reader, never re-submit.
  void submit(Point button) throws Exception {
    definitelyUnsent=false;
    try {
      checkedTouch(button);
    } catch (FrameGuard.NotSent cancelled) {
      throw cancelled;
    } catch (DailyService.ScreenChanged | java.util.concurrent.TimeoutException ex) {
      svc.check(token);
      if(definitelyUnsent)throw new FrameGuard.NotSent();
      progress("点击回执中断，等待游戏确认结果");
    }
  }

  // Request a second frame while preserving navigation's lost-receipt handling.
  // A stale non-consuming door is rediscovered from the next observation.
  void checkedNavigate(Point button)throws Exception{
    boolean old=reviewNavigation;
    reviewNavigation=true;
    try{navigate(button);}finally{reviewNavigation=old;}
  }

  void navigate(Point button) throws Exception {
    navigationDeferred=false;
    navigationAcknowledged=SweepResult.tapNavigation(this,button);
  }

  // Only a positively identified, non-consuming control may be retried on its original page.
  void openPage(String name, ScreenButton source, ScreenButton destination) throws Exception {
    openPage(name, source, destination, 60000);
  }

  void openPage(String name, ScreenButton source, ScreenButton destination, long timeout) throws Exception {
    progress("等待" + name);
    long started = elapsed(), epoch = svc.focusEpoch;
    int attempts = 0, stable = 0;
    long layout=v==null?-1:v.layoutVersion;
    long nextTap = 0, nextCheck = 0;
    Point sent=null;
    int repeats=0;
    boolean blocked = false;
    Point previous = null;
    while (true) {
      watch();
      if (destination.read() != null) {
        progress("已进入" + name);
        log("页面已确认 · " + name);
        return;
      }
      long currentLayout=v==null?-1:v.layoutVersion;
      if (layout!=currentLayout || epoch!=svc.focusEpoch) {
        layout=currentLayout;
        previous=sent=null;
        stable=repeats=0;
        blocked=false;
        if(epoch!=svc.focusEpoch)started=elapsed();
        epoch=svc.focusEpoch;
      }
      if (timeout > 0 && elapsed() - started >= timeout)
        throw new PageTimeout(name);
      // A collect request can return to the map for a frame before the reward
      // covers it. Let an explicit reward destination (e.g. cat letters) win,
      // otherwise discard the old source and rediscover it after dismissal.
      if (clearLateReward(name)) {
        previous = sent = null;
        stable = repeats = 0;
        blocked = false;
        nextTap = nextCheck = 0;
        continue;
      }
      Point here = source.read();
      if (!ScreenGeometry.close(here,previous,9))stable=0;
      previous = here;
      if (here == null) {
        if (!blocked && p.optBoolean("popups", true)) closeNotice();
        continue;
      }
      long now = elapsed();
      if (++stable < (attempts == 0 ? 1 : 3) || now < nextTap) continue;
      if (attempts >= 2 && now >= nextCheck) {
        TouchCheck.Result receipt = checkNavigationTouch(here);
        if (receipt == TouchCheck.Result.RECEIVED) {
          log("触摸已送达 · 重新确认「" + name + "」入口");
          progress("触摸正常，重新识别" + name);
          nextCheck = now + 30000;
          blocked = false;
        } else {
          String message = receipt == TouchCheck.Result.MISSING
              ? "系统未送达触摸，8 秒后复测。持续无响应可重启模拟器或设备"
              : "触摸检测暂不可用，等待游戏窗口就绪";
          if (!blocked) log(name + " · " + message);
          progress(message);
          blocked = true;
          nextTap = nextCheck = now + (receipt == TouchCheck.Result.MISSING ? 8000 : 1500);
        }
        stable = 0;
        continue;  // Refresh the game frame after the diagnostic window has been removed.
      }
      if (blocked) continue;
      if (repeats>=6)throw new PageTimeout(name);
      if (sent==null || Math.abs(here.x-sent.x)>12 || Math.abs(here.y-sent.y)>12) repeats=0;
      if (repeats>=3 && (here.x<174 || here.x>1106 || here.y<64 || here.y>656))
        throw new Exception(name+"入口连续三次无变化，已停止重复点击"+
            (v==null?"":" · "+v.viewW+"×"+v.viewH+" · 内缩 "+v.margin())+" · 位置 "+here.x+","+here.y);
      sent=new Point(here);
      repeats++;
      navigate(here);
      if(navigationDeferred){
        // A rejected animation frame is not a lost or failed physical tap.
        previous=null;stable=0;repeats--;nextTap=elapsed()+180;
        continue;
      }
      if (++attempts <= 3) log("导航 · 已点「" + name + "」第 " + attempts + " 次");
      nextTap = elapsed() + Math.min(5000L, attempts * 1300L);
      stable = 0;
    }
  }

  TouchCheck.Result checkNavigationTouch(Point button) throws Exception {
    return TouchCheck.run(svc, token, v.sx(button.x), v.sy(button.y));
  }

  // The caller must discard the old button and recognize the page again.
  void checkStalledTouch(String label, Point button) throws Exception {
    long epoch = svc.focusEpoch;
    progress(label + "未变化，检测系统触摸");
    TouchCheck.Result result = checkNavigationTouch(button);
    if (result != TouchCheck.Result.RECEIVED) {
      log(label + (result == TouchCheck.Result.MISSING
          ? " · 系统未送达触摸，暂停游戏点击并复测" : " · 等待触摸检测窗口"));
      sleep(result == TouchCheck.Result.MISSING ? 1600 : 500);
      if (epoch != svc.focusEpoch) throw new DailyService.ScreenChanged();
      result = checkNavigationTouch(button);
    }
    if (epoch != svc.focusEpoch) throw new DailyService.ScreenChanged();
    if (result != TouchCheck.Result.RECEIVED)
      throw new TouchCheck.Failure(label + (result == TouchCheck.Result.MISSING
          ? " · 系统未送达触摸，请检查模拟器触控后重试"
          : " · 无法核实触摸送达，请检查游戏窗口"));
    log(label + " · 触摸检测通过，重新识别页面");
    sleep(220);
  }

  String eventReturnTitle() throws Exception {
    if (eventReturnLabels == null) {
      GameData data = new GameData(store);
      eventReturnLabels = new HashSet<>(data.eventStatus.keySet());
      for (int i = 0; i < data.stages.length(); i++) {
        JSONArray row = data.stages.getJSONArray(i);
        if ("活动限时".equals(row.optString(0)))
          eventReturnLabels.addAll(Arrays.asList(row.optString(1).split("／")));
      }
    }
    return EventLayout.heading(
        new GameReader.Screen(v.words(new Rect(66, 5, 911, 77))), eventReturnLabels);
  }

  boolean successReward() throws Exception {
    return has("rewards") || has("rewardBlank");
  }

  boolean rewardVisible() throws Exception {
    return successReward() || txt("点击空白处返回", BOTTOM) != null;
  }

  boolean clearLateReward(String name) throws Exception {
    if (!successReward()) return false;
    log("导航 · " + name + "前收起延迟出现的奖励");
    progress("收起奖励，再核对" + name);
    dismissReward();
    progress("等待" + name);
    return true;
  }

  // A reward animation can initially ignore a dismissal. Only tap while its own prompt is visible.
  void dismissReward() throws Exception {
    long nextTap = 0;
    int clear = 0, attempts = 0;
    boolean checked = false;
    ActionWindow dismissal=new ActionWindow(this,30000);
    while (true) {
      dismissal.check("关闭奖励页");
      if (rewardVisible()) {
        clear = 0;
        if (elapsed() >= nextTap) {
          Point blank = v.anchored(1120,555,1280,720);
          if (attempts == 2 && !checked) {
            checkStalledTouch("关闭奖励页", blank);
            checked = true;
            watch();
            continue;
          }
          if (attempts>=4)throw new TouchCheck.Failure("触摸检测通过，奖励页仍未关闭，已停止重复点击");
          navigationDeferred=false;
          navigate(blank);
          if(!navigationDeferred)attempts++;
          nextTap=elapsed()+(navigationDeferred?240:1500);
        }
      } else if (++clear == 2) return;
      watch();
    }
  }

  boolean settle(ScreenButton terminal) throws Exception {
    progress("等待游戏返回领取结果");
    ActionWindow waiting=new ActionWindow(this,45000);
    int stable=0;long layout=-1;
    while (true) {
      watch();waiting.check("领取结果");
      if (rewardVisible()) {
        dismissReward();
        return true;
      }
      long currentLayout=v==null?-1:v.layoutVersion;
      if(layout!=currentLayout)stable=0;
      layout=currentLayout;
      if(terminal!=null&&terminal.read()!=null){
        if(++stable>=2)return false;
      }else stable=0;
    }
  }

  boolean homeScreen() throws Exception {
    if (HomeMenu.preview(v) || LoginNotice.exitPrompt(this)) return false;
    if (HomeMenu.field(v) != null) return true;
    if (has("homeWarehouseLabel") && has("homeTaskLabel")) return true;
    if (has("homeTasks") && (has("homeRecruit") || has("homeField"))) return true;
    Rect nav = new Rect(696, 627, 1278, 717);
    return txt("物资库", nav) != null
        && txt("任务", nav) != null
        && first(new Rect(896, 70, 1278, 580), "派遣公司", "博物研学", "征集") != null;
  }

  boolean closeNotice() throws Exception {
    if (signPanel() || has("sweepDialog") || has("recruitCount")) return false;
    Point close = first(TOP, "@cha_x_big", "@cha_tanchuang", "@cha_x", "@ks_cha", "@tc_cha");
    if (close == null) return false;
    if (first(ALL, "公告", "活动说明", "更新说明", "今日不再提示") != null) {
      touch(close);
      return true;
    }
    return false;
  }

  boolean signPanel() throws Exception {
    return has("signX") && (has("signHeading") || has("signPanel") || txt("月签到", TOP) != null);
  }

  void home() throws Exception {
    home(false);
  }

  void home(boolean keepCalendar) throws Exception {
    home(keepCalendar, false);
  }

  // An adjacent reward job can use the other tab on the screen already open.
  void home(boolean keepCalendar, boolean allowTaskPage) throws Exception {
    home(keepCalendar, allowTaskPage, null);
  }

  void home(boolean keepCalendar, boolean allowTaskPage, ScreenButton arrived) throws Exception {
    progress(allowTaskPage?"返回任务列表":"返回游戏主页");
    ActionWindow returning=new ActionWindow(this,90000);
    String lastPage = "";
    int returnAttempts = 0, stablePage = 0, exchangeExits = 0;
    String previousPage = "";
    long lastReturn = 0;
    Point lastSweepCancel = null;
    long sweepCancelledAt = 0;
    while (true) {
      watch();
      if (arrived != null && arrived.read() != null) return;
      returning.check("返回主页");
      if (loginNotice.handle(this)) continue;
      if (HomeMenu.preview(v)) {
        navigate(pageBack());
        sleep(550);
        continue;
      }
      if (closeRecruitResults(false)) continue;
      if (RecruitPicker.cancelIfOpen(this)) continue;
      if (senseResult()) {
        leaveSenseResult();
        continue;
      }
      if (successReward()) {
        dismissReward();
        continue;
      }
      if (signPanel()) {
        if (keepCalendar) return;
        navigate(tpl("signX"));
        sleep(450);
        continue;
      }
      if (allowTaskPage && TaskRewards.onPage(this) && !rewardVisible()) return;
      if (SweepResult.visible(this)) {
        SweepResult.leave(this);
        continue;
      }
      Point cancelSweep = SweepNotice.cancelForHome(this);
      if (cancelSweep != null) {
        if (lastSweepCancel == null
            || Math.abs(lastSweepCancel.x - cancelSweep.x) > 70
            || elapsed() - sweepCancelledAt >= 1300) {
          touch(cancelSweep);
          lastSweepCancel = cancelSweep;
          sweepCancelledAt = elapsed();
        }
        continue;
      }
      boolean notices = has("eventPage") || exact("运营活动", new Rect(65, 5, 217, 58)) != null;
      Point back = notices ? pageBack() : tpl("readEventBack");
      String page = notices ? "运营活动" : back == null ? "" : eventReturnTitle();
      stablePage = !page.isEmpty() && page.equals(previousPage) ? stablePage + 1 : 1;
      previousPage = page;
      if (!page.isEmpty()) {
        if (!page.equals(lastPage)) returnAttempts = 0;
        if (returnAttempts == 0 || stablePage >= 2 && elapsed() - lastReturn >= 1500) {
          if(returnAttempts>=4)throw new PageTimeout("离开"+page);
          navigate(back);
          lastPage = page;
          returnAttempts++;
          stablePage = 0;
          lastReturn = elapsed();
        }
        continue;
      }
      if (TaskRewards.profileExit(this) != null) {
        openPage("离开收藏家履历", () -> TaskRewards.profileExit(this),
            () -> TaskRewards.profileExit(this) == null && homeScreen() ? new Point() : null);
        continue;
      }
      if (homeScreen()) return;
      if (lastReturn > 0 && elapsed() - lastReturn < 1300) continue;
      if (rewardVisible()) {
        dismissReward();
        continue;
      }
      if (has("teaDone") || "tea".equals(task) && TeaConversation.resultVisible(this)) {
        navigate(CompanyDoors.back(this));
        lastReturn=elapsed();
        continue;
      }
      if (p.optBoolean("popups", true) && closeNotice()) continue;
      if (FieldPreview.anchor(this) != null) {
        Point cancel = exact("取消", new Rect(286, 343, 656, 706));
        if (cancel != null) {
          touch(cancel);
          continue;
        }
      }
      Point leaveRoster = FavorBook.returnButton(this);
      if (leaveRoster != null) {
        progress(allowTaskPage?"正在离开器者页面，返回任务列表":"正在离开器者页面");
        navigate(leaveRoster);
        lastReturn = elapsed();
        continue;
      }
      Point h = first(TOP, "@zhuye", "@zhuye1", "@zhuye2");
      if (h != null) {
        navigate(h);
        lastReturn = elapsed();
        continue;
      }
      // Check the exchange itself before generic shortcuts. A status
      // overlay may also contain the word "任务" near the top of the screen.
      Point exchangeBack = WeeklyExchange.returnButton(this);
      if (exchangeBack != null) {
        if (++exchangeExits > 3) throw new Exception("物质交换机未能返回，请核对周常进度");
        progress(allowTaskPage ? "返回周常任务核对进度" : "离开物质交换机");
        navigate(exchangeBack);
        lastReturn = elapsed();
        sleep(480);
        continue;
      }
      if (first(
              TOP,
              "@tuichupaiqiangongsi",
              "@tuichubangongshi",
              "@chashi_tuichu",
              "@hanghui_fanhui",
              "返回")
          != null) {
        navigate(pageBack());
        lastReturn = elapsed();
        continue;
      }
      if (first(
              TOP, "任务", "行会", "茶室", "演训", "商亭", "征集", "工作间", "办公室", "博览厅", "用户中心", "账号中心", "账户中心",
              "账号管理", "账号与安全", "设置", "个人信息", "个人资料", "收藏家信息", "执行", "速通", "战前准备", "品茗", "持正护法")
          != null) {
        navigate(pageBack());
        lastReturn = elapsed();
        continue;
      }
      if (exact("资源", StockScanner.RAIL) != null && exact("票券", StockScanner.RAIL) != null) {
        back();
        sleep(680);
        continue;
      }
      sleep(135);
    }
  }

  boolean loginBox() throws Exception {
    return has("loginEnter") || exact("进入游戏", new Rect(350, 335, 930, 525)) != null;
  }

  boolean loginTitle() throws Exception {
    return LoginNotice.titlePrompt(this) != null;
  }

  void saveEventReport(String result) {
    String time =
        new java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.getDefault())
            .format(new java.util.Date());
    GameData.prefs(store)
        .edit()
        .putString("eventReport", time + " · " + result)
        .putLong("changed", System.currentTimeMillis())
        .apply();
  }

  void run() throws Exception {
    try(Ocr.Batch sessions=new Ocr.Batch()){run(sessions);}
  }

  void run(Ocr.Batch sessions) throws Exception {
    stage("准备执行", "等待游戏窗口");
    log("准备执行 · " + p.optString("name"));
    ActionWindow starting=new ActionWindow(this,90000);
    while (!svc.inGame()) {starting.check("等待游戏窗口");sleep(300);}
    stage("连接游戏", "加载文字识别");
    try {
      v = new Vision(svc, sessions.get(svc));
      if ("journeyHere".equals(p.optString("tradeAction"))) {
        if(p.optBoolean("batchRun"))throw new Exception("当前游戏签到仅支持单独启动");
        endDetail=new JourneyRun(this).run();
        endTitle=endDetail.startsWith("待核对")?"活动签到待核对":"活动签到结束";
        log(endTitle+" · "+endDetail);return;
      }
      if (WinterRun.mode(p.optString("winterAction"))) {
        if(scope.mode==RunScope.Mode.CURRENT)scope.verifyForeground(this);
        endDetail = new WinterRun(this).run();
        endTitle = "winterCurrent".equals(p.optString("winterAction"))?"冬谷本场结束":
            "winterAuto".equals(p.optString("winterAction"))?"冬谷连打结束":"冬谷检查结束";
        log(endTitle+" · "+endDetail);
        return;
      }
      if (p.optBoolean("eventBattle") && !p.optBoolean("eventOnly")) {
        if(new SeasonBook(store,p).differentBoard())throw new Exception("主活动已变，请检查活动更新，原战斗编队未执行");
        scope.verifyForeground(this);
        endDetail = new EventCombat(this).run();
        endTitle = "自动活动完成";
        finishFavor();
        log(endTitle+" · "+endDetail);
        return;
      }
      if (p.optBoolean("trialOnly")) {
        endDetail = new TrialRun(this).run();
        endTitle = "自动试炼完成";
        log(endTitle + " · " + endDetail);
        return;
      }
      if (p.optBoolean("researchOnly")) {
        endDetail = new ResearchRun(this).run();
        endTitle = "自动研学完成";
        log(endTitle + " · " + endDetail);
        return;
      }
      if (p.optBoolean("browseGame") || p.optBoolean("readGame")) {
        scope.verifyForeground(this);
        GameReader reader = new GameReader(this);
        if (p.optBoolean("eventOnly")) {
          try {
            endDetail = reader.scan();
            saveEventReport(endDetail);
          } catch (Exception ex) {
            saveEventReport("检查中止 · " + (ex.getMessage() == null ? "可查看执行记录" : ex.getMessage()));
            throw ex;
          }
        } else endDetail = p.optBoolean("browseGame") ? reader.browse() : reader.scan();
        log("游戏资料 · " + endDetail);
        return;
      }
      stage("核对当前账号", "识别登录状态");
      PhoneGate gate = new PhoneGate(this);
      gate.verify();
      scope.verifiedProfile(this);
      String identity =
          gate.matchedNickname.isEmpty()
              ? (gate.manual ? "已在游戏内确认账号" : "已确认手机号")
              : "主界面昵称已匹配 · " + gate.matchedNickname;
      log(identity + " · " + Phones.mask(p.optString("phone")));
      if(p.optBoolean(Series.RUN)){Series.run(this,gate);return;}
      if (p.has("singleTask")) {
        String id = p.optString("singleTask");
        if (!OverlayActions.single(id)) throw new Exception("无法执行未知单项");
        task = id;
        String label = id.equals("sign") ? "每日签到" : Store.label(id);
        stage(label + "  1 / 1", "正在定位游戏页面");
        svc.guard(token);
        log("开始单项 · " + label);
        endDetail = id.equals("sign") ? checkSign(gate) : runTask(id, false);
        if (TaskRewards.isRewardTask(id)) TaskRewards.leave(this);
        endTitle = label + "结束";
        finishFavor();
        log(endTitle + " · " + endDetail);
        return;
      }
      String demo=p.optString("demoAction");
      if(!demo.isEmpty()){
        DemoRun run=new DemoRun(this,demo);
        endDetail=run.run();
        endTitle=run.title+(run.scan?"检查结束":"执行结束");
        log(endTitle+" · "+endDetail);return;
      }
      String season=p.optString("seasonAction");
      if(!season.isEmpty()){
        endDetail=new SeasonRun(this).run(season);
        endTitle=season.equals("seasonBuy")?"活动兑换结束":season.equals("seasonStory")?"活动剧情结束":season.equals("seasonRead")?"活动商店读取结束":"剧情目录读取结束";
        log(endTitle+" · "+endDetail);return;
      }
      String trade=p.optString("tradeAction");
      if(!trade.isEmpty()){
        if(Store.accountKey(p).isEmpty())throw new Exception("请先核对兑换账号");
        boolean journey=trade.equals("journey");
        endTitle=journey?"活动签到结束":trade.equals("marketRead")?"兑换库存读取结束":"物资兑换结束";
        endDetail=journey?new JourneyRun(this).run():new TradeRun(this).run(trade);
        if(journey&&endDetail.startsWith("待核对"))endTitle="活动签到待核对";
        log(endTitle+" · "+endDetail);return;
      }
      String extra=p.optString("growthAction");
      if(!extra.isEmpty()){
        if(extra.equals("gearRead")){
          endDetail=GrowthGear.readCandidate(this);endTitle="武器检查结束";
          log(endTitle+" · "+endDetail);return;
        }
        if(GrowthProject.mode(p)==GrowthProject.FAVOR&&(extra.equals("growth")||extra.equals("preview"))){
          boolean preview=extra.equals("preview");
          endDetail=new FavorPromotion(this).run(preview,null);
          endTitle=preview?"好感度同步结束":"好感度突破结束";
          log(endTitle+" · "+endDetail);
          return;
        }
        boolean archive=extra.equals("dress")||extra.equals("awaken")||extra.equals("teaScan");
        endDetail=extra.equals("teaScan")?new TeaAffinity(this).run():archive?new WardrobeScan(this).run(extra):new GrowthRun(this).run(extra.equals("preview"));
        endTitle=archive?"资料检查结束":extra.equals("preview")?"材料检查结束":"培养结束";
        log(endTitle+" · "+endDetail);
        return;
      }
      if (p.optBoolean("weeklyOnly") || p.optBoolean("favorOnly")) {
        if(p.optBoolean("favorOnly")){
          stage("检查好感度","读取器者详情和感应进度");
          endDetail=new FavorBook(this).manual();
          endTitle="好感度检查结束";
        }else{
          endDetail=new WeeklyRun(this).run();
          endTitle=p.optBoolean("weeklyScan")?"周常检查结束":"周常执行结束";
          finishFavor();
        }
        log(endTitle+" · "+endDetail);
        return;
      }
      if (p.optBoolean("accountOnly")) {
        endDetail = gate.matchedNickname.isEmpty() ? "当前游戏账号已核对" : "已认出 " + gate.matchedNickname;
        log("账号核对完成");
        return;
      }
      if (p.optBoolean("inventoryOnly")) {
        stage("材料库存  1 / 1", "准备识别");
        endDetail = new StockScanner(this).scan();
        log("材料库存 · " + endDetail);
        return;
      }
      DailyQueue.run(this,gate);
    } finally {
      svc.unlinkProfile(token);
      if (v != null && v.image != null) v.image.recycle();
    }
  }

  void finishFavor() throws Exception {
    if(!scope.owns(this))return;
    Set<String> ready=FavorPromotion.pending(store,p,gainedFavor);
    if(ready.isEmpty())return;
    String result=new FavorPromotion(this).run(false,ready);
    log("自动突破 · "+result);
    endDetail+=" · "+result;
  }

  String checkSign(PhoneGate gate) throws Exception {
    if (gate.reopenCalendar) SignCalendar.reopen(this);
    String result = gate.checkedCalendar && !gate.reopenCalendar ? "今日已签到（日历已勾选）" : sign();
    if(!gate.reopenCalendar&&result.startsWith("待核对")){
      progress("未见签到日历，从收藏家履历核实");
      SignCalendar.reopen(this);
      result=sign();
    }
    store.rememberSign(p,result);
    return result;
  }

  String runTask(String id, boolean previousCompany) throws Exception {
    boolean member = Store.COMPANY_TASKS.contains(id);
    if ("recruit".equals(id)) {
      watch();
      if (RecruitPicker.open(this)) return new RecruitPicker(this).finish(-1, -1);
    }
    if (TaskRewards.isRewardTask(id)) home(false, true);
    else if (!member) home();
    else if (!previousCompany) home(false, false, this::overviewReady);
    String result = execute(id);
    if ("stamina".equals(id) && result.startsWith("跳过 · ")) home();
    if ("guild".equals(id)) GuildAttendance.leave(this);
    if ("gift".equals(id)) new GiftShop(this).leave();
    if (member) company();
    return result;
  }

  String execute(String id) throws Exception {
    switch (id) {
      case "field":
        return field();
      case "collect":
        return recruit(false);
      case "recruit":
        return recruit(true);
      case "resources":
      case "sense":
        return supplies(id.equals("sense"));
      case "machine":
        return machine();
      case "gift":
        return gift();
      case "guild":
        return guild();
      case "daily":
      case "weekly":
        return rewards(id.equals("weekly"));
      case "stamina":
        return new Play(this).stamina();
      case "cats":
        return new Play(this).cats();
      case "tea":
        return new Play(this).tea();
      default:
        throw new Exception("未知任务");
    }
  }

  String sign() throws Exception {
    return SignCalendar.run(this);
  }

  static final Rect COMPANY_CARD = new Rect(1070, 398, 1269, 524);

  Point companyEntry() throws Exception {
    Point label = first(COMPANY_CARD, "@homeCompanyRed", "@homeCompany");
    if (label == null) label = v.matchLayout("paiqiangongsi", COMPANY_CARD);
    if (label == null) label = menu(COMPANY_CARD, "派遣公司");
    return label == null ? null : new Point(label.x, Math.min(515, label.y + 62));
  }

  boolean companyOverview() throws Exception {
    if (senseResult() || rewardVisible() || machinePanel() != null) return false;
    Point order = tpl("companyOrderMark"), guide = tpl("companyGuideMark");
    boolean rail = order != null && guide != null
        && Math.abs(order.x - guide.x) < 18 && guide.y - order.y > 70;
    if (rail || ((order != null || guide != null) &&
        (companyHeading() || exact("快捷前往", new Rect(0, 525, 299, 718)) != null))) return true;
    if ((has("overview") || companyHeading()) && CompanyDoors.hasMapSigns(v)) return true;
    // The map heading shares its back arrow and plaque with room titles.
    if (has("officeRoomTitle") || has("officeRoomLight") || has("workshopRoomTitle") || has("hallRoomTitle") || has("teaRoomMark"))
      return false;
    Rect controls = new Rect(941, 574, 1279, 719);
    if (v.matchLayout("shouquziyuan", controls) != null && v.matchLayout("huoquganying", controls) != null)
      return true;
    return menu(new Rect(30, 3, 204, 66), "派遣公司") != null
        && (menu(controls, "收取资源") != null || menu(controls, "获取感应") != null);
  }

  private boolean companyHeading() throws Exception {
    return exact("派遣公司", new Rect(17, 0, 270, 84)) != null;
  }

  Point machinePanel() throws Exception {
    return v.matchLayout("companyMachineTitle", new Rect(770,80,1090,200));
  }

  Point companyReturn() throws Exception {
    if (senseResult()) return senseDismissPoint();
    if (has("teaDone") || "tea".equals(task) && TeaConversation.resultVisible(this)) return CompanyDoors.back(this);
    if (rewardVisible()) return v.anchored(1120,555,1280,720);
    if (machinePanel() != null) return v.anchored(1184,541,640,360);
    if (companyHeading() || tpl("companyOrderMark") != null || tpl("companyGuideMark") != null) return null;
    if (homeScreen()) return companyEntry();
    Rect title = new Rect(65,4,224,67);
    if (first(title,"@officeRoomTitle","@officeRoomLight","@workshopRoomTitle","@hallRoomTitle","@teaRoomMark",
            "=办公室","=工作间","=博览厅","=茶室") != null) return CompanyDoors.back(this);
    return "tea".equals(task) ? FavorBook.returnButton(this) : null;
  }

  void company() throws Exception {
    openPage("派遣公司", this::companyReturn, this::overviewReady, 30000);
  }

  // The page must stay fully recognizable while the action is missing; a loading frame resets the check.
  Point companyAction(String label, ScreenButton page, ScreenButton button, ScreenButton done) throws Exception {
    progress("检查" + label + "是否可用");
    long absentSince = -1;
    int samples = 0;
    long lastPage = elapsed();
    while (true) {
      watch();
      if (page.read() == null) {
        if (elapsed() - lastPage >= 30000)
          throw new Exception("未能确认" + label + "所在页面");
        absentSince = -1; samples = 0; continue;
      }
      lastPage = elapsed();
      if (done != null && done.read() != null) return null;
      Point hit = button.read();
      if (hit != null) return hit;
      long now = elapsed();
      if (absentSince < 0) absentSince = now;
      if (++samples >= 4 && now - absentSince >= 5500) return null;
    }
  }

  Point overviewReady() throws Exception {
    return companyOverview() ? new Point() : null;
  }

  boolean senseResult() throws Exception {
    return has("senseResultTitle") || has("senseWeeklyLabel");
  }

  private boolean senseResultCaption() throws Exception {
    return senseResult() || first(new Rect(316, 48, 960, 218),
        "感应增加", "感应提升", "器者感应", "感应收获") != null;
  }

  private Point senseDismissPoint() {
    // Empty margin to the right of the scrollable portraits, above the collection buttons.
    return v.middle.at(1160,455);
  }

  void leaveSenseResult() throws Exception {
    openPage("关闭感应结算", () -> senseResultCaption() ? senseDismissPoint() : null,
        () -> overviewReady() != null && !senseResultCaption() ? new Point() : null);
  }

  String supplies(boolean sense) throws Exception {
    if (sense) {
      watch();
      if (senseResult()) {
        leaveSenseResult();
        return "已获取感应";
      }
    }
    company();
    String label = sense ? "获取感应" : "收取资源";
    ScreenButton empty = () -> first(ALL, "暂时没有", "暂无可领", "尚未产生", "没有可领取", "已获取",
        "暂无可收取","暂无可获取","没有可收取","没有可获取","暂无可领取","暂无可结算");
    Rect area = sense ? new Rect(941,583,1081,708) : new Rect(1082,583,1278,707);
    ScreenButton collect = () -> {
      Point hit = tpl(sense ? "senseButton" : "supplyButton");
      boolean parcel=!sense && hit!=null;
      if (hit == null) {
        Point alt = tpl(sense ? "huoquganying" : "shouquziyuan");
        if (alt != null && v.layoutArea(area).contains(alt.x,alt.y)) hit = alt;
      }
      if (hit == null) hit = exact(label, area);
      if (hit == null) return null;
      // The text of 收取资源 is nearly monochrome on the tablet. Inspect
      // the paper parcel only when its complete button matched this frame.
      if(parcel){
        int warm=0;
        for(int dy=-22;dy<=22;dy+=3)for(int dx=-65;dx<=-37;dx+=3){
          int x=hit.x+Math.round(dx*v.unitX()), y=hit.y+Math.round(dy*v.unitY());
          if(!ALL.contains(x,y))continue;
          int c=v.pixels[1280*y+x],red=c>>16&255,green=c>>8&255,blue=c&255;
          if(red>130 && red>green && green>blue && red-blue>15)warm++;
        }
        if(warm>=65)return hit;
      }
      int color = 0;
      for (int y=Math.max(0,hit.y-17); y<=Math.min(719,hit.y+17); y+=2)
        for (int x=Math.max(0,hit.x-23); x<=Math.min(1279,hit.x+23); x+=2) {
          int z=v.pixels[y*1280+x], red=z>>16&255, green=z>>8&255, blue=z&255;
          if (Math.max(red,Math.max(green,blue))-Math.min(red,Math.min(green,blue))>15) color++;
        }
      return color >= 20 ? hit : null;
    };
    Point action = companyAction(label, this::overviewReady, collect, empty);
    if (action == null) return "跳过 · 暂无可领";
    submit(action);
    progress("等待" + label + "结果");
    int cleared = 0;
    long submittedAt = elapsed();
    while (true) {
      watch();
      if (sense && senseResultCaption()) {
        leaveSenseResult();
        return "已获取感应";
      }
      if (rewardVisible()) { dismissReward(); return "已领取"; }
      if (empty.read() != null) return "跳过 · 暂无可领";
      if (overviewReady() != null && collect.read() == null) {
        if (++cleared >= 3) return "已确认" + label + "按钮不可用";
      } else cleared = 0;
      if (elapsed() - submittedAt >= 20000)
        throw new Exception(label + "已点击，未能确认领取结果");
    }
  }

  String machine() throws Exception {
    return new OfficeMachine(this).run();
  }

  String guild() throws Exception {
    return GuildAttendance.collect(this);
  }

  String gift() throws Exception {
    return new GiftShop(this).collect();
  }

  boolean dailyGiftDialog() throws Exception {
    if (first(new Rect(711, 149, 928, 228), "@giftDetailsHeading", "=商品内容") == null) return false;
    List<String> products = GiftShop.PRODUCTS;
    List<Ocr.Word> labels = v.words(v.anchored(new Rect(354,144,657,238),640,360));
    for (Ocr.Word w : labels) {
      String name = MenuText.resolve(w.text, products);
      if (name.equals("冬谷每周补贴") || name.equals("冬谷每月补贴")) return false;
    }
    return has("giftProduct") || MenuText.word(labels, "冬谷每日补贴", products) != null;
  }

  Point freeGiftButton() throws Exception {
    Rect price = v.anchored(new Rect(397,505,602,561),640,360);
    for (Ocr.Word w : v.words(price)) if (w.text.matches(".*[0-9０-９¥￥元].*")) return null;
    if (first(price, "@shopFree", "=免费") == null) return null;
    return SweepResult.enabledRed(this, first(new Rect(716, 497, 913, 579), "@shopBuy", "=购买"));
  }

  String rewards(boolean weekly) throws Exception {
    return new TaskRewards(this, weekly).collect();
  }

  String field() throws Exception {
    ScreenButton card = () -> first(new Rect(365, 235, 1278, 711),
        "@fieldCard", "@tongshikechengwaiqin", "~通识课程", "~通识外勤", "外勤");
    openPage("演训", () -> homeScreen() ? first(ALL, "@homeField", "@yanxun", "=演训") : null,
        () -> FieldPreview.map(this) ? new Point() : homeScreen() ? null : card.read());
    openPage("通识外勤", card, () -> FieldPreview.map(this) ? new Point() : null);
    boolean collected = false;
    int claims = 0, unchanged = 0, dispatchReads = 0;
    long deadline = elapsed() + 60000;
    while (true) {
      watch();
      if (elapsed() >= deadline) throw new Exception("外勤地图状态未确认，未派出");
      if (rewardVisible()) {dismissReward(); collected=true;dispatchReads=0;continue;}
      if (FieldPreview.running(this)) return collected || claims>0 ? "已领取，剩余外勤进行中" : "跳过 · 外勤仍在进行中";
      Point receive=FieldPreview.receive(this);
      if (receive==null && FieldPreview.dispatch(this)!=null) {
        if (claims>0 && !collected && ++dispatchReads<2) { sleep(280);continue; }
        return dispatchField(p.optInt("hours", 20));
      }
      dispatchReads=0;
      Point ready=receive==null?FieldPreview.ready(this):null;
      if (receive==null && ready==null) {unchanged=0;continue;}
      // Only re-open a still-confirmed claim. Never repeat a dispatch.
      if (claims>0 && ++unchanged<5) continue;
      if (claims>=3) throw new Exception("外勤领取后仍在原页，未重复派出");
      if (receive==null) {
        openPage("外勤收获", () -> FieldPreview.ready(this),
            () -> FieldPreview.receive(this), 20000);
        receive=FieldPreview.receive(this);
      }
      sleep(230);watch();
      Point stable=FieldPreview.receive(this);
      if (receive==null||stable==null||Math.abs(stable.y-receive.y)>8) continue;
      submit(stable);
      claims++;unchanged=0;
      progress("核对外勤收获和可派出状态");
      sleep(470);
    }
  }

  String dispatchField(int hours) throws Exception {
    openPage("统一外勤", () -> FieldPreview.dispatch(this),
        () -> successReward() ? null : FieldPreview.anchor(this), 45000);
    progress("核对外勤时长 " + hours + "小时");
    long lastTap = 0, deadline = elapsed()+45000;
    int attempts = 0, stable = 0;
    Point confirm = null;
    while (true) {
      watch();
      if(elapsed()>=deadline)throw new Exception("未能核对外勤时长，未提交派出");
      if(clearLateReward("外勤时长")) {stable=0;continue;}
      FieldPreview preview = FieldPreview.read(this, FieldPreview.anchor(this));
      if (preview == null || preview.option(hours) == null) {
        stable = 0;
        continue;
      }
      if (preview.selected(hours)) {
        if (++stable < 2) continue;
        Rect buttons = new Rect(660, Math.max(330, preview.row.y + 95), 1050, 710);
        confirm = v.match("querenwaiqin", buttons);
        if (confirm == null) confirm = exact("确认", buttons);
        if (confirm != null) break;
      } else {
        stable = 0;
        if (attempts == 0 || elapsed() - lastTap >= 1500) {
          touch(preview.option(hours));
          attempts++;
          lastTap = elapsed();
        }
      }
    }
    progress("已核对 " + hours + "小时，确认派出");
    submit(confirm);
    log("通识外勤 · 已核对 " + hours + " 小时，已点确认派出");
    progress("已提交外勤，等候派出结果");
    deadline=elapsed()+45000;
    while(true){
      watch();
      if(elapsed()>=deadline)throw new Exception("已提交外勤，未读到派出结果，未重复提交");
      if(clearLateReward("外勤派出结果"))continue;
      if(FieldPreview.running(this))break;
    }
    return "已派出 " + hours + "小时";
  }

  Point recruitEntrance() throws Exception {
    if (homeScreen()) {
      Rect area = v.layoutArea(new Rect(876,510,1108,631));
      Point label = tpl("homeRecruit");
      if (label != null && area.contains(label.x,label.y)) return label;
      label = v.match("qizhezhengji",area);
      return label != null ? label : exact("器者征集",area);
    }
    // Returning from a battle can land on the profile before recruitment.
    Point exit = TaskRewards.profileExit(this);
    return exit != null ? exit : exact("器者征集", LEFT);
  }

  int[] openRecruitQueue() throws Exception {
    ScreenButton list = () -> first(ALL, "@queuePrev", "@queuePrevReady", "@queueNext");
    openPage("器者征集", this::recruitEntrance, list);
    return readQueue(-1);
  }

  // Read-only reconciliation after account verification. Never claim or
  // start a job here, even if the previous submission's receipt is unknown.
  boolean collectionSettled() throws Exception {
    long epoch=svc.focusEpoch;
    home();
    int[] counts=openRecruitQueue();
    svc.check(token);
    if(epoch!=svc.focusEpoch||!scope.owns(this))throw new DailyService.ScreenChanged();
    log("收取征集 · 续跑核对 "+counts[1]+" 个完成、"+counts[0]+" 个征集中、"+counts[2]+" 个空位");
    return counts[1]==0;
  }

  String recruit(boolean start) throws Exception {
    int[] before = openRecruitQueue();
    if (!start) {
      if (before[1] == 0) return "跳过 · 没有待领结果";
      progress("核对全部确认 · 可领取 "+before[1]+" 个队列");
      long until=elapsed()+12000;
      Point claim=null;
      while(claim==null){
        watch();
        if(elapsed()>=until)throw new Exception("未核实征集队列和全部确认按钮，未提交");
        int[] current=queueCounts();
        if(current!=null && Arrays.equals(before,current))claim=collectAll();
      }
      log("收取征集 · 已核对 "+before[1]+" 个完成、"+before[0]+" 个征集中、"+before[2]+" 个空位");
      long epoch=svc.focusEpoch;
      int vetoes=0;
      while(true){
        try{submit(claim);break;}
        catch(FrameGuard.NotSent veto){
          if(++vetoes>3)throw veto;
          sleep(430);watch();
          if(svc.focusEpoch!=epoch)throw new DailyService.ScreenChanged();
          Point again=Arrays.equals(before,queueCounts())?collectAll():null;
          if(!ScreenGeometry.close(claim,again,6))throw veto;
          claim=again;
          log("收取征集 · 全部确认手势未发出，重新核对原队列");
        }
      }
      progress("已提交全部确认，等待征集结果");
      long resultLimit=elapsed()+45000;
      boolean observed = false;
      while (true) {
        watch();
        if (rewardVisible()) {
          dismissReward();
          return "已领取征集结果";
        }
        if(elapsed()>=resultLimit)throw new Exception("征集已点全部确认，未核实结果，未重复提交");
        int[] now = queueCounts();
        if (now != null && now[1] == 0) return "征集结果已确认";
        if (now != null || has("recruitCount") || has("queuePrev") || has("queuePrevReady")) continue;
        if (observed && first(ALL, "@kaishizhengji", "征集中") != null) return "征集结果已确认";
        Point skip = first(TOP, "@tiaoguochouka", "跳过");
        if (skip != null) {
          progress("跳过征集展示");
          navigate(skip);
          observed |= !navigationDeferred;
          sleep(280);
          continue;
        }
        if(closeRecruitResults(true)){
          observed=true;
          continue;
        }
        sleep(240);
      }
    }
    if (before[2] == 0) return "跳过 · 没有可用队列";
    ScreenButton go = () -> first(BOTTOM, "@kaishizhengji", "开始征集");
    RecruitPicker picker = new RecruitPicker(this);
    ScreenButton unavailable = () -> first(ALL, "队列已满", "征集信不足") != null
        || picker.tickets() == 0 ? new Point() : null;
    openPage("征集入口", () -> first(ALL, "@queuePrev", "@queuePrevReady"),
        () -> unavailable.read() != null ? new Point()
            : has("queuePrev") || has("queuePrevReady") ? null : go.read());
    if (unavailable.read() != null) return "跳过 · 队列已满或征集信不足";
    int balance = picker.tickets();
    openPage("征集次数", go, () -> RecruitPicker.open(this) || unavailable.read() != null ? new Point() : null);
    if (!RecruitPicker.open(this)) return "跳过 · 队列已满或征集信不足";
    return picker.finish(before[2], balance);
  }

  // Re-read the selector before each adjustment. Ignore stale frames that still show the old count.
  int selectQuantity(int desired, Rect counter, int limit, Point plus, Point minus, ScreenButton panel)
      throws Exception {
    return ActionWindow.quantity(this,desired,limit,panel,counter,plus,minus);
  }

  int[] readQueue(int expectedEmpty) throws Exception {
    long lastExpand = -1;
    int[] previousCounts = null;
    long began = elapsed();
    while (true) {
      watch();
      if (elapsed() - began > 30000)
        throw new Exception(expectedEmpty < 0 ? "未读清征集队列" : "已提交征集，未能核实队列变化");
      int[] counts = queueCounts();
      if (counts != null && (expectedEmpty < 0 || counts[2] == expectedEmpty)) {
        if (Arrays.equals(counts,previousCounts)) return counts;
        previousCounts=counts;
        continue;
      }
      previousCounts=null;
      if (counts != null || has("recruitCount") || has("queuePrev") || has("queuePrevReady"))
        continue;
      Point expand = tpl("queueNext");
      long now = elapsed();
      if (expand != null && (lastExpand < 0 || now - lastExpand > 1400)) {
        touch(expand);
        lastExpand = now;
      }
    }
  }

  int[] queueCounts() throws Exception {
    if (has("recruitCount") || (!has("queuePrev") && !has("queuePrevReady"))) return null;
    int[] counts = new int[3];
    List<Integer> centers = new ArrayList<>();
    int type = 0;
    for (String key : new String[] {"slotRunning", "slotReady", "slotEmpty"}) {
      for (Point pt : v.find(key, null, 4)) {
        for (int x : centers) if (Math.abs(pt.x - x) < 110*v.unitX()) return null;
        centers.add(pt.x);
        counts[type]++;
      }
      type++;
    }
    if(centers.size()<4)recoverReady(centers,counts);
    if(centers.size()!=4)return null;
    Collections.sort(centers);
    int pitch=(centers.get(3)-centers.get(0))/3;
    for(int i=1;i<4;i++)if(Math.abs(centers.get(i)-centers.get(i-1)-pitch)>pitch*.22f)return null;
    return counts;
  }

  // Recover a missed result only when the same column independently says
  // 完成 and 确认结果, and the latter is still an enabled red button.
  private void recoverReady(List<Integer> centers, int[] counts) throws Exception {
    List<Ocr.Word> words=v.words(v.layoutArea(new Rect(276,396,1268,583)));
    for(Ocr.Word word:words){
      if(!Vision.norm(word.text).equals("确认结果"))continue;
      int x=word.box.centerX(),y=word.box.centerY();
      boolean known=false,complete=false;
      for(int other:centers)if(Math.abs(x-other)<110*v.unitX())known=true;
      if(known || !redClaim(new Point(x,y)))continue;
      for(Ocr.Word status:words){
        int dy=y-status.box.centerY();
        if(Vision.norm(status.text).equals("完成") && Math.abs(status.box.centerX()-x)<28*v.unitX()
            && dy>42*v.unitY() && dy<116*v.unitY())complete=true;
      }
      if(complete){centers.add(x);counts[1]++;}
    }
  }

  // This control only dismisses a result sheet. A red tick alone can also
  // be a purchase or a sweep confirmation. Require the title on recovery.
  private Point recruitResultButton(boolean inCollection)throws Exception{
    if(v==null||v.pixels==null)return null;
    if(!inCollection){
      // Avoid running OCR for every home/navigation frame.
      boolean red=false;
      for(int y=566;y<=678&&!red;y+=6){
        Point p=v.anchored(640,y,640,720);
        red=SweepResult.enabledRed(this,p)!=null;
      }
      if(!red)return null;
    }
    Point caption=txt("征集结果",TOP);
    if(caption==null||caption.x<390||caption.x>890){
      if(!inCollection||!has("recruitResult"))return null;
    }
    Point tick=resultCheck();
    return tick!=null&&Math.abs(tick.x-640)<=100&&tick.y>540?tick:null;
  }
  boolean closeRecruitResults(boolean inCollection)throws Exception{
    Point button=recruitResultButton(inCollection);
    if(button==null)return false;
    long epoch=svc.focusEpoch,layout=v.layoutVersion;
    int window=svc.shotWindowId,display=svc.shotDisplay,issued=0;
    for(int frame=0;frame<12;frame++){
      progress("核对征集结果 · 收起结果页");
      sleep(250);watch();
      if(svc.focusEpoch!=epoch||svc.shotWindowId!=window||svc.shotDisplay!=display)
        throw new DailyService.ScreenChanged();
      Point fresh=recruitResultButton(inCollection);
      if(fresh==null)return true;
      if(layout==v.layoutVersion&&ScreenGeometry.close(button,fresh,5)){
        if(issued>=3)break;
        navigate(fresh);
        if(navigationDeferred)log("征集结果 · 关闭手势未发出，重新定位确认键");
        else {issued++;log("征集结果 · 已点关闭，第 "+issued+" 次");}
        sleep(navigationDeferred?200:800);
        watch();
        if(svc.focusEpoch!=epoch||svc.shotWindowId!=window||svc.shotDisplay!=display)
          throw new DailyService.ScreenChanged();
        fresh=recruitResultButton(inCollection);
        if(fresh==null)return true;
      }
      button=fresh;layout=v.layoutVersion;
    }
    throw new Exception("征集结果未关闭，未重新提交领取");
  }

  private Point resultCheck() throws Exception {
    // A long result row can render a smaller tick than the ordinary dialog.
    // Limit all variants to the bottom-center of a verified result sheet.
    Rect area=v.layoutArea(new Rect(416,545,881,707));
    Point tick=v.match("duigou",area);
    if(tick==null){
      for(float scale:new float[]{.72f,.8f,.9f,.65f}){
        tick=v.scaledMatch("duigou",area,v.unitX()*scale,v.unitY()*scale);
        if(tick!=null)break;
      }
    }
    if(tick==null)tick=first(area,"=确定","=确认");
    return SweepResult.enabledRed(this,tick);
  }

  private Point collectAll() throws Exception {
    Rect area=v.layoutArea(new Rect(797,573,1279,710));
    Point claim=v.match("quanbuqueren",area);
    if(claim==null)claim=v.text("全部确认",area,true);
    return claim!=null && redClaim(claim) ? claim : null;
  }

  private boolean redClaim(Point claim){
    // Sample the red background on either side of the label. 一键加速
    // shares the bottom row and must never be selected by a partial hit.
    int red=0;
    for(int dir:new int[]{-1,1}){
      int hits=0;
      for(int dx=60;dx<=84;dx+=4)for(int dy=-9;dy<=9;dy+=3){
        int x=claim.x+Math.round(dir*dx*v.unitX()), y=claim.y+Math.round(dy*v.unitY());
        if(!ALL.contains(x,y))continue;
        int c=v.pixels[y*1280+x],r=c>>16&255;
        if(r>=88 && r-(c>>8&255)>40 && r-(c&255)>36)hits++;
      }
      if(hits>=17)red++;
    }
    return red==2;
  }


  int number(Rect area) throws Exception {
    Bitmap crop = Bitmap.createBitmap(v.image, area.left, area.top, area.width(), area.height());
    String s;
    try {
      s = v.ocr.line(crop).trim();
    } finally {
      crop.recycle();
    }
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\D*(\\d{1,8})\\D*$").matcher(s);
    if (m.matches()) return Integer.parseInt(m.group(1));
    return -1;
  }
}
