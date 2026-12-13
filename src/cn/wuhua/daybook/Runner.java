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
  final Set<String> gainedFavor = new LinkedHashSet<>();
  long nextRead;
  Set<String> eventReturnLabels;
  String task = "", stageTitle = "正在准备", endTitle = "执行完成", endDetail = "";

  void stage(String title, String line) {
    stageTitle = title;
    progress(line);
  }

  void progress(String line) {
    svc.status(token, stageTitle, line);
  }

  Runner(DailyService s, JSONObject profile, long t) {
    svc = s;
    p = profile;
    token = t;
    store = new Store(s);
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
    while (true) {
      sleep(Math.max(0, nextRead - SystemClock.elapsedRealtime()));
      Bitmap frame = captureFrame();
      Rect game = Vision.viewport(frame);
      if (game.width() < game.height() && !svc.portraitDialogOnLandscape) {
        if(!rotating)progress("等待游戏切换到横屏");
        rotating = true;
        frame.recycle();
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
    return svc.screenshot(token, trackingCat);
  }

  void touch(Point pt) throws Exception {
    if (pt == null) throw new Exception("按钮位置未知");
    svc.gesture(
        token, v.sx(pt.x), v.sy(pt.y), v.sx(pt.x), v.sy(pt.y), 42, false, v.recognizedAt);
    nextRead = SystemClock.elapsedRealtime() + 120;
  }

  boolean tapCat(CatFinder finder, Point cat) throws Exception {
    if (cat == null) return false;
    v.recognized();
    float x = v.sx(cat.x), y = v.sy(cat.y);
    if (!svc.gesture(token, x, y, x, y, 34, true, v.recognizedAt)) return false;
    finder.tapped(cat);
    return true;
  }

  void back() throws Exception {
    svc.guard(token);
    svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
  }

  void xy(int x, int y) throws Exception {
    touch(new Point(x, y));
  }

  void swipe(int x, int y, int X, int Y) throws Exception {
    drag(x, y, X, Y, 285);
  }

  void drag(int x, int y, int X, int Y, int duration) throws Exception {
    svc.gesture(token, v.sx(x), v.sy(y), v.sx(X), v.sy(Y), duration, false, v.recognizedAt);
    nextRead = SystemClock.elapsedRealtime() + 160;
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
    Ocr.Word w = MenuText.word(v.words(area), label, alternatives);
    Rect projected=v.layoutArea(area);
    if(w==null && !projected.equals(area)) w=MenuText.word(v.words(projected),label,alternatives);
    return w == null ? null : new Point(w.box.centerX(), w.box.centerY());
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
      if (pt != null) return pt;
    }
    return null;
  }

  interface ScreenButton {
    Point read() throws Exception;
  }

  final PosterNotice poster = new PosterNotice();
  final LoginNotice loginNotice = new LoginNotice();
  final GameConnection connection = new GameConnection();

  long elapsed() { return connection.elapsed(); }

  // Each check uses a fresh frame. A connection dialog takes priority over controls behind it.
  void watch() throws Exception {
    svc.check(token);
    shot();
    svc.check(token);
  }

  Point await(String label, ScreenButton button) throws Exception {
    progress(label);
    while (true) {
      watch();
      Point pt = button.read();
      if (pt != null) return pt;
      if (p.optBoolean("popups", true)) closeNotice();
    }
  }

  // A missing gesture receipt is ambiguous. Hand control to the result reader, never re-submit.
  void submit(Point button) throws Exception {
    try {
      touch(button);
    } catch (DailyService.ScreenChanged | java.util.concurrent.TimeoutException ex) {
      svc.check(token);
      progress("点击回执中断，等待游戏确认结果");
    }
  }

  void navigate(Point button) throws Exception {
    SweepResult.tapNavigation(this, button);
  }

  // Only a positively identified, non-consuming control may be retried on its original page.
  void openPage(String name, ScreenButton source, ScreenButton destination) throws Exception {
    openPage(name, source, destination, 0);
  }

  void openPage(String name, ScreenButton source, ScreenButton destination, long timeout) throws Exception {
    progress("等待" + name);
    long started = elapsed(), epoch = svc.focusEpoch;
    int attempts = 0, stable = 0;
    long nextTap = 0, nextCheck = 0;
    boolean blocked = false;
    Point previous = null;
    while (true) {
      watch();
      if (destination.read() != null) {
        log("页面已确认 · " + name);
        return;
      }
      if (epoch != svc.focusEpoch) {
        epoch = svc.focusEpoch;
        started = elapsed();
      }
      if (timeout > 0 && elapsed() - started >= timeout)
        throw new Exception("未能确认" + name + "页面，请检查游戏画面是否被遮挡");
      Point here = source.read();
      if (here == null || previous == null
          || Math.abs(here.x - previous.x) > 14 || Math.abs(here.y - previous.y) > 14) stable = 0;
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
      navigate(here);
      if (++attempts <= 3) log("导航 · 已点「" + name + "」第 " + attempts + " 次");
      nextTap = elapsed() + Math.min(5000L, attempts * 1300L);
      stable = 0;
    }
  }

  TouchCheck.Result checkNavigationTouch(Point button) throws Exception {
    return TouchCheck.run(svc, token, v.sx(button.x), v.sy(button.y));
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

  // A reward animation can initially ignore a dismissal. Only tap while its own prompt is visible.
  void dismissReward() throws Exception {
    long nextTap = 0;
    int clear = 0;
    while (true) {
      if (rewardVisible()) {
        clear = 0;
        if (elapsed() >= nextTap) {
          navigate(v.anchored(1120,555,1280,720));
          nextTap = elapsed() + 1500;
        }
      } else if (++clear == 2) return;
      watch();
    }
  }

  boolean settle(ScreenButton terminal) throws Exception {
    progress("等待游戏返回领取结果");
    while (true) {
      watch();
      if (rewardVisible()) {
        dismissReward();
        return true;
      }
      if (terminal != null && terminal.read() != null) return false;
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
    String lastPage = "";
    int returnAttempts = 0, stablePage = 0;
    String previousPage = "";
    long lastReturn = 0;
    Point lastSweepCancel = null;
    long sweepCancelledAt = 0;
    while (true) {
      watch();
      if (arrived != null && arrived.read() != null) return;
      if (loginNotice.handle(this)) continue;
      if (HomeMenu.preview(v)) {
        navigate(v.anchored(55,32,0,0));
        sleep(550);
        continue;
      }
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
      Point back = notices ? v.anchored(55,32,0,0) : tpl("readEventBack");
      String page = notices ? "运营活动" : back == null ? "" : eventReturnTitle();
      stablePage = !page.isEmpty() && page.equals(previousPage) ? stablePage + 1 : 1;
      previousPage = page;
      if (!page.isEmpty()) {
        if (!page.equals(lastPage)) returnAttempts = 0;
        if (returnAttempts == 0 || stablePage >= 2 && elapsed() - lastReturn >= 1500) {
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
      if (has("teaDone")) {
        touch(tpl("teaDone"));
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
      if (first(
              TOP,
              "@tuichupaiqiangongsi",
              "@tuichubangongshi",
              "@chashi_tuichu",
              "@hanghui_fanhui",
              "返回")
          != null) {
        xy(55, 32);
        continue;
      }
      if (first(
              TOP, "任务", "行会", "茶室", "演训", "商亭", "征集", "工作间", "办公室", "博览厅", "用户中心", "账号中心", "账户中心",
              "账号管理", "账号与安全", "设置", "个人信息", "个人资料", "收藏家信息", "执行", "速通", "战前准备", "品茗", "持正护法")
          != null) {
        xy(55, 32);
        continue;
      }
      if (exact("资源", StockScanner.RAIL) != null && exact("票券", StockScanner.RAIL) != null) {
        svc.guard(token);
        svc.performGlobalAction(
            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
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
    return has("loginTitle") || txt("点击任意处进入游戏", new Rect(230, 450, 1050, 710)) != null;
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
    stage("准备执行", "等待游戏窗口");
    log("准备执行 · " + p.optString("name"));
    while (!svc.inGame()) sleep(300);
    stage("连接游戏", "加载文字识别");
    try (Ocr o = new Ocr(svc)) {
      v = new Vision(svc, o);
      if (p.optBoolean("eventBattle") && !p.optBoolean("eventOnly")) {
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
      String identity =
          gate.matchedNickname.isEmpty()
              ? (gate.manual ? "已在游戏内确认账号" : "已确认手机号")
              : "主界面昵称已匹配 · " + gate.matchedNickname;
      log(identity + " · " + Phones.mask(p.optString("phone")));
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
      String trade=p.optString("tradeAction");
      if(!trade.isEmpty()){
        if(Store.accountKey(p).isEmpty())throw new Exception("请先核对兑换账号");
        boolean journey=trade.equals("journey");
        endTitle=journey?"活动签到结束":trade.equals("marketRead")?"兑换库存读取结束":"物资兑换结束";
        endDetail=journey?new JourneyRun(this).run():new TradeRun(this).run(trade);
        log(endTitle+" · "+endDetail);return;
      }
      String extra=p.optString("growthAction");
      if(!extra.isEmpty()){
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
      JSONArray order = Store.flatten(Store.order(p, false), Store.order(p, true));
      int ok = 0, pending = 0, skipped = 0;
      List<String> jobs = new ArrayList<>();
      for (int i = 0; i < order.length(); i++) {
        String id = order.optString(i);
        if (!id.equals("sign") && Store.enabled(p, id)) jobs.add(id);
      }
      int total = jobs.size() + 1, step = 1;
      stage("每日签到  1 / " + total, "检查可领状态");
      boolean signChecked = true;
      try {
        String result = checkSign(gate);
        log("每日签到 · " + result);
      } catch (Exception e) {
        svc.guard(token);
        signChecked = false;
        store.rememberSign(p, "待复核");
        log("待复核 · 每日签到 · " + e.getMessage());
      }
      boolean insideCompany = false;
      for (int i = 0; i < jobs.size(); i++) {
        String id = jobs.get(i);
        task = id;
        stage(Store.label(id) + "  " + (++step) + " / " + total, "正在定位游戏页面");
        svc.guard(token);
        log("开始 · " + Store.label(id));
        try {
          boolean previousCompany = insideCompany;
          insideCompany = Store.COMPANY_TASKS.contains(id);
          String result = runTask(id, previousCompany);
          log(Store.label(id) + " · " + result);
          if (TaskRewards.isRewardTask(id) && (i + 1 == jobs.size() || !TaskRewards.isRewardTask(jobs.get(i + 1))))
            TaskRewards.leave(this);
          if (result.startsWith("跳过 · ")) skipped++;
          else ok++;
        } catch (Exception e) {
          svc.guard(token);
          log("待复核 · " + Store.label(id) + " · " + e.getMessage());
          pending++;
          progress("待复核 · " + e.getMessage());
          try {
            if (insideCompany) company(); else home();
          } catch (Exception navigation) {
            throw new Exception(Store.label(id) + " · " + e.getMessage()
                + (insideCompany ? "。未能返回派遣公司" : "。未能返回主页") + "，后续任务未执行");
          }
        }
      }
      endTitle = signChecked && pending == 0 ? "执行完成" : "执行结束 · 有项目待复核";
      String skippedText = skipped == 0 ? "" : "，跳过 " + skipped + " 项";
      endDetail =
          "完成 "
              + (ok + (signChecked ? 1 : 0))
              + " 项"
              + skippedText
              + "，待复核 "
              + (pending + (signChecked ? 0 : 1))
              + " 项";
      finishFavor();
      log(
          "队列结束 · "
              + (signChecked ? "已检查签到" : "签到待复核")
              + "，完成 "
              + ok
              + " 项可选任务"
              + skippedText
              + "，待复核 "
              + pending
              + " 项可选任务");
    } finally {
      if (v != null && v.image != null) v.image.recycle();
    }
  }

  private void finishFavor() throws Exception {
    Set<String> ready=FavorPromotion.pending(store,p,gainedFavor);
    if(ready.isEmpty())return;
    String result=new FavorPromotion(this).run(false,ready);
    log("自动突破 · "+result);
    endDetail+=" · "+result;
  }

  private String checkSign(PhoneGate gate) throws Exception {
    if (gate.reopenCalendar) SignCalendar.reopen(this);
    String result = gate.checkedCalendar && !gate.reopenCalendar ? "今日已签到（日历已勾选）" : sign();
    store.rememberSign(p, result);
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
    if (has("officeRoomTitle") || has("officeRoomLight") || has("workshopRoomTitle") || has("teaRoomMark"))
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
    if (has("teaDone") && txt("品茗", TOP) != null) return v.anchored(55,32,0,0);
    if (rewardVisible()) return v.anchored(1120,555,1280,720);
    if (machinePanel() != null) return v.anchored(1184,541,640,360);
    if (companyHeading() || tpl("companyOrderMark") != null || tpl("companyGuideMark") != null) return null;
    if (homeScreen()) return companyEntry();
    Rect title = new Rect(65,4,224,67);
    if (first(title,"@officeRoomTitle","@officeRoomLight","@workshopRoomTitle","@teaRoomMark",
            "=办公室","=工作间","=博览厅","=茶室") != null) return v.anchored(55,32,0,0);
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
    return new Point(1160, 455);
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
      if (hit == null) {
        Point alt = tpl(sense ? "huoquganying" : "shouquziyuan");
        if (alt != null && area.contains(alt.x, alt.y)) hit = alt;
      }
      if (hit == null) hit = exact(label, area);
      if (hit == null) return null;
      int color = 0;
      for (int y=hit.y-17; y<=hit.y+17; y+=2)
        for (int x=hit.x-23; x<=hit.x+23; x+=2) {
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
    List<Ocr.Word> labels = v.words(new Rect(354, 144, 657, 238));
    for (Ocr.Word w : labels) {
      String name = MenuText.resolve(w.text, products);
      if (name.equals("冬谷每周补贴") || name.equals("冬谷每月补贴")) return false;
    }
    return has("giftProduct") || MenuText.word(labels, "冬谷每日补贴", products) != null;
  }

  Point freeGiftButton() throws Exception {
    Rect price = new Rect(397, 505, 602, 561);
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
    Rect controls = FieldPreview.CONTROLS;
    while (true) {
      watch();
      if (FieldPreview.running(this)) return collected ? "已领取，剩余外勤进行中" : "跳过 · 外勤仍在进行中";
      Point q = first(controls, "@fieldReady", "=一键领取");
      if (q != null && !collected) {
        ScreenButton receive = () -> first(MODAL, "@fieldCollect", "@lingqu_waiqin2", "=领取");
        openPage("外勤收获", () -> FieldPreview.map(this) ? first(controls,"@fieldReady","=一键领取") : null, receive);
        submit(receive.read());
        settle(null);
        collected = true;
        continue;
      }
      if (FieldPreview.dispatch(this) != null) return dispatchField(p.optInt("hours", 20));
    }
  }

  String dispatchField(int hours) throws Exception {
    openPage("统一外勤", () -> FieldPreview.dispatch(this), () -> FieldPreview.anchor(this));
    progress("核对外勤时长 " + hours + "小时");
    long lastTap = 0;
    int attempts = 0, stable = 0;
    Point confirm = null;
    while (true) {
      watch();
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
    await("已提交外勤，等候派出结果", () -> FieldPreview.running(this) ? new Point() : null);
    return "已派出 " + hours + "小时";
  }

  String recruit(boolean start) throws Exception {
    ScreenButton list = () -> first(ALL, "@queuePrev", "@queuePrevReady", "@queueNext");
    openPage("器者征集", () -> homeScreen() ? first(ALL, "@homeRecruit", "@qizhezhengji", "器者征集")
        : exact("器者征集", LEFT), list);
    int[] before = readQueue(-1);
    if (!start) {
      if (before[1] == 0) return "跳过 · 没有待领结果";
      Point claim = await("等待可领取的征集结果", () -> first(ALL, "@quanbuqueren", "全部确认", "确认结果"));
      submit(claim);
      boolean observed = false;
      while (true) {
        watch();
        if (rewardVisible()) {
          dismissReward();
          return "已领取征集结果";
        }
        int[] now = queueCounts();
        if (now != null && now[1] == 0) return "征集结果已确认";
        if (now != null || has("recruitCount")) continue;
        if (observed && first(ALL, "@kaishizhengji", "征集中") != null) return "征集结果已确认";
        Point skip = first(TOP, "@tiaoguochouka", "跳过");
        if (skip != null) {
          touch(skip);
          observed = true;
          continue;
        }
        Point ok = first(BOTTOM, "@duigou", "=确定", "=确认");
        if (ok != null) {
          touch(ok);
          observed = true;
          continue;
        }
        if (has("recruitResult")) {
          xy(850, 510);
          observed = true;
        } else sleep(470);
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
    int previous = -1, stable = 0;
    long nextChange = 0;
    while (true) {
      watch();
      if (panel.read() == null) { stable = 0; continue; }
      int n = number(counter);
      if (n < 1 || n > limit) { stable = 0; continue; }
      stable = previous == n ? stable + 1 : 1;
      previous = n;
      if (stable < 2) continue;
      if (n == desired) return n;
      if (elapsed() >= nextChange) {
        navigate(n < desired ? plus : minus);
        nextChange = elapsed() + 1200;
        stable = 0;
      }
    }
  }

  int[] readQueue(int expectedEmpty) throws Exception {
    long lastExpand = -1;
    int previousEmpty = -1;
    long began = elapsed();
    while (true) {
      watch();
      if (elapsed() - began > 30000)
        throw new Exception(expectedEmpty < 0 ? "未读清征集队列" : "已提交征集，未能核实队列变化");
      int[] counts = queueCounts();
      if (counts != null && (expectedEmpty < 0 || counts[2] == expectedEmpty)) {
        if (counts[2] == previousEmpty) return counts;
        previousEmpty = counts[2];
        continue;
      }
      previousEmpty = -1;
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
        for (int x : centers) if (Math.abs(pt.x - x) < 110) return null;
        centers.add(pt.x);
        counts[type]++;
      }
      type++;
    }
    return centers.size() == 4 ? counts : null;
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
