package cn.wuhua.daybook;

import android.graphics.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import org.json.*;

final class PhoneGate {
  static final Rect FIELD = new Rect(441, 300, 849, 373), LIST = new Rect(431, 323, 837, 556);
  private final Runner r;
  private final String target;
  private final JSONArray profiles;
  private final StartNavigation navigation = new StartNavigation();

  PhoneGate(Runner runner) throws Exception {
    r = runner;
    target = Phones.full(r.p.optString("phone"));
    profiles = r.store.profiles();
    if (target.isEmpty()) throw new Exception("请在账号管理中填写完整手机号");
  }

  static class Cell {
    final String value;
    final Point center;

    Cell(String raw, Point point) {
      value = raw;
      center = point;
    }
  }

  static Cell resolve(List<Cell> rows, String phone, JSONArray profiles) throws Exception {
    List<Cell> matches = new ArrayList<>();
    for (Cell row : rows) if (Phones.matches(phone, row.value)) matches.add(row);
    for (int i = matches.size() - 1; i >= 0; i--)
      if (matches.get(i).value.equals(phone)) return matches.get(i);
    if (matches.size() > 1) throw new Exception("登录页有多行匹配这个手机号，请在游戏中显示完整号码");
    if (matches.isEmpty()) return null;
    Cell hit = matches.get(0);
    if (hit.value.contains("*")) {
      for (int i = 0; i < profiles.length(); i++) {
        String other = Phones.full(profiles.optJSONObject(i).optString("phone"));
        if (!other.equals(phone) && Phones.matches(other, hit.value))
          throw new Exception("两个手机号的可见数字相同，无法区分账号");
      }
    }
    return hit;
  }

  void add(List<Cell> rows, Rect area, String raw, Point center) throws Exception {
    if (!area.contains(center.x, center.y)) return;
    String number = Phones.labelToken(raw);
    if (number.isEmpty()) return;
    for (Cell old : rows)
      if (Math.abs(old.center.y - center.y) < 14 && Math.abs(old.center.x - center.x) < 110) {
        if (old.value.equals(number)) return;
        if (Phones.matches(Phones.full(number), old.value)) {
          rows.remove(old);
          break;
        }
        if (Phones.matches(Phones.full(old.value), number)) return;
        throw new Exception("屏幕文字与账号控件中的号码不一致");
      }
    rows.add(new Cell(number, center));
  }

  void nativeRows(AccessibilityNodeInfo node, Rect roi, List<Cell> rows, int depth)
      throws Exception {
    if (node == null || depth > 20 || !node.isVisibleToUser()) return;
    Rect bounds = new Rect();
    node.getBoundsInScreen(bounds);
    Point center =
        new Point(
            (bounds.centerX() - r.v.left) * 1280 / r.v.viewW,
            (bounds.centerY() - r.v.top) * 720 / r.v.viewH);
    if (node.getText() != null) add(rows, roi, node.getText().toString(), center);
    if (node.getContentDescription() != null)
      add(rows, roi, node.getContentDescription().toString(), center);
    for (int i = 0; i < node.getChildCount(); i++)
      nativeRows(node.getChild(i), roi, rows, depth + 1);
  }

  List<Cell> read(Rect area) throws Exception {
    List<Cell> rows = new ArrayList<>();
    for (Ocr.Word word : r.v.words(area))
      add(rows, area, word.text, new Point(word.box.centerX(), word.box.centerY()));
    nativeRows(r.svc.capturedGameRoot(), area, rows, 0);
    return rows;
  }

  Cell find(Rect area) throws Exception {
    return resolve(read(area), target, profiles);
  }

  // The title and player level sit above the nickname. Keep them outside this strip.
  static final Rect NAMEPLATE = new Rect(89, 50, 327, 85);

  static String nickname(Vision v) throws Exception {
    List<Ocr.Word> words = v.words(NAMEPLATE);
    if (words.size() != 1) return "";
    Ocr.Word word = words.get(0);
    Rect b = word.box;
    if (b.left > 104 || b.right >= NAMEPLATE.right - 1 || b.width() < 5) return "";
    Bitmap label = Bitmap.createBitmap(v.image, b.left, b.top, b.width(), b.height());
    try {
      String text = v.ocr.line(label, .78f).trim();
      return text.equals(word.text.trim()) ? text : "";
    } finally {
      label.recycle();
    }
  }

  String stableNickname() throws Exception {
    String first = nickname(r.v);
    if (first.isEmpty()) return "";
    r.shot();
    if (!r.homeScreen()) throw new DailyService.ScreenChanged();
    return first.equals(nickname(r.v)) ? first : "";
  }

  void learnAtHome() throws Exception {
    if (!r.store.homeNickname(r.p).isEmpty()) return;
    String seen = stableNickname();
    if (!seen.isEmpty()) {
      r.store.setHomeNickname(r.p, seen);
      r.log("已绑定主界面昵称 · " + seen + " · " + Phones.mask(target));
    }
  }

  boolean boundPhone() throws Exception {
    for (Ocr.Word word : r.v.words(Runner.ALL)) {
      String line = word.text.replaceAll("\\s+", "");
      if (!line.matches(".*(?:绑定手机|手机号|通行证账号|登录账号).*")) continue;
      Rect row =
          new Rect(
              Math.max(0, word.box.left - 10),
              Math.max(0, word.box.top - 8),
              1260,
              Math.min(720, word.box.bottom + 10));
      List<Cell> numbers = read(row);
      if (resolve(numbers, target, profiles) != null) return true;
      if (!numbers.isEmpty()) throw new Exception("游戏绑定手机号与所选账号不同");
    }
    return false;
  }

  void verify() throws Exception {
    r.svc.checkingAccount = true;
    try {
      verifyCurrentWindow();
    } finally {
      r.svc.checkingAccount = false;
    }
  }

  private void verifyCurrentWindow() throws Exception {
    for (; ; ) {
      long epoch = r.svc.focusEpoch;
      try {
        verifyScreen();
        return;
      } catch (DailyService.ScreenChanged e) {
        if (epoch != r.svc.focusEpoch) {
          navigation.reset();
          loginPhoneSubmitted = switched = false;
          switchEpoch = -1;
        }
        r.progress(epoch != r.svc.focusEpoch ? "游戏窗口已切换，重新读取"
            : "操作未收到回执，重新检查当前画面");
      }
    }
  }

  void confirmAtHome() throws Exception {
    if (r.p.optBoolean("accountOnly") || r.p.optBoolean("batchRun")) throw new Exception("未读到当前游戏绑定手机号，切号尚未确认");
    r.home();
    r.svc.requestConfirmation(r.token);
    r.shot();
    if (!r.homeScreen()) throw new Exception("确认时游戏主界面已变化，请从当前游戏重新开始");
    manual = true;
  }

  // Confirmation is authorized only by a mismatched number read during this foreground session.
  private long switchEpoch = -1;

  private void dismissSwitchPrompt(UserCenter.SwitchPrompt prompt, boolean confirm) throws Exception {
    String action = confirm ? "确认切换账号" : "取消已有切号弹窗，重新核对手机号";
    r.progress(action);
    r.log("账号核对 · " + action);
    int taps = 0, lastTap = -4, absent = 0;
    for (int frame=0; frame<14; frame++) {
      if (prompt == null) {
        if (++absent == 2) return;
      } else {
        absent = 0;
        Point button = confirm ? prompt.confirm : prompt.cancel;
        if (confirm && switchEpoch != r.svc.focusEpoch) throw new DailyService.ScreenChanged();
        if (button != null && taps < 3 && frame-lastTap >= 4) {
          r.touch(button);
          taps++;
          lastTap = frame;
        }
      }
      r.sleep(300);
      r.watch();
      prompt = UserCenter.switchPrompt(r,UserCenter.panel(r.v));
    }
    throw new Exception(taps == 0 ? "已识别切号弹窗，未能定位「" + (confirm?"确定":"取消") + "」"
        : "切号弹窗仍在，未收到「" + (confirm?"确定":"取消") + "」的回执");
  }

  // Wait for the SDK to leave before allowing the settings page behind it to receive taps.
  private boolean leaveCenter(UserCenter center, boolean switchAccount, String observed) throws Exception {
    int taps = 0, absent = 0, lastTap = -2;
    for (int frame = 0; frame < 10; frame++) {
      if (center == null) {
        if (++absent == 2) return true;
      } else {
        absent = 0;
        if (taps < 3 && frame - lastTap >= 2) {
          Point button = switchAccount ? center.switchAccount(r) : center.close;
          if (button != null) {
            boolean sameAccount = true;
            if (frame > 0 && !observed.isEmpty()) {
              List<Cell> numbers = read(center.phone);
              if (numbers.size() > 1 || (numbers.size() == 1 && !sameNumber(observed, numbers.get(0).value)))
                throw new Exception("用户中心的账号已变化，请重新核对后开始");
              sameAccount = !numbers.isEmpty();
            }
            if (sameAccount) {
              if (switchAccount) switchEpoch = r.svc.focusEpoch;
              r.touch(button);
              taps++;
              lastTap = frame;
            }
          }
        }
      }
      r.sleep(350);
      r.watch();
      Rect front = UserCenter.panel(r.v);
      if (UserCenter.switchPrompt(r, front) != null) return false;
      center = UserCenter.find(r, front);
    }
    throw new Exception(switchAccount ? "用户中心未切换，请检查游戏里的切换账号按钮"
        : "用户中心未关闭，请检查右上角的叉号是否被遮挡");
  }

  private static boolean sameNumber(String a, String b) {
    return a.equals(b) || Phones.matches(Phones.full(a), b) || Phones.matches(Phones.full(b), a);
  }

  Cell chooseSaved() throws Exception {
    String last = null;
    for (int page = 0; page < 10; page++) {
      r.shot();
      Rect rows = new Rect(424, 305, 820, 540);
      List<Cell> list = read(rows);
      // The selected-account header repeats the first saved entry in the official SDK.
      if (r.txt("最近", new Rect(635, 311, 756, 365)) != null) list.removeIf(c -> c.center.y < 389);
      Cell choice = resolve(list, target, profiles);
      if (choice != null) return choice;
      StringBuilder signature = new StringBuilder();
      for (Cell c : list) signature.append(c.value).append('/').append(c.center.y / 8).append('|');
      if (page > 0 && signature.toString().equals(last)) break;
      last = signature.toString();
      r.swipe(666, 502, 666, 408);
    }
    throw new Exception("已保存账号列表没有匹配的手机号");
  }

  boolean switched, manual;
  boolean loginPhoneSubmitted, reopenCalendar, checkedCalendar;
  boolean otherNickname(String observed) {
    if (observed.isEmpty()) return false;
    for (int i = 0; i < profiles.length(); i++) {
      JSONObject other = profiles.optJSONObject(i);
      if (other != null && r.p.optString("pkg").equals(other.optString("pkg"))
          && !target.equals(other.optString("phone"))
          && r.store.uniqueNickname(other, profiles, observed)) return true;
    }
    return false;
  }
  String matchedNickname = "";

  void verifyScreen() throws Exception {
    boolean login = r.p.optBoolean("login", true),
        picked = false,
        listOpen = false,
        accountPage = false;
    int homeVisits = 0, centerMiss = 0, openAttempts = 0;
    long accountUntil = 0, nextTitleTap = 0, nextCenterTap = 0;
    int switchSettle = 0;
    while (true) {
      r.watch();
      Rect front = UserCenter.panel(r.v);
      UserCenter.SwitchPrompt prompt = UserCenter.switchPrompt(r, front);
      if (prompt != null) {
        boolean confirm = login && switchEpoch == r.svc.focusEpoch;
        dismissSwitchPrompt(prompt, confirm);
        switched = confirm;
        switchEpoch = -1;
        switchSettle = confirm ? 6 : 0;
        picked = listOpen = accountPage = loginPhoneSubmitted = reopenCalendar = checkedCalendar = false;
        openAttempts = homeVisits = centerMiss = 0;
        navigation.reset();
        continue;
      }
      UserCenter center = UserCenter.find(r, front);
      if (center != null) {
        openAttempts = 0;
        List<Cell> numbers = read(center.phone);
        if (numbers.size() > 1) throw new Exception("用户中心显示了多个号码，无法核对当前账号");
        if (numbers.isEmpty() && centerMiss++ < 5) {
          r.sleep(260);
          continue;
        }
        if (resolve(numbers, target, profiles) != null) {
          r.progress("已核对当前登录手机号");
          r.log("账号核对 · 用户中心号码匹配，正在关闭弹窗");
          if (!leaveCenter(center, false, numbers.get(0).value)) continue;
          r.home(!r.p.optBoolean("accountOnly") && !r.p.optBoolean("inventoryOnly"));
          if (!r.signPanel()) learnAtHome();
          return;
        }
        if (!numbers.isEmpty()) {
          if (!login) throw new Exception("游戏当前手机号不同，请开启自动登录以切换账号");
          if (switched && switchSettle > 0) { switchSettle--; r.sleep(350); continue; }
          if (switched) throw new Exception("切换后绑定手机号仍与目标不同");
          r.progress("切换到所选手机号");
          leaveCenter(center, true, numbers.get(0).value);
          switched = true;
          loginPhoneSubmitted = reopenCalendar = checkedCalendar = false;
          r.log("账号切换 · 已确认当前号码不同");
          accountPage = false;
          homeVisits = 0;
          centerMiss = 0;
          continue;
        }
        if (switched) throw new Exception("切换后未能读到绑定手机号");
        if (!leaveCenter(center, false, "")) continue;
        confirmAtHome();
        return;
      }
      centerMiss = 0;
      if (r.successReward()) {
        r.progress("收起奖励，继续核对当前账号");
        r.dismissReward();
        navigation.reset();
        continue;
      }
      if (r.loginNotice.handle(r)) {
        if (r.loginNotice.atExitPrompt()) navigation.atGameRoot();
        else navigation.reset();
        continue;
      }
      if (HomeMenu.preview(r.v)) {
        r.progress("离开同僚预览，返回后核对账号");
        r.navigate(new Point(55, 32));
        r.sleep(550);
        navigation.reset();
        continue;
      }
        if (r.senseResult()) {
          r.leaveSenseResult();
          navigation.reset();
          continue;
        }
      if (SweepResult.visible(r)) {
        SweepResult.leave(r);
        navigation.reset();
        continue;
      }
      Point cancelSweep = SweepNotice.cancelForHome(r);
      if (cancelSweep != null) {
        r.progress("关闭速通确认，返回后核对账号");
        r.navigate(cancelSweep);
        r.sleep(600);
        continue;
      }
      if (r.has("eventPage") || r.exact("运营活动", new Rect(65, 5, 217, 58)) != null) {
        navigation.leave(r);
        continue;
      }
      if (r.has("profileUserCenter") && r.has("profileHome")) {
        long now = r.elapsed();
        if (now < nextCenterTap) { r.sleep(300); continue; }
        if (openAttempts++ >= 3) throw new Exception("点击用户中心后未识别到账号弹窗，请检查游戏画面");
        nextCenterTap = now + 1400;
        accountPage = true;
        accountUntil = now + 8500;
        r.progress("打开游戏用户中心");
        r.touch(r.tpl("profileUserCenter"));
        r.sleep(520);
        continue;
      }
      if (r.signPanel()) {
        boolean daily = !r.p.optBoolean("accountOnly") && !r.p.optBoolean("inventoryOnly");
        String name = nickname(r.v);
        if (otherNickname(name)) loginPhoneSubmitted = false;
        if (daily && loginPhoneSubmitted && !switched) return;
        if (daily && r.store.uniqueNickname(r.p, profiles, name)) {
          r.shot();
          if (!r.successReward() && r.signPanel() && name.equals(nickname(r.v))) {
            matchedNickname = name;
            return;
          }
          continue;
        }
        boolean checked = SignCalendar.alreadyClaimed(r);
        if (r.successReward() || !r.signPanel()) continue;
        // No identity is visible on this calendar. Close it without claiming and
        // verify the game account first. Reopen a pending calendar after verification.
        if (daily) {
          checkedCalendar = checked;
          reopenCalendar = !checked;
        }
        r.log("启动导航 · 关闭" + (checked ? "已勾选" : "待核对") + "的签到日历，继续核对账号");
        r.navigate(r.tpl("signX"));
        r.sleep(450);
        continue;
      }
      if (listOpen || (r.has("loginSdkHeader") && r.has("loginSavedRows"))) {
        if (!login) throw new Exception("当前在账号列表，请手动登录或开启自动登录");
        switchEpoch = -1;
        r.progress("查找已保存的目标手机号");
        Cell choice = chooseSaved();
        r.touch(choice.center);
        listOpen = false;
        picked = true;
        continue;
      }
      if (r.loginBox()) {
        switchEpoch = -1;
        switchSettle = 0;
        // Seeing the login screen again supersedes any earlier login or calendar.
        loginPhoneSubmitted = reopenCalendar = checkedCalendar = false;
        if (!login) throw new Exception("当前在游戏登录页，请手动登录或开启自动登录");
        Cell current = find(FIELD);
        if (current != null && (!current.value.contains("*") || picked)) {
          r.touch(r.first(Runner.MODAL, "@loginEnter", "=进入游戏"));
          loginPhoneSubmitted = true;
          r.log("登录页已核对目标手机号 · " + Phones.mask(target));
          picked = false;
          accountPage = false;
          homeVisits = 0;
          r.progress("等待游戏加载");
          r.sleep(1100);
          continue;
        }
        if (picked) throw new Exception("选中账号后的手机号与目标不一致");
        r.touch(r.v.anchored(870,333,640,360));
        listOpen = true;
        continue;
      }
      if (r.loginTitle()) {
        if (!login) throw new Exception("当前在游戏登录页，请手动登录或开启自动登录");
        r.progress("进入游戏，等待登录窗口或主页");
        long now = r.elapsed();
        if (now >= nextTitleTap) {
          // The title accepts a tap anywhere. Keep clear of the agreement links
          // just beneath the prompt even when the device changes its viewport.
          r.touch(r.v.anchored(640,405,640,360));
          nextTitleTap = now + 2200;
        }
        r.sleep(500);
        continue;
      }
      if (r.homeScreen()) {
        if (loginPhoneSubmitted && otherNickname(nickname(r.v))) loginPhoneSubmitted = false;
        if (loginPhoneSubmitted && !switched) {
          learnAtHome();
          return;
        }
        if (!switched
            && !accountPage
            && r.store.uniqueNickname(r.p, profiles, r.store.homeNickname(r.p))) {
          String seen = stableNickname();
          if (r.store.uniqueNickname(r.p, profiles, seen)) {
            matchedNickname = seen;
            return;
          }
        }
        if (homeVisits++ > 1) {
          if (switched) throw new Exception("切换后未能核对绑定手机号");
          confirmAtHome();
          return;
        }
        r.progress(switched ? "核对切换后的账号" : "核对当前游戏账号");
        accountUntil = r.elapsed() + 8500;
        r.touch(r.v.anchored(45,45,0,0));
        r.sleep(650);
        accountPage = true;
        continue;
      }
      if (r.p.optBoolean("popups", true) && r.closeNotice()) continue;
      if (accountPage) {
        if (boundPhone()) {
          r.home();
          learnAtHome();
          return;
        }
        Point next =
            r.first(new Rect(0, 86, 1280, 720), "=用户中心", "=账号管理", "=账户中心", "=账号中心", "=账号与安全");
        if (next != null) {
          long now = r.elapsed();
          if (now < nextCenterTap) { r.sleep(300); continue; }
          if (openAttempts++ >= 3) throw new Exception("账号入口未响应，请检查游戏中的用户中心");
          nextCenterTap = now + 1400;
          r.touch(next);
          continue;
        }
        if (r.elapsed() < accountUntil) {
          r.sleep(300);
          continue;
        }
        if (switched) throw new Exception("切换后无法核对账号中心");
        confirmAtHome();
        return;
      }
      if (r.rewardVisible()) {
        r.dismissReward();
        continue;
      }
      navigation.leave(r);
    }
  }
}
