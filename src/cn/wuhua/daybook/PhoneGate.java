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
    AccessibilityNodeInfo root = r.svc.getRootInActiveWindow();
    if (root != null && r.svc.game.contentEquals(String.valueOf(root.getPackageName())))
      nativeRows(root, area, rows, 0);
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
    for (; ; ) {
      long epoch = r.svc.focusEpoch;
      try {
        verifyScreen();
        return;
      } catch (DailyService.ScreenChanged e) {
        if (epoch != r.svc.focusEpoch) {
          navigation.reset();
          loginPhoneSubmitted = false;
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

  static final Rect CENTER_TITLE = new Rect(515, 145, 770, 222),
      CENTER_PHONE = new Rect(350, 228, 930, 317),
      CENTER_MENU = new Rect(343, 321, 931, 526),
      QUESTION = new Rect(423, 250, 857, 365),
      CONFIRM_BUTTON = new Rect(651, 377, 859, 482);

  boolean sdkCenter() throws Exception {
    return (r.has("sdkUserTitle") || r.exact("用户中心", CENTER_TITLE) != null)
        && (r.has("sdkCloseAccount")
            || r.first(CENTER_MENU, "@sdkSwitchRow", "=切换账号", "=账号信息", "=安全设置") != null);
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
    int homeVisits = 0, centerMiss = 0;
    long accountUntil = 0, nextTitleTap = 0;
    while (true) {
      r.watch();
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
      if (r.exact("是否切换账号", QUESTION) != null) {
        if (!switched || !login) throw new Exception("游戏正在等待手动确认切换账号");
        r.touch(r.first(CONFIRM_BUTTON, "=确定", "=确认"));
        loginPhoneSubmitted = false;
        picked = false;
        listOpen = false;
        accountPage = false;
        homeVisits = 0;
        r.sleep(650);
        continue;
      }
      if (sdkCenter()) {
        List<Cell> numbers = read(CENTER_PHONE);
        if (numbers.isEmpty() && centerMiss++ < 5) {
          r.sleep(260);
          continue;
        }
        if (resolve(numbers, target, profiles) != null) {
          r.progress("已核对当前登录手机号");
          r.xy(928, 166);
          r.sleep(390);
          r.home(!r.p.optBoolean("accountOnly") && !r.p.optBoolean("inventoryOnly"));
          if (!r.signPanel()) learnAtHome();
          return;
        }
        if (!numbers.isEmpty()) {
          if (!login) throw new Exception("游戏当前手机号不同，请开启自动登录以切换账号");
          if (switched) throw new Exception("切换后绑定手机号仍与目标不同");
          Point switcher = r.first(CENTER_MENU, "@sdkSwitchRow", "=切换账号");
          if (switcher == null) throw new Exception("用户中心未显示切换账号");
          switched = true;
          loginPhoneSubmitted = reopenCalendar = checkedCalendar = false;
          r.progress("切换到所选手机号");
          r.log("账号切换 · 已确认当前号码不同");
          r.touch(switcher);
          accountPage = false;
          homeVisits = 0;
          centerMiss = 0;
          continue;
        }
        if (switched) throw new Exception("切换后未能读到绑定手机号");
        r.xy(928, 166);
        confirmAtHome();
        return;
      }
      if (r.has("profileUserCenter") && r.has("profileHome")) {
        accountPage = true;
        accountUntil = android.os.SystemClock.elapsedRealtime() + 8500;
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
        r.progress("查找已保存的目标手机号");
        Cell choice = chooseSaved();
        r.touch(choice.center);
        listOpen = false;
        picked = true;
        continue;
      }
      if (r.loginBox()) {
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
        r.xy(870, 333);
        listOpen = true;
        continue;
      }
      if (r.loginTitle()) {
        if (!login) throw new Exception("当前在游戏登录页，请手动登录或开启自动登录");
        r.progress("进入游戏，等待登录窗口或主页");
        long now = android.os.SystemClock.elapsedRealtime();
        if (now >= nextTitleTap) {
          // The title accepts a tap anywhere. Keep clear of the agreement links
          // just beneath the prompt even when the device changes its viewport.
          r.xy(640, 405);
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
        accountUntil = android.os.SystemClock.elapsedRealtime() + 8500;
        r.xy(45, 45);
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
          r.touch(next);
          continue;
        }
        if (android.os.SystemClock.elapsedRealtime() < accountUntil) {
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
