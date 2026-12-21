package cn.wuhua.daybook;

import android.accessibilityservice.*;
import android.content.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.util.SparseArray;
import android.view.Display;
import android.view.accessibility.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.json.*;

public final class DailyService extends AccessibilityService {
  static volatile DailyService live;
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  final Handler main = new Handler(Looper.getMainLooper());
  final AtomicLong generation = new AtomicLong();
  volatile boolean active;
  volatile String foreground = "";
  volatile long runId;
  volatile String game;

  final RunOverlay hud = new RunOverlay(this);
  volatile JSONObject runningProfile;
  volatile String heading = "", detail = "";
  volatile boolean confirming, confirmed;
  volatile long finishedUntil, focusEpoch;
  volatile long frameEpoch;
  private volatile long verifiedRun=-1,verifiedEpoch=-1;
  void linkProfile(long token,long epoch)throws Exception{
    check(token);
    if(focusEpoch!=epoch)throw new ScreenChanged();
    verifiedEpoch=epoch;verifiedRun=token;
  }
  void unlinkProfile(long t){if(verifiedRun==t)verifiedRun=-1;}
  void requireProfile(long t)throws TouchCheck.Failure{
    if(t==verifiedRun&&verifiedEpoch!=focusEpoch)
      throw new TouchCheck.Failure("游戏窗口已变化，原账号核对失效，请从当前画面重新启动");
  }
  volatile boolean destroyed;
  int shotDisplay = -1, shotWindowId = -1;
  volatile boolean checkingAccount;
  boolean portraitDialogOnLandscape;
  final Rect shotWindow = new Rect(), shotCrop = new Rect();
  volatile long frameUptime;
  private boolean pairedFrame, pairedUnavailable;
  private long lastWindowRequest, lastDisplayRequest;
  private int lastWindowId = -1, lastDisplayId = -1;
  private final WindowRetry windowRetry = new WindowRetry();
  boolean lookingForCats;

  // A slow cold start must not pin the rest of the queue to display capture.
  // Re-probe the same window with backoff. New windows can be tried immediately.
  static final class WindowRetry {
    int window=-1,display=-1,misses;
    long retryAt, lastMiss;
    void reset(){window=display=-1;misses=0;retryAt=lastMiss=0;}
    // One good callback between two stalls does not make the window reliable.
    // Keep the backoff scoped to this window until it has been stable for 12 s.
    boolean succeeded(int d,int w,long now){
      if(d!=display||w!=window){reset();return false;}
      boolean recovered=retryAt!=0;
      retryAt=0;
      if(now-lastMiss>=12000)reset();
      return recovered;
    }
    boolean available(int d,int w,long now){
      return d!=display||w!=window||now>=retryAt;
    }
    void missed(int d,int w,long now){
      if(d!=display||w!=window)reset();
      if(retryAt==0&&now-lastMiss>=12000)misses=0;
      display=d;window=w;lastMiss=now;
      retryAt=now+Math.min(30000L,1200L<<Math.min(5,misses++));
    }
  }
  private boolean refreshPending;
  private final Runnable periodic =
      new Runnable() {
        public void run() {
          if (destroyed) return;
          refreshHud();
          main.postDelayed(this, 1800);
        }
      };

  @Override
  protected void onServiceConnected() {
    live = this;
    destroyed = false;
    main.removeCallbacks(periodic);
    main.post(periodic);
  }

  // A system overlay need not replace the active, focused game window.
  // Unknown windows and real foreground changes must still invalidate the proof.
  private boolean transientOverlay(int id){
    if(id<0||shotWindowId<0||shotDisplay<0||frameEpoch!=focusEpoch)return false;
    try{
      List<AccessibilityWindowInfo> windows=getWindowsOnAllDisplays().get(shotDisplay);
      if(windows==null)return false;
      boolean overlay=false,gameHere=false;
      for(AccessibilityWindowInfo w:windows){
        int type=w.getType();
        if(w.getId()==id)overlay=type==AccessibilityWindowInfo.TYPE_INPUT_METHOD
            ||type==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY||type==AccessibilityWindowInfo.TYPE_SYSTEM;
        if(w.getId()==shotWindowId&&type==AccessibilityWindowInfo.TYPE_APPLICATION&&w.isActive()&&w.isFocused()){
          AccessibilityNodeInfo root=w.getRoot();
          Rect bounds=new Rect();w.getBoundsInScreen(bounds);
          gameHere=root!=null&&game.equals(String.valueOf(root.getPackageName()))&&bounds.equals(shotWindow);
        }
      }
      return overlay&&gameHere;
    }catch(RuntimeException ignored){return false;}
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent e) {
    if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        && e.getPackageName() != null) {
      String pkg = e.getPackageName().toString();
      if (!pkg.equals(getPackageName())
          || !String.valueOf(e.getClassName()).startsWith("android.widget.")) {
        if (active && foreground.equals(game) && !pkg.equals(game)) {
          if(transientOverlay(e.getWindowId())){scheduleHud();return;}
          focusEpoch++;
          android.util.Log.i("DAYBOOK_TIMING","game lost foreground, window="+e.getWindowId());
        }
        foreground = pkg;
      }
    }
    scheduleHud();
  }

  @Override
  public void onInterrupt() {
    stopWork();
  }

  @Override
  public void onDestroy() {
    destroyed = true;
    stopWork();
    main.removeCallbacks(periodic);
    hud.remove();
    live = null;
    worker.shutdownNow();
    super.onDestroy();
  }

  volatile int batchIndex, batchSize;

  String batchPosition() {
    return batchSize == 0 ? "" : "账号 " + batchIndex + "/" + batchSize + " · ";
  }

  boolean startWork(JSONObject p) {
    return startQueue(java.util.Collections.singletonList(p), false);
  }

  boolean startBatch() {
    return startQueue(new Store(this).batchProfiles(true), true);
  }

  private synchronized boolean startQueue(List<JSONObject> profiles, boolean batch) {
    if (active || profiles.isEmpty()) return false;
    Store snapshot=new Store(this);snapshot.profiles();
    if(snapshot.profilesDb.locked())return false;
    JSONObject p = profiles.get(0);
    batchSize = batch ? profiles.size() : 0;
    batchIndex = 1;
    active = true;
    long token = generation.incrementAndGet();
    runId = token;
    game = p.optString("pkg");
    runningProfile = p;
    windowRetry.reset();
    pairedUnavailable = false;
    finishedUntil = 0;
    confirming = false;
    confirmed = false;
    heading = "准备执行";
    detail = "等待游戏窗口";
    scheduleHud();
    worker.execute(
        () -> {
          String end = "执行完成", message = "";
          int finished=0,review=0;
          boolean entered=false;
          try (Ocr.Batch sessions=new Ocr.Batch()) {
            for (JSONObject profile : profiles) {
              check(token);
              if(batch&&new DailyProgress(snapshot,profile).finished(profile)){
                finished++;
                Store.log(this,"续跑 · "+Phones.mask(profile.optString("phone"))+" 已完成，跳过本账号");
                continue;
              }
              String previousGame = game;
              runningProfile = profile;
              game = profile.optString("pkg");
              batchIndex = finished + 1;
              if (batch) {
                profile=OverlayActions.clean(profile);
                runningProfile=profile;
                Store.put(profile, "batchRun", true);
                String number = Phones.mask(profile.optString("phone"));
                Store.log(this, batchPosition() + number + " · 开始核对");
                status(token, "核对当前账号", "等待游戏窗口");
                if (!previousGame.equals(game) || !entered && !inGame() && profile.optBoolean("launch", true)) {
                  Intent open = getPackageManager().getLaunchIntentForPackage(game);
                  if (open == null) throw new Exception("未安装此账号的游戏");
                  check(token);
                  startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
              }
              entered=true;
              Runner runner = new Runner(this, profile, token);
              runner.run(sessions);
              check(token);
              end = runner.endTitle;
              message = runner.endDetail;
              finished++;
              if (batch) {
                if (!"执行完成".equals(end)) review++;
                Store.log(this, batchPosition() + Phones.mask(profile.optString("phone")) + " · " + message);
              }
            }
            if (batch) {
              if(review==0)DailyProgress.finishBatch(snapshot,profiles);
              end = review == 0 ? "多账号日常完成" : "多账号日常结束 · 有项目待复核";
              message = "已执行 " + finished + " 个账号，" + review + " 个有项目待复核";
              Store.log(this, end + " · " + message);
            }
          } catch (Exception e) {
            boolean cancelled = generation.get() != token;
            end = cancelled ? "已停止" : "执行中止";
            message =
                cancelled
                    ? "可从游戏内重新开始"
                    : (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            if (batch) {
              message = batchPosition() + Phones.mask(runningProfile.optString("phone")) + " · " + message
                  + "（已执行 " + finished + "/" + profiles.size() + " 个账号）";
              Store.log(this, end + " · " + message);
            } else Store.log(this, cancelled ? "队列已停止" : "队列停止 · " + message);
          } finally {
            synchronized (this) {
              batchSize = 0;
              heading = end;
              detail = message;
              confirming = false;
              finishedUntil = SystemClock.elapsedRealtime() + 8500;
              active = false;
            }
            scheduleHud();
          }
        });
    return true;
  }

  void stopWork() {
    generation.incrementAndGet();
  }

  void check(long t) throws Exception {
    if (generation.get() != t || Thread.currentThread().isInterrupted()) throw new Exception("已停止");
    requireProfile(t);
  }

  static final class GameWindow {
    final int display, id, layer;
    final Rect bounds = new Rect();

    GameWindow(int d, AccessibilityWindowInfo w) {
      display = d;
      id = w.getId();
      layer = w.getLayer();
      w.getBoundsInScreen(bounds);
    }
  }

  GameWindow window(String pkg) {
    return window(pkg, false);
  }

  private GameWindow inputWindow() {
    return window(game, checkingAccount);
  }

  private GameWindow window(String pkg, boolean includeGameDialogs) {
    if (pkg == null || pkg.isEmpty()) return null;
    AccessibilityNodeInfo root = getRootInActiveWindow();
    if (root != null && !pkg.contentEquals(String.valueOf(root.getPackageName()))) return null;
    if (root == null && !pkg.equals(foreground)) return null;
    int target = root == null ? -1 : root.getWindowId();
    SparseArray<List<AccessibilityWindowInfo>> all = getWindowsOnAllDisplays();
    for (int i = 0; i < all.size(); i++)
      for (AccessibilityWindowInfo w : all.valueAt(i)) {
        if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
        if (target >= 0) {
          if (w.getId() != target) continue;
        } else {
          if (!w.isActive() && !w.isFocused()) continue;
          AccessibilityNodeInfo n = w.getRoot();
          if (n == null || !pkg.contentEquals(String.valueOf(n.getPackageName()))) continue;
        }
        GameWindow base = new GameWindow(all.keyAt(i), w);
        if (!includeGameDialogs) return base;
        AccessibilityWindowInfo top = w;
        Rect bounds = new Rect();
        for (AccessibilityWindowInfo candidate : all.valueAt(i)) {
          if (candidate.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
              || candidate.getLayer() <= top.getLayer()) continue;
          candidate.getBoundsInScreen(bounds);
          if (!Rect.intersects(base.bounds, bounds)) continue;
          AccessibilityNodeInfo owner = candidate.getRoot();
          if (owner != null && pkg.contentEquals(String.valueOf(owner.getPackageName()))) top = candidate;
        }
        return top == w ? base : new GameWindow(base.display, top);
      }
    return null;
  }

  AccessibilityNodeInfo capturedGameRoot() {
    if (game == null || shotWindowId < 0) return null;
    List<AccessibilityWindowInfo> windows = getWindowsOnAllDisplays().get(shotDisplay);
    if (windows != null) for (AccessibilityWindowInfo w : windows) {
      if (w.getId() != shotWindowId) continue;
      AccessibilityNodeInfo n = w.getRoot();
      if (n != null && game.contentEquals(String.valueOf(n.getPackageName()))) return n;
    }
    return null;
  }

  // A display capture includes SDK child surfaces, but can also contain the assistant's log window.
  private void maskOtherApps(Bitmap frame, GameWindow win, Point size) {
    List<AccessibilityWindowInfo> windows = getWindowsOnAllDisplays().get(win.display);
    if (windows == null) return;
    Canvas canvas = new Canvas(frame);
    canvas.scale((float) frame.getWidth() / size.x, (float) frame.getHeight() / size.y);
    Paint mask = new Paint();
    mask.setColor(Color.BLACK);
    Rect bounds = new Rect();
    for (AccessibilityWindowInfo w : windows) {
      if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || w.getLayer() <= win.layer) continue;
      w.getBoundsInScreen(bounds);
      if (!Rect.intersects(win.bounds, bounds)) continue;
      AccessibilityNodeInfo owner = w.getRoot();
      if (owner == null || !game.contentEquals(String.valueOf(owner.getPackageName())))
        canvas.drawRect(bounds, mask);
    }
  }

  boolean inGame() {
    return window(game) != null;
  }

  void checkedBack(long token)throws Exception{
    guard(token);
    GameWindow source=inputWindow();
    if(source==null||source.display!=shotDisplay||source.id!=shotWindowId||
        !source.bounds.equals(shotWindow)||frameEpoch!=focusEpoch)throw new ScreenChanged();
    check(token);
    if(!performGlobalAction(GLOBAL_ACTION_BACK))throw new Exception("系统返回未就绪，未继续操作");
  }

  void backForAccount(long token) throws Exception {
    guard(token);
    GameWindow source = inputWindow();
    if (source == null || source.display != shotDisplay || source.id != shotWindowId
        || !source.bounds.equals(shotWindow) || frameEpoch != focusEpoch) return;
    // The Back key takes a different input path from a touchscreen gesture.
    if (!performGlobalAction(GLOBAL_ACTION_BACK)) {
      status(token, "核对当前账号", "系统返回未就绪，等待重试");
      return;
    }
    android.content.pm.ResolveInfo launcher = getPackageManager().resolveActivity(
        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
    if (launcher == null || launcher.activityInfo == null) return;
    for (int i = 0; i < 8; i++) {
      pause(token, 150);
      GameWindow desktop = window(launcher.activityInfo.packageName);
      if (desktop == null || desktop.display != source.display) continue;
      Intent open = getPackageManager().getLaunchIntentForPackage(game);
      if (open != null) {
        android.app.ActivityOptions options = android.app.ActivityOptions.makeBasic();
        options.setLaunchDisplayId(source.display);
        check(token);
        startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle());
      }
      break;
    }
  }

  synchronized void scheduleHud() {
    if (destroyed || refreshPending) return;
    refreshPending = true;
    main.postDelayed(
        () -> {
          synchronized (this) {
            refreshPending = false;
          }
          if (!destroyed) refreshHud();
        },
        100);
  }

  void refreshHud() {
    if (destroyed) return;
    boolean showResult = finishedUntil > SystemClock.elapsedRealtime();
    JSONObject p = active || showResult ? runningProfile : null;
    if (p == null) {
      Store s = new Store(this);
      JSONArray profiles = s.profiles();
      p = s.profilesDb.locked()?null:profiles.optJSONObject(s.selected(profiles));
    }
    GameWindow target = p == null ? null : window(p.optString("pkg"));
    if (target == null) {
      hud.remove();
      return;
    }
    String identity = OverlayActions.currentGame(p) ? "当前游戏" : batchPosition() + Phones.mask(p.optString("phone"));
    String subtitle = active || showResult ? identity + "   " + detail : "";
    hud.show(target.display, p, active, active || showResult ? heading : "", subtitle, confirming);
  }

  void status(long token, String title, String line) {
    if (generation.get() != token) return;
    heading = title;
    detail = line;
    scheduleHud();
  }

  void confirmCurrent() {
    if (confirming && active) {
      confirmed = true;
      confirming = false;
      scheduleHud();
    }
  }

  void requestConfirmation(long t) throws Exception {
    check(t);
    confirmed = false;
    confirming = true;
    status(t, "确认当前账号", "请核对左侧手机号");
    while (!confirmed) {
      check(t);
      pause(t, 150);
    }
    guard(t);
  }

  static void windowBudget(long waited)throws TouchCheck.Failure{
    if(waited>=35000)throw new TouchCheck.Failure("35 秒内未找回游戏窗口，已停止操作");
  }
  void guard(long t) throws Exception {
    check(t);
    if (inGame()) return;
    String oldHeading = heading, oldDetail = detail;
    status(t, "已暂停", "等待返回游戏");
    long start=SystemClock.elapsedRealtime();
    try {
      while (!inGame()) {
        check(t);
        windowBudget(SystemClock.elapsedRealtime()-start);
        pause(t, 160);
      }
      focusEpoch++;check(t);
    } finally {
      status(t, oldHeading, oldDetail);
    }
  }

  void pause(long t, long ms) throws Exception {
    long end = SystemClock.elapsedRealtime() + ms;
    while (SystemClock.elapsedRealtime() < end) {
      check(t);
      Thread.sleep(Math.min(100, Math.max(1, end - SystemClock.elapsedRealtime())));
    }
  }

  // Window and display requests have separate cooldowns. While tracking a moving
  // cat, fill the gap between two window frames only on a verified full-screen game.
  static final int FRAME_INTERVAL = 340;

  static boolean useExtraFrame(long now, long windowAt, long displayAt) {
    return windowAt > displayAt && now < windowAt + FRAME_INTERVAL - 65
        && displayAt + 65 < windowAt;
  }

  Bitmap screenshot(long t, boolean trackingCat) throws Exception {
    guard(t);
    long started=SystemClock.elapsedRealtime();
    while (true) {
      guard(t);
      if(hud.reviewing())started=SystemClock.elapsedRealtime();
      if(SystemClock.elapsedRealtime()-started>=35000)
        throw new TouchCheck.Failure("35 秒内未取得可用游戏画面，已停止点击");
      if(hud.reviewing()){pause(t,95);continue;}
      GameWindow win = inputWindow();
      if (win == null) { sleepForCapture(t); continue; }
      Display d = getSystemService(DisplayManager.class).getDisplay(win.display);
      if (d == null) { sleepForCapture(t); continue; }
      Point size = new Point();
      d.getRealSize(size);
      boolean direct =
          !checkingAccount && windowRetry.available(win.display,win.id,SystemClock.uptimeMillis())
              && Build.VERSION.SDK_INT >= 34
              && win.bounds.left == 0
              && win.bounds.top == 0
              && Math.abs(win.bounds.width() - size.x) < 3
              && Math.abs(win.bounds.height() - size.y) < 3;
      long epoch = focusEpoch;
      boolean extra = trackingCat && direct && !pairedUnavailable && lastWindowId == win.id
          && useExtraFrame(SystemClock.uptimeMillis(), lastWindowRequest,
              lastDisplayId == win.display ? lastDisplayRequest : 0);
      Bitmap b = null;
      if (direct && !extra) {
        try {
          if (lastWindowId == win.id)
            pause(t, lastWindowRequest + FRAME_INTERVAL - SystemClock.uptimeMillis());
          lastWindowId = win.id;
          lastWindowRequest = SystemClock.uptimeMillis();
          b = capture(t, win, true, false);
        } catch (TimeoutException e) {
          check(t);
          windowRetry.missed(win.display,win.id,SystemClock.uptimeMillis());
          if(windowRetry.misses==1)Store.log(this, "读取游戏窗口超时，暂用整屏，稍后重试窗口取图");
          if (!inGame()) continue;
        } catch (ExecutionException e) {
          if (!inGame()) continue;
          if (!(e.getCause() instanceof CaptureFailure)
              || ((CaptureFailure) e.getCause()).code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW)
            throw e;
          sleepForCapture(t);
        }
        if (b != null && (b.getWidth() != size.x || b.getHeight() != size.y)) {
          b.recycle();
          b = null;
          windowRetry.missed(win.display,win.id,SystemClock.uptimeMillis());
          sleepForCapture(t);
        }
        if(b!=null){
          if(windowRetry.succeeded(win.display,win.id,SystemClock.uptimeMillis())&&windowRetry.misses<=1)
            Store.log(this,"已恢复游戏窗口取图");
          if(!lookingForCats)main.post(hud::windowFrame);
        }
      }
      if (b == null) {
        try {
          if (extra) {
            long due = lastWindowRequest + FRAME_INTERVAL / 2;
            if (lastDisplayId == win.display) due = Math.max(due, lastDisplayRequest + FRAME_INTERVAL);
            pause(t, due - SystemClock.uptimeMillis());
            if (epoch != focusEpoch || !inGame()) continue;
          } else if (lastDisplayId == win.display) {
            pause(t, lastDisplayRequest + FRAME_INTERVAL - SystemClock.uptimeMillis());
          }
          lastDisplayId = win.display;
          lastDisplayRequest = SystemClock.uptimeMillis();
          b = capture(t, win, false, extra);
        } catch (TimeoutException e) {
          check(t);
          if (extra) pairedUnavailable = true;
          else sleepForCapture(t);
          continue;
        } catch (ExecutionException e) {
          if (extra) {
            pairedUnavailable = true;
            continue;
          }
          if (!inGame()) continue;
          if (e.getCause() instanceof CaptureFailure
              && (((CaptureFailure) e.getCause()).code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT
                  || ((CaptureFailure) e.getCause()).code == ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY)) {
            sleepForCapture(t);
            continue;
          }
          throw e;
        }
      }
      GameWindow current = inputWindow();
      if (current == null || current.display != win.display || current.id != win.id
          || !current.bounds.equals(win.bounds) || epoch != focusEpoch) {
        b.recycle();
        continue;
      }
      try {
        check(t);
      } catch (Exception e) {
        b.recycle();
        throw e;
      }
      frameEpoch = epoch;
      pairedFrame = extra;
      Rect crop = new Rect(win.bounds);
      if (checkingAccount || extra) maskOtherApps(b, win, size);
      Bitmap gameFrame = crop.intersect(0, 0, size.x, size.y) ? gameFrame(b, crop, size) : null;
      if (gameFrame != b) b.recycle();
      if (gameFrame == null) {
        sleepForCapture(t);
        continue;
      }
      if(checkingAccount){
        Bitmap aligned=alignLoginWindow(gameFrame,crop,size);
        if(aligned!=gameFrame){gameFrame.recycle();gameFrame=aligned;}
      }
      shotWindow.set(win.bounds);
      shotCrop.set(crop);
      shotDisplay = win.display;
      shotWindowId = win.id;
      portraitDialogOnLandscape = checkingAccount && size.x >= size.y && crop.width() < crop.height();
      return gameFrame;
    }
  }

  // Display captures may be lower resolution than the coordinates Android uses for input.
  // A modal SDK activity can be returned as a separate wrap-content window.
  // Preserve its actual display position without reading the underlying game
  // or other windows. shotWindow still restricts gestures to the original bounds.
  static Bitmap alignLoginWindow(Bitmap frame,Rect crop,Point display){
    if(display.x<=display.y||crop.width()!=frame.getWidth()||crop.height()!=frame.getHeight()
        ||crop.left<0||crop.top<0||crop.right>display.x||crop.bottom>display.y)return frame;
    float unit=Math.min(display.x/1280f,display.y/720f);
    if(Math.abs(crop.centerX()-display.x/2)>9*unit||Math.abs(crop.centerY()-display.y/2)>12*unit
        ||Math.abs(crop.width()-635*unit)>24*unit||Math.abs(crop.height()-411*unit)>24*unit)return frame;
    int white=0;
    for(int x:new int[]{4,96})for(int y=15;y<=85;y+=10){
      int c=frame.getPixel(frame.getWidth()*x/100,frame.getHeight()*y/100);
      if((c>>16&255)>235&&(c>>8&255)>235&&(c&255)>235)white++;
    }
    if(white<13)return frame;
    Bitmap surface=Bitmap.createBitmap(display.x,display.y,Bitmap.Config.ARGB_8888);
    Canvas canvas=new Canvas(surface);
    canvas.drawColor(0xff505050);
    canvas.drawBitmap(frame,null,crop,null);
    crop.set(0,0,display.x,display.y);
    return surface;
  }

  static Bitmap gameFrame(Bitmap frame, Rect crop, Point display) {
    if (display.x <= 0 || display.y <= 0) return null;
    float sx = (float) frame.getWidth() / display.x, sy = (float) frame.getHeight() / display.y;
    if (Math.abs(sx / sy - 1) > .02) return null;
    Rect source = new Rect(Math.round(crop.left * sx), Math.round(crop.top * sy),
        Math.round(crop.right * sx), Math.round(crop.bottom * sy));
    if (source.isEmpty()) return null;
    Bitmap game = Bitmap.createBitmap(frame, source.left, source.top, source.width(), source.height());
    if (game.getWidth() == crop.width() && game.getHeight() == crop.height()) return game;
    Bitmap logical = Bitmap.createScaledBitmap(game, crop.width(), crop.height(), true);
    if (game != frame) game.recycle();
    return logical;
  }

  void sleepForCapture(long t) throws Exception {
    pause(t, 170);
  }

  static final class CaptureFailure extends Exception {
    final int code;

    CaptureFailure(int n) {
      super("无法读取游戏画面（系统代码 " + n + "）");
      code = n;
    }
  }

  // Check Stop during system callbacks, not just when their full timeout expires.
  <T> T awaitCallback(long token,CompletableFuture<T> future,long budget)throws Exception{
    long start=SystemClock.elapsedRealtime();
    while(true){
      check(token);
      long left=budget-(SystemClock.elapsedRealtime()-start);
      if(left<=0)throw new TimeoutException("系统回执等待超时");
      try{return future.get(Math.min(80,left),TimeUnit.MILLISECONDS);}
      catch(TimeoutException pending){check(token);}
    }
  }

  Bitmap capture(long t, GameWindow win, boolean direct, boolean extra) throws Exception {
    CompletableFuture<Bitmap> result = new CompletableFuture<>();
    AtomicLong captured = new AtomicLong();
    TakeScreenshotCallback cb =
        new TakeScreenshotCallback() {
          public void onSuccess(ScreenshotResult frame) {
            try (HardwareBuffer buffer = frame.getHardwareBuffer()) {
              Bitmap hw = Bitmap.wrapHardwareBuffer(buffer, frame.getColorSpace());
              if (hw == null) throw new IllegalStateException("游戏画面为空");
              try {
                Bitmap b = hw.copy(Bitmap.Config.ARGB_8888, !direct);
                captured.set(frame.getTimestamp());
                if (!result.complete(b)) b.recycle();
              } finally {
                hw.recycle();
              }
            } catch (Throwable e) {
              result.completeExceptionally(e);
            }
          }

          public void onFailure(int code) {
            result.completeExceptionally(new CaptureFailure(code));
          }
        };
    Runnable capture =
        () -> {
          try {
            check(t);
            if (result.isDone()) return;
            if (direct && Build.VERSION.SDK_INT >= 34)
              takeScreenshotOfWindow(win.id, getMainExecutor(), cb);
            else takeScreenshot(win.display, getMainExecutor(), cb);
          } catch (Exception e) {
            result.completeExceptionally(e);
          }
        };
    // Display frames, including extra cat frames, share one stable edge dock.
    // Never blink the controls off and on between individual captures.
    main.post(() -> {
      if(result.isDone())return;
      if(direct)capture.run();
      else hud.prepareDisplay(capture);
    });
    try {
      Bitmap b = awaitCallback(t,result,extra?190:direct?1250:5200);
      frameUptime = captured.get();
      return b;
    } finally {
      result.cancel(false);
    }
  }

  static class ScreenChanged extends Exception {
    ScreenChanged(){this("游戏窗口已切换，原点击已取消");}
    ScreenChanged(String reason){super(reason);}
  }

  // Cover the complete line segment, including a narrow overlay between
  // the old endpoint/midpoint probes. Clip X and Y over the same parameter.
  static boolean intersectsPath(Rect box,int x,int y,int endX,int endY){
    if(box.isEmpty())return false;
    double lo=0,hi=1;
    for(int axis=0;axis<2;axis++){
      int p=axis==0?x:y,delta=(axis==0?endX:endY)-p;
      int left=axis==0?box.left:box.top,right=axis==0?box.right:box.bottom;
      if(delta==0){if(p<left||p>=right)return false;continue;}
      double a=(left-p)/(double)delta,b=(right-p)/(double)delta;
      lo=Math.max(lo,Math.min(a,b));hi=Math.min(hi,Math.max(a,b));
      if(hi<lo)return false;
    }
    return true;
  }
  private boolean obscured(GameWindow source,int x,int y,int endX,int endY){
    List<AccessibilityWindowInfo> windows=getWindowsOnAllDisplays().get(source.display);
    if(windows==null)return true;
    Rect area=new Rect();
    for(AccessibilityWindowInfo item:windows){
      if(item.getId()==source.id||item.getLayer()<=source.layer)continue;
      int type=item.getType();
      if(type!=AccessibilityWindowInfo.TYPE_APPLICATION&&type!=AccessibilityWindowInfo.TYPE_INPUT_METHOD
          &&type!=AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
          &&type!=AccessibilityWindowInfo.TYPE_SYSTEM&&type!=AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER)continue;
      if(type==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY){
        if(hud.ownWindow(item.getId()))continue;
        AccessibilityNodeInfo n=item.getRoot();
        if(n!=null&&getPackageName().contentEquals(String.valueOf(n.getPackageName())))continue;
      }
      item.getBoundsInScreen(area);
      if(intersectsPath(area,x,y,endX,endY))return true;
    }
    return false;
  }

  boolean gesture(
      long t,
      float x,
      float y,
      float endX,
      float endY,
      int duration,
      boolean moving,
      long recognized)
      throws Exception {
    return gesture(t,x,y,endX,endY,duration,moving,recognized,CatTrack.MOVING);
  }

  static final class Delivery {
    boolean issued,closed;
    synchronized void close(){closed=true;}
    synchronized boolean unsent(){return !issued;}
  }
  boolean gesture(long t,float x,float y,float endX,float endY,int duration,
      boolean moving,long recognized,int trackingBudget)throws Exception{
    return gesture(t,x,y,endX,endY,duration,moving,recognized,trackingBudget,new Delivery());
  }
  boolean gesture(long t,float x,float y,float endX,float endY,int duration,
      boolean moving,long recognized,int trackingBudget,Delivery delivery)throws Exception{
    long decision = SystemClock.uptimeMillis(),observed=frameUptime,verified=frameEpoch;
    guard(t);
    CompletableFuture<Boolean> f = new CompletableFuture<>();
    boolean[] expired = {false};
    Runnable dispatch =
        () -> {
          if (f.isDone()) return;
          GameWindow current = inputWindow();
          if (t != generation.get() || observed!=frameUptime || verified!=focusEpoch
              || t==verifiedRun&&verifiedEpoch!=focusEpoch
              || current == null
              || current.display != shotDisplay
              || current.id != shotWindowId
              || !current.bounds.equals(shotWindow)
              || !current.bounds.contains((int)x,(int)y)
              || !current.bounds.contains((int)endX,(int)endY)
              || frameEpoch != focusEpoch || obscured(current,(int)x,(int)y,(int)endX,(int)endY)) {
            f.complete(false);
            return;
          }
          Path path = new Path();
          path.moveTo(x, y);
          if (x != endX || y != endY) path.lineTo(endX, endY);
          GestureDescription.StrokeDescription stroke =
              new GestureDescription.StrokeDescription(path, 0, duration);
          GestureDescription g =
              new GestureDescription.Builder()
                  .setDisplayId(current.display)
                  .addStroke(stroke)
                  .build();
          long sent = SystemClock.uptimeMillis();
          if (moving && !CatTrack.current(sent-observed,trackingBudget)) {
            expired[0] = true;
            f.complete(false);
            return;
          }
          android.util.Log.d(
              "DAYBOOK_TIMING",
              "frame="
                  + frameUptime
                  + " decision="
                  + decision
                  + " send="
                  + sent
                  + " recognized="
                  + recognized
                  + " recognizeToDecision="
                  + (recognized > 0 ? decision - recognized : -1)
                  + " decisionToSend="
                  + (sent - decision)
                  + " moving="
                  + moving
                  + " extraFrame="
                  + pairedFrame);
          if(sent<observed||!moving&&sent-observed>650){f.complete(false);return;}
          synchronized(delivery){
            if(delivery.closed||f.isDone()||t!=generation.get())return;
            delivery.issued=true;
            if (!dispatchGesture(
              g,
              new GestureResultCallback() {
                public void onCompleted(GestureDescription d) {
                  f.complete(true);
                }

                public void onCancelled(GestureDescription d) {
                  f.complete(false);
                }
              },
              main)){
              delivery.issued=false;
              f.complete(false);
            }
          }
        };
    main.post(
        () -> {
          if(f.isDone()||t!=generation.get())return;
          if (hud.overlaps(x, y, endX, endY)) {
            hud.cover(true);
            RunOverlay.afterLayout(dispatch);
          } else dispatch.run();
        });
    try {
      if (!awaitCallback(t,f,4000)) {
        if (expired[0]) return false;
        check(t);
        if(verified!=focusEpoch||!inGame())throw new TouchCheck.Failure("提交时游戏窗口已切换，请重新核对");
        if(delivery.unsent())throw new FrameGuard.NotSent();
        throw new ScreenChanged("手势已发出但回执中断，未重复操作");
      }
      return true;
    } catch (TimeoutException e) {
      throw new TimeoutException("游戏操作响应超时，请查看当前画面和执行记录");
    } finally {
      delivery.close();
      f.cancel(false);
      main.post(() -> hud.cover(false));
    }
  }
}
