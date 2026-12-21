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
      if (Math.abs(old.center.y - center.y) < 14 && (Math.abs(old.center.x - center.x) < 110 || old.value.equals(number))) {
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
    Rect plate=v.anchored(NAMEPLATE,0,0);
    List<Ocr.Word> words = v.words(plate);
    if (words.size() != 1) return "";
    Ocr.Word word = words.get(0);
    Rect b = word.box;
    if (b.left > v.leftX(104) || b.right >= plate.right - 1 || b.width() < 5*v.unitX()) return "";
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
      verificationStart=-1;
      r.svc.checkingAccount = false;
    }
  }

  private long verificationStart=-1;
  private void checkDeadline()throws Exception{
    r.svc.check(r.token);
    if(verificationStart>=0&&r.wallTime()-verificationStart>=180_000)
      throw new Exception("账号核对超过 3 分钟，未继续登录");
  }

  private void verifyCurrentWindow() throws Exception {
    int restarts=0,sameWindow=0;
    verificationStart=r.wallTime();
    for (;;) {
      checkDeadline();
      long epoch = r.svc.focusEpoch;
      try {
        verifyScreen();
        return;
      } catch (DailyService.ScreenChanged e) {
        boolean changed=epoch!=r.svc.focusEpoch;
        if(changed)sameWindow=0;else sameWindow++;
        if(++restarts>6||sameWindow>3)
          throw new Exception("登录画面反复变化，账号尚未核实，已停止重试");
        r.sleep(250L*restarts);
        if (changed) {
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
    Point previous=null;
    for (int frame=0; frame<14; frame++) {
      if (prompt == null) {
        previous=null;
        if (++absent == 2) return;
      } else {
        absent = 0;
        Point button = confirm ? prompt.confirm : prompt.cancel;
        if (confirm && switchEpoch != r.svc.focusEpoch) throw new DailyService.ScreenChanged();
        boolean stable=button!=null&&previous!=null&&Math.abs(button.x-previous.x)<9&&Math.abs(button.y-previous.y)<9;
        previous=button;
        if (stable && taps < (confirm?1:3) && frame-lastTap >= 4) {
          if(confirm)r.checkedTouch(button);else r.touch(button);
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
              if(switchAccount)r.checkedTouch(button);else r.touch(button);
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

  // Only a complete account row has a matching marker on the right.
  // The top summary may repeat the first saved number. A bottom fragment
  // can also be exposed to accessibility before it is actually selectable.
  private List<Cell> savedRows(List<Point> marks)throws Exception{
    Vision v=r.v;
    List<Cell> rows=new ArrayList<>();
    List<Cell> labels=read(v.anchored(new Rect(438,305,815,535),640,360));
    for(Point mark:marks){
      if(mark.y<v.middleY(338)||mark.y>v.middleY(512))continue;
      Cell row=null;
      for(Cell c:labels){
        if(c.center.y<mark.y-Math.round(30*v.unitY()) ||
            c.center.y>mark.y+Math.round(7*v.unitY()))continue;
        if(row!=null && !sameNumber(row.value,c.value))
          throw new Exception("同一账号行的号码不一致，未选择");
        if(row==null || !c.value.contains("*"))row=c;
      }
      if(row!=null)rows.add(row);
    }
    rows.sort(Comparator.comparingInt(c->c.center.y));
    return rows;
  }

  private Cell uniqueSaved(List<Cell> rows)throws Exception{
    int matches=0;
    for(Cell c:rows)if(Phones.matches(target,c.value))matches++;
    if(matches>1)throw new Exception("已保存账号中有多行匹配，未选择");
    return resolve(rows,target,profiles);
  }

  Cell chooseSaved() throws Exception {
    String last=null;
    long epoch=r.svc.focusEpoch;
    boolean reverse=false;
    int unchanged=0;
    for(int page=0;page<18;page++){
      r.shot();
      if(epoch!=r.svc.focusEpoch)return null;
      List<Point> marks=LoginNotice.savedMarkers(r);
      if(marks.isEmpty())return null;
      List<Cell> list=savedRows(marks);
      Cell choice=uniqueSaved(list);
      if(choice!=null){
        int left=r.v.left,top=r.v.top,width=r.v.viewW,height=r.v.viewH;
        r.sleep(220);r.watch();
        if(epoch!=r.svc.focusEpoch||left!=r.v.left||top!=r.v.top||
            width!=r.v.viewW||height!=r.v.viewH)return null;
        List<Point> fresh=LoginNotice.savedMarkers(r);
        if(fresh.isEmpty())return null;
        Cell again=uniqueSaved(savedRows(fresh));
        if(again==null||!sameNumber(again.value,choice.value)||
            Math.abs(again.center.y-choice.center.y)>8||Math.abs(again.center.x-choice.center.x)>12)return null;
        // Touch the verified number only, well clear of the dropdown and delete column.
        if(!r.v.anchored(new Rect(440,312,773,514),640,360).contains(again.center.x,again.center.y))return null;
        return again;
      }
      if(list.isEmpty())return null;
      StringBuilder signature=new StringBuilder();
      for(Cell c:list)signature.append(c.value).append('/').append(c.center.y/8).append('|');
      unchanged=signature.toString().equals(last)?unchanged+1:0;
      last=signature.toString();
      if(unchanged>=2){
        if(reverse)break;
        reverse=true;unchanged=0;last=null;
      }
      if(page==0)r.log("登录导航 · 已确认保存的账号列表，滚动查找完整号码");
      int x=r.v.middleX(677),upper=r.v.middleY(402),lower=r.v.middleY(490);
      r.listDrag(()->epoch==r.svc.focusEpoch&&!LoginNotice.savedMarkers(r).isEmpty(),x,reverse?upper:lower,x,reverse?lower:upper,480);
      r.sleep(430);
    }
    throw new Exception("已保存账号列表没有匹配的手机号");
  }

  // Only the SDK's black enter button and the dropdown inside the phone
  // field are actionable. Never substitute the links under the button.
  // The light grey SDK chevron is only a few pixels thick at native scale.
  // Find the two descending strokes inside the field above the enter button.
  private static Point chevron(Vision v,Point button){
    int cy=button.y-Math.round(99*v.unitY());
    int cx=button.x+Math.round(239*v.unitX());
    int best=0;Point hit=null;
    for(int y=cy-14;y<=cy+14;y++)for(int x=cx-15;x<=cx+15;x++){
      if(x<16||x>=1264||y<16||y>=704)continue;
      int hits=0;
      for(int sign:new int[]{-1,1})for(int t=1;t<=10;t++){
        int xx=x+Math.round(sign*t*v.unitX()),yy=y+Math.round((5-t)*v.unitY());
        int z=v.pixels[1280*yy+xx];
        int a=z>>16&255,b=z>>8&255,c=z&255;
        if(a>120&&a<237&&Math.abs(a-b)<13&&Math.abs(a-c)<13&&
            (v.pixels[(yy-4)*1280+xx]&255)>242&&(v.pixels[(yy+4)*1280+xx]&255)>242)hits++;
      }
      if(hits>=15&&hits>best){best=hits;hit=new Point(x,y);}
    }
    return hit;
  }

  static Point loginControl(Runner r,boolean enter)throws Exception{
    if(!LoginNotice.sheet(r)||LoginNotice.saved(r))return null;
    Point button=r.tpl("loginEnter");
    if(button==null)button=r.exact("进入游戏",new Rect(430,376,861,482));
    if(button==null||Math.abs(button.x-640)>96)return null;
    int dark=0;
    for(int i:new int[]{-160,-125,-92,92,125,160}){
      int c=r.v.pixels[button.y*1280+button.x+Math.round(i*r.v.unitX())];
      if(Math.max(c>>16&255,Math.max(c>>8&255,c&255))<108)dark++;
    }
    if(dark<5)return null;
    if(enter)return button;
    Point arrow=r.tpl("loginDropdown");
    if(arrow==null && r.has("loginSdkHeader"))return chevron(r.v,button);
    if(arrow==null||arrow.x<=button.x||arrow.y>=button.y||
        Math.abs(r.v.middle.localY(button.y)-r.v.middle.localY(arrow.y)-96)>38)return null;
    return new Point(arrow.x-Math.round(10*r.v.unitX()),arrow.y);
  }

  private String loginIssue="";
  private boolean waitLogin(String why){
    if(!why.equals(loginIssue))r.log("登录导航 · "+why+"，重新核对");
    loginIssue=why;
    return false;
  }

  boolean confirmLoginControl(boolean enter)throws Exception{
    long epoch=r.svc.focusEpoch;
    Point p=loginControl(r,enter);
    if(p==null)return waitLogin(enter?"未定位进入游戏按钮":"未定位账号下拉箭头");
    if(enter){
      List<Cell> first=read(r.v.anchored(FIELD,640,360));
      if(first.size()!=1||resolve(first,target,profiles)==null)return waitLogin("首帧账号未核实");
    }
    int width=r.v.viewW,height=r.v.viewH, left=r.v.left,top=r.v.top;
    r.sleep(240);r.watch();
    if(epoch!=r.svc.focusEpoch||width!=r.v.viewW||height!=r.v.viewH||left!=r.v.left||top!=r.v.top)
      return waitLogin("登录窗口发生变化");
    Point again=loginControl(r,enter);
    if(again==null||Math.abs(again.x-p.x)>8||Math.abs(again.y-p.y)>8)
      return waitLogin("登录控件位置变化");
    if(enter){
      List<Cell> numbers=read(r.v.anchored(FIELD,640,360));
      if(numbers.size()!=1||resolve(numbers,target,profiles)==null)return waitLogin("次帧账号未核实");
    }
    r.touch(again);
    loginIssue="";
    return true;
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

  // The back arrow on settings and the home avatar occupy the same corner.
  // Discard a stale tap if the profile, a login sheet or a late popup intervenes.
  private Point stableEntry(boolean center)throws Exception{
    long epoch=r.svc.focusEpoch;
    int display=r.svc.shotDisplay, window=r.svc.shotWindowId;
    int width=r.v.viewW,height=r.v.viewH,left=r.v.left,top=r.v.top;
    Point first=center?r.tpl("profileUserCenter"):r.profileEntry();
    if(first==null)return null;
    r.sleep(300);
    r.watch();
    if(epoch!=r.svc.focusEpoch || display!=r.svc.shotDisplay || window!=r.svc.shotWindowId ||
        width!=r.v.viewW || height!=r.v.viewH || left!=r.v.left || top!=r.v.top)return null;
    if(r.signPanel()||r.successReward()||r.has("loginSdkHeader")||UserCenter.panel(r.v)!=null)return null;
    Point current;
    if(center){
      if(!r.has("profileHome"))return null;
      current=r.tpl("profileUserCenter");
    }else{
      if(r.has("profileHome")||r.has("profileUserCenter")||!r.homeScreen())return null;
      current=r.profileEntry();
    }
    if(current==null || Math.abs(current.x-first.x)>8 || Math.abs(current.y-first.y)>8)return null;
    return current;
  }

  void verifyScreen() throws Exception {
    navigation.starting(r);
    boolean login = r.p.optBoolean("login", true),
        picked = false,
        listOpen = false,
        accountPage = false;
    int profileTaps = 0, centerMiss = 0, openAttempts = 0, unstableEntries = 0;
    boolean profileChecked = false, centerChecked = false;
    long accountUntil = 0, nextTitleTap = 0, nextCenterTap = 0;
    int switchSettle = 0;
    long transitionUntil=0, listUntil=0, pickedUntil=0, loginUntil=0;
    int unsure=0,titleTaps=0,formWait=0;
    long controlDeadline=0;
    while (true) {
      checkDeadline();
      r.watch();
      checkDeadline();
      Rect front = UserCenter.panel(r.v);
      UserCenter.SwitchPrompt prompt = UserCenter.switchPrompt(r, front);
      if (prompt != null) {
        boolean confirm = login && switchEpoch == r.svc.focusEpoch;
        dismissSwitchPrompt(prompt, confirm);
        switched = confirm;
        switchEpoch = -1;
        switchSettle = confirm ? 6 : 0;
        transitionUntil=confirm?r.elapsed()+18000:0;
        listUntil=pickedUntil=loginUntil=0;
        unsure=titleTaps=formWait=0;controlDeadline=0;
        picked = listOpen = accountPage = loginPhoneSubmitted = reopenCalendar = checkedCalendar = false;
        openAttempts = profileTaps = centerMiss = 0;
        navigation.reset();
        continue;
      }
      if(loginPhoneSubmitted&&loginUntil>0&&r.elapsed()>=loginUntil)
        throw new Exception("登录已提交，未确认目标账号，未重复点击");
      if(switched&&r.elapsed()<transitionUntil&&front!=null
          &&!r.has("loginSdkHeader")&&!r.has("loginEnter")){
        r.progress("等待用户中心退出");r.sleep(320);continue;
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
          transitionUntil=r.elapsed()+18000;
          loginPhoneSubmitted = reopenCalendar = checkedCalendar = false;
          r.log("账号切换 · 已确认当前号码不同");
          accountPage = false;
          profileTaps = 0;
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
      // During a channel change, the previous profile, an event page or
      // a loading frame can still be visible. They are not login actions.
      if (r.elapsed()<transitionUntil&&!r.has("loginSdkHeader")&&!r.has("loginEnter")
          &&!r.has("loginTitle")&&!r.signPanel()&&!r.homeScreen()){
        r.progress("等待切号画面稳定");r.sleep(320);continue;
      }
      if (HomeMenu.preview(r.v)) {
        r.progress("离开同僚预览，返回后核对账号");
        r.navigate(r.pageBack());
        r.sleep(550);
        navigation.reset();
        continue;
      }
        if (r.senseResult()) {
          r.leaveSenseResult();
          navigation.reset();
          continue;
        }
      if(r.closeRecruitResults(false)){
        navigation.reset();
        continue;
      }
      if (SweepResult.visible(r)) {
        SweepResult.leave(r);
        navigation.reset();
        continue;
      }
      Point cancelMedicine=EventMedicine.cancelForAccount(r);
      if(cancelMedicine!=null){
        r.progress("取消未提交的用药选择，重新核对账号");
        r.navigate(cancelMedicine);r.sleep(650);continue;
      }
      Point cancelSweep = SweepNotice.cancelForHome(r);
      if (cancelSweep != null) {
        r.progress("取消未提交的确认弹窗，返回后核对账号");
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
        if (openAttempts>=3) throw new Exception("点击用户中心后未识别到账号弹窗，请检查游戏画面");
        navigation.arrived();
        Point centerEntry=stableEntry(true);
        if(centerEntry==null){
          if(++unstableEntries>=6)throw new Exception("用户中心入口持续变化，未提交切号");
          continue;
        }
        unstableEntries=0;
        if (openAttempts < 2) centerChecked = false;
        if (openAttempts == 2 && !centerChecked) {
          r.checkStalledTouch("打开用户中心", centerEntry);
          centerChecked = true;
          continue;
        }
        r.progress("打开游戏用户中心");
        r.touch(centerEntry);
        openAttempts++;
        nextCenterTap=r.elapsed()+2500;
        accountPage=true;
        accountUntil=r.elapsed()+8500;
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
      if (LoginNotice.saved(r)) {
        if (!login) throw new Exception("当前在账号列表，请手动登录或开启自动登录");
        if(picked||loginPhoneSubmitted){
          if(r.elapsed()>=pickedUntil)throw new Exception("选中账号后列表未关闭，未重复选择");
          r.sleep(250);continue;
        }
        switchEpoch=-1;
        r.progress("查找已保存的目标手机号");
        Cell choice=chooseSaved();
        if(choice==null){
          if(++unsure>=5)throw new Exception("已保存账号列表未稳定，未点击");
          r.sleep(280);continue;
        }
        r.checkedTouch(choice.center);
        r.log("登录导航 · 已核对列表中的目标账号");
        listOpen=false; picked=true; unsure=0;
        pickedUntil=r.elapsed()+7000;
        continue;
      }
      if (listOpen) {
        if(r.elapsed()>=listUntil)throw new Exception("未确认保存的账号列表，已停止点击");
        r.sleep(250);continue;
      }
      if (r.loginBox()) {
        switchEpoch=-1;switchSettle=0;
        if(!login)throw new Exception("当前在游戏登录页，请手动登录或开启自动登录");
        if(loginPhoneSubmitted){r.progress("等待游戏登录完成");r.sleep(420);continue;}
        reopenCalendar=checkedCalendar=false;
        Cell current=find(r.v.anchored(FIELD,640,360));
        boolean enter=current!=null&&(!current.value.contains("*")||picked);
        if(picked&&!enter){
          if(r.elapsed()<pickedUntil){r.sleep(250);continue;}
          throw new Exception("选中账号后的手机号与目标不一致");
        }
        if(!confirmLoginControl(enter)){
          if(controlDeadline==0)controlDeadline=r.elapsed()+30000;
          if(r.elapsed()>=controlDeadline)throw new Exception(loginIssue+"，未继续点击");
          r.sleep(260);continue;
        }
        unsure=formWait=0;controlDeadline=0;
        if(!enter){
          r.log("登录导航 · 已核对账号下拉按钮，等待列表");
          listOpen=true;listUntil=r.elapsed()+8500;
          continue;
        }
        loginPhoneSubmitted=true;
        loginUntil=r.elapsed()+75000;
        transitionUntil=r.elapsed()+20000;
        r.log("登录页已核对目标手机号 · "+Phones.mask(target));
        picked=false;accountPage=false;profileTaps=0;
        navigation.entering(r);
        r.progress("等待游戏加载");
        r.sleep(1100);
        continue;
      }
      if (r.has("loginSdkHeader")||r.has("loginTitle")&&LoginNotice.sheet(r)){
        if(++formWait>=16)throw new Exception("登录窗口尚未就绪，未点击背景");
        r.progress("等待登录窗口稳定");r.sleep(300);continue;
      }
      if (r.loginTitle()) {
        if (!login) throw new Exception("当前在游戏登录页，请手动登录或开启自动登录");
        r.progress("等待登录窗口或主页");
        if(!loginPhoneSubmitted&&r.elapsed()>=nextTitleTap){
          if(titleTaps>=3)throw new Exception("登录标题未切换，已停止重复点击");
          if(LoginNotice.enterTitle(r)){
            navigation.entering(r);
            titleTaps++;
            nextTitleTap=r.elapsed()+4500;
          }
        }
        r.sleep(500);
        continue;
      }
      if (r.homeScreen()) {
        navigation.arrived();
        transitionUntil=0;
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
        if(accountPage && r.elapsed()<accountUntil){
          r.progress("等待收藏家履历或登录弹窗");
          r.sleep(350);
          continue;
        }
        if (profileTaps>=3) {
          if (switched) throw new Exception("切换后未能核对绑定手机号");
          confirmAtHome();
          return;
        }
        Point entry=stableEntry(false);
        if(entry==null){
          if(++unstableEntries>=6)throw new Exception("主页入口持续变化，未提交切号");
          continue;
        }
        unstableEntries=0;
        if (profileTaps < 2) profileChecked = false;
        if (profileTaps == 2 && !profileChecked) {
          r.checkStalledTouch("打开收藏家履历", entry);
          profileChecked = true;
          continue;
        }
        r.progress(switched ? "核对切换后的账号" : "核对当前游戏账号");
        r.navigationDeferred=false;
        r.navigate(entry);
        if(r.navigationDeferred){
          r.progress("等待主页头像稳定，重新定位收藏家履历");
          r.sleep(400);continue;
        }
        profileTaps++;
        r.log("账号核对 · 打开收藏家履历，第 "+profileTaps+" 次");
        accountUntil=r.elapsed()+6000;
        accountPage=true;
        r.sleep(650);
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
