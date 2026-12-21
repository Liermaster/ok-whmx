package cn.wuhua.daybook;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public final class Main extends DashboardUi {
  Store store;
  JSONObject looks, p, tradeDraft;
  String tradeOwner="", tradeRevision="";
  String seasonOwner="", seasonRevision="";
  JSONObject seasonDraft;
  JSONArray accounts, people;
  GameData game;
  long dataStamp;
  RoleForm roleForm;
  int index, page, scrollY, weeklyTab, tradeTab, tradeShelf;
  boolean sorting, wide, split;
  String selectedTask = "stamina";
  private Intent overlayRoute;
  LinearLayout body, content, details;
  ScrollView scroll;
  // Page IDs are saved across rotation and determine which task starts.
  // Both navigation layouts use the same independent display order.
  static final int DAILY = 0, ACCOUNTS = 1, JOURNAL = 2, RESEARCH = 3, TRIAL = 4, EVENT = 5, LIBRARY = 6, GROW = 7, TRADE = 8, SHOWCASE = 9, AWAKEN_TRIAL = 10, STORY = 11, SERIES = 12;
  int seriesTab;
  private static final int[] NAV_ORDER = {DAILY, RESEARCH, TRIAL, GROW, TRADE, SERIES, JOURNAL, LIBRARY, ACCOUNTS};
  private static final String[] SHORT_NAV = {"日常", "账号", "记录", "周常", "战斗", "战斗", "资料", "培养", "兑换", "战斗", "战斗", "战斗", "多项"};
  static final String[] NAV = {"日常队列", "账号管理", "执行记录", "周常", "自动战斗", "自动战斗", "资料工具", "培养", "兑换与签到", "自动战斗", "自动战斗", "自动战斗", "多项执行"};
  static final int[] ICON = {R.drawable.ui_queue, R.drawable.ui_person, R.drawable.ui_log, R.drawable.ui_calendar, R.drawable.ui_trial, R.drawable.ui_play, R.drawable.ui_tune, R.drawable.ui_up, R.drawable.ui_market, R.drawable.ui_play, R.drawable.ui_play, R.drawable.ui_play, R.drawable.ui_check};

  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    store = new Store(this);
    accounts = store.profiles();
    index = store.selected(accounts);
    p = accounts.optJSONObject(index);
    try {
      looks = store.asset("looks.json");
      loadGameData();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    if (saved != null) {
      page = saved.getInt("page");
      weeklyTab = saved.getInt("weeklyTab");tradeTab=saved.getInt("tradeTab");tradeShelf=saved.getInt("tradeShelf");
      scrollY = saved.getInt("scroll");
      selectedTask = saved.getString("task", "stamina");
      if ("inventory".equals(selectedTask)) selectedTask="stamina";
      sorting = saved.getBoolean("sort");
    } else overlayRoute = getIntent();
    draw();
    if (saved!=null && saved.getBundle("roleForm")!=null) showRoleForm(saved.getBundle("roleForm"));
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    overlayRoute = intent;
  }

  // Intent extras only select a screen. Never execute a task or edit a profile here.
  private boolean routeFromOverlay() {
    Intent route = overlayRoute;
    overlayRoute = null;
    if (route == null) return false;
    int target = route.getIntExtra("overlayPage", -1);
    if (target < 0 || target >= NAV.length) return false;
    page = target;
    sorting = false;
    scrollY = 0;
    if (target == TRADE) tradeTab = Math.max(0, Math.min(2,route.getIntExtra("weeklyTab",0)));
    if (target == RESEARCH) weeklyTab = Math.max(0, Math.min(2, route.getIntExtra("weeklyTab",0)));
    String task = route.getStringExtra("selectedTask");
    boolean specific = target == DAILY && Arrays.asList(Store.IDS).contains(task) && configurable(task);
    if (specific) selectedTask = task;
    draw();
    if (specific && !split) openTask(task);
    return true;
  }

  @Override
  protected void onResume() {
    super.onResume();
    PublicUpdates.schedule(this);
    PublicUpdates.check(this, false, null);
    if (store != null) {
      loadGameData();
      accounts = store.profiles();
      index = store.selected(accounts);
      p = accounts.optJSONObject(index);
      if (!routeFromOverlay()) redraw();
    }
    handler.removeCallbacks(liveFooter);
    handler.post(liveFooter);
  }

  void loadGameData() {
    try {
      game = new GameData(store);
      dataStamp = GameData.prefs(store).getLong("changed", 0);
      people = game.people;
    } catch (Exception e) {
      throw new IllegalStateException("读取游戏资料失败", e);
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    if (roleForm!=null && !roleForm.saving) out.putBundle("roleForm",roleForm.snapshot());
    out.putInt("page", page);
    out.putInt("weeklyTab",weeklyTab);out.putInt("tradeTab",tradeTab);out.putInt("tradeShelf",tradeShelf);
    out.putInt("scroll", scroll == null ? 0 : scroll.getScrollY());
    out.putString("task", selectedTask);
    out.putBoolean("sort", sorting);
  }

  @Override
  public void onConfigurationChanged(android.content.res.Configuration cfg) {
    super.onConfigurationChanged(cfg);
    redraw();
  }

  @Override
  public void onBackPressed() {
    if (sorting) {
      sorting = false;
      redraw();
    } else if (page != DAILY) go(DAILY);
    else super.onBackPressed();
  }

  void go(int n) {
    page = n;
    scrollY = 0;
    sorting = false;
    draw();
  }

  void persist() {
    if(!store.saveChecked(accounts,index)){
      accounts=store.profiles();index=store.selected(accounts);p=accounts.optJSONObject(index);
      toast("账号资料已变化或异常，本次修改未保存，请核对账号管理");
    }
  }

  void redraw() {
    if (scroll != null) scrollY = scroll.getScrollY();
    draw();
  }

  String val(String k) {
    return p.optString(k, "");
  }

  String phoneLabel(JSONObject a) {
    String s = Phones.mask(a.optString("phone"));
    return s.isEmpty() ? "待填手机号" : s;
  }

  boolean active() {
    return DailyService.live != null && DailyService.live.active;
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  void draw() {
    android.content.res.Configuration c = getResources().getConfiguration();
    wide = c.screenWidthDp >= 740;
    split = c.screenWidthDp >= 940 && page == DAILY && !sorting;
    LinearLayout shell = column();
    shell.setBackgroundColor(canvas);
    shell.setFocusableInTouchMode(true);
    setContentView(shell);
    getWindow()
        .getDecorView()
        .getWindowInsetsController()
        .setSystemBarsAppearance(
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
    shell.setOnApplyWindowInsetsListener(
        (view, in) -> {
          android.graphics.Insets b =
              in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          view.setPadding(b.left, b.top, b.right, b.bottom);
          return in;
        });
    LinearLayout across = new LinearLayout(this);
    shell.addView(across, new LinearLayout.LayoutParams(-1, 0, 1));
    if (wide) {
      LinearLayout rail = column();
      rail.setBackgroundColor(0xffe7efea);
      pad(rail, 12, 16);
      ScrollView railScroll = scrolling(rail);
      railScroll.setFillViewport(true);
      across.addView(railScroll, lp(166, -1));
      brand(rail);
      space(rail, 19);
      for (int id : NAV_ORDER) {
        if (id == JOURNAL) {
          space(rail, 5);
          divider(rail);
          space(rail, 10);
        }
        nav(rail, id, true);
        space(rail, 5);
      }
      rail.addView(new Space(this), new LinearLayout.LayoutParams(1, 0, 1));
      serviceLink(rail);
    }
    body = column();
    across.addView(body, new LinearLayout.LayoutParams(0, -1, 1));
    LinearLayout header = row(body);
    pad(header, wide ? 24 : 16, wide ? 12 : 8);
    header.setBackgroundColor(white);
    if (wide) {
      stretch(header, text(NAV[page], 23, true));
    } else {
      LinearLayout brandRow = new LinearLayout(this);
      brandRow.setGravity(Gravity.CENTER_VERTICAL);
      stretch(header, brandRow);
      logo(brandRow);
    }
    LinearLayout badge = new LinearLayout(this);
    badge.setGravity(Gravity.CENTER);
    pad(badge, 10, 0);
    badge.setMinimumHeight(dp(40));
    badge.addView(icon(R.drawable.ui_person, green), lp(17, 17));
    space(badge, 6);
    badge.addView(text(phoneLabel(p), 14, true));
    space(badge, 6);
    badge.addView(icon(R.drawable.ui_down, green), lp(14, 14));
    touchable(badge, soft, 10, false, this::switcher);
    badge.setContentDescription("切换账号，" + phoneLabel(p));
    header.addView(badge);
    divider(body);
    LinearLayout panes = new LinearLayout(this);
    body.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
    content = column();
    pad(content, wide ? 22 : 16, 15);
    scroll = scrolling(content);
    panes.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
    if (split || page==TRADE&&tradeTab!=1&&c.screenWidthDp>=955) {
      View rule = new View(this);
      rule.setBackgroundColor(line);
      panes.addView(rule, new LinearLayout.LayoutParams(1, -1));
      details = column();
      pad(details, 16, 17);
      ScrollView right = scrolling(details);
      right.setBackgroundColor(0xfff9faf7);
      panes.addView(right, lp(Math.min(340, c.screenWidthDp / 3), -1));
    } else details = null;
    if (!wide) {
      content.addView(text(NAV[page], 25, true));
      space(content, 12);
    }
    if (page == DAILY) {
      tasks();
      if (split) taskDetail(details, selectedTask);
      footer();
    } else if (page == ACCOUNTS) accountsPage();
    else if (page == JOURNAL) journal();
    else if (page == LIBRARY) library();
    else {
      if(page==TRIAL||page==EVENT||page==STORY||DemoProject.page(page)){
        int[] battlePages={TRIAL,EVENT,STORY,SHOWCASE,AWAKEN_TRIAL};
        tabs(content,new String[]{"自动试炼","自动活动","活动剧情","奇技初试","焕彰试用"},
            page==TRIAL?0:page==EVENT?1:page==STORY?2:3+DemoProject.kind(page),k->go(battlePages[k]));
      }
      if(page==SERIES)SeriesPage.draw(this);
      else if(page==TRADE)TradeProject.draw(this);
      else if (page == RESEARCH) WeeklyProject.draw(this);
      else if (page == GROW) GrowthProject.draw(this);
      else if (page == TRIAL) TrialProject.draw(this);
      else if (page==STORY) SeasonProject.draw(this,true);
      else if (DemoProject.page(page)) DemoProject.draw(this);
      else EventProject.draw(this);
      if (page != RESEARCH || weeklyTab!=2 || active()) footer();
    }
    if (!wide) {
      divider(shell);
      LinearLayout nav = row(shell);
      nav.setBackgroundColor(white);
      for (int id : NAV_ORDER) nav(nav, id, false);
    }
    final int y = scrollY;
    ScrollView current = scroll;
    current.post(() -> current.scrollTo(0, y));
  }

  void logo(LinearLayout owner) {
    ImageView mark = new ImageView(this);
    mark.setImageResource(R.drawable.ic_daybook);
    owner.addView(mark, lp(28, 28));
    space(owner, 8);
    owner.addView(text(getString(R.string.app_name), 19, true));
  }

  void brand(LinearLayout rail) {
    logo(row(rail));
  }

  void nav(LinearLayout owner, int n, boolean side) {
    LinearLayout item = new LinearLayout(this);
    item.setOrientation(side ? 0 : 1);
    item.setGravity(side ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
    if (side) pad(item, 10, 0);
    boolean selected=page==n||n==TRIAL&&(page==EVENT||page==STORY||DemoProject.page(page));
    int col = selected ? white : muted;
    touchable(item, selected ? green : 0, 10, false, () -> go(n));
    item.setSelected(selected);
    item.setContentDescription(NAV[n]);
    item.addView(icon(ICON[n], col), lp(20, 20));
    space(item, side ? 10 : 3);
    boolean compact = !side && getResources().getConfiguration().screenWidthDp < 640;
    TextView label = text(compact ? SHORT_NAV[n] : NAV[n], side ? 15 : 11, selected);
    label.setTextColor(col);
    if (!side) {label.setGravity(Gravity.CENTER);label.setSingleLine(true);}
    if(side)label.setMaxLines(1);
    item.addView(label);
    if (side) {
      owner.addView(item, lp(-1, 44));
      if (selected) item.post(() -> item.requestRectangleOnScreen(
          new android.graphics.Rect(0, 0, item.getWidth(), item.getHeight()), true));
    } else owner.addView(item, new LinearLayout.LayoutParams(0, dp(52), 1));
  }

  int enabledCount() {
    int count = 0;
    for (String id : Store.IDS) if (Store.enabled(p, id)) count++;
    return count;
  }

  final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
  TextView liveTitle, liveLine;
  boolean drawnActive;
  final Runnable liveFooter =
      new Runnable() {
        public void run() {
          if (System.currentTimeMillis() >= game.nextChange
              || dataStamp != GameData.prefs(store).getLong("changed", 0)) {
            loadGameData();
            redraw();
          }
          if (liveTitle != null && liveTitle.isAttachedToWindow()) {
            DailyService s = DailyService.live;
            boolean running = active();
            if (running != drawnActive) {
              redraw();
            } else if (running && s != null) {
              liveTitle.setText(s.heading);
              liveLine.setText(s.batchPosition() + (s.batchSize > 0 && s.runningProfile != null ? Phones.mask(s.runningProfile.optString("phone")) + " · " : "") + s.detail);
            }
          }
          handler.postDelayed(this, 600);
        }
      };

  @Override
  protected void onPause() {
    handler.removeCallbacks(liveFooter);
    super.onPause();
  }

  void footer() {
    divider(body);
    LinearLayout foot = row(body);
    pad(foot, wide ? 23 : 16, 8);
    foot.setBackgroundColor(white);
    LinearLayout note = column();
    drawnActive = active();
    liveTitle = text(drawnActive ? "正在执行" : "本次执行", 13, true);
    note.addView(liveTitle);
    space(note, 3);
    liveLine = secondary(page==SERIES ? SeriesPage.summary(p) : page==STORY ? SeasonProject.summary(this) : DemoProject.page(page) ? DemoProject.summary(p,DemoProject.kind(page)) : page == TRADE ? TradeProject.summary(this) : page == GROW ? GrowthProject.summary(p) : page == EVENT ? EventProject.summary(this) : page == TRIAL ? TrialSchedule.summary(p) : page == RESEARCH ? (weeklyTab==1?"金银纪行 · 一轮":WeeklyProject.summary(this)) : "自动签到 + " + enabledCount() + " 项任务", 12);
    note.addView(liveLine);
    stretch(foot, note);
    boolean running = active();
    String label = running ? "停止执行" : page==SERIES ? "一键执行" : page==STORY ? "开始剧情" : DemoProject.page(page) ? "开始试用" : page==TRADE ? (tradeTab==1?"领取签到":tradeTab==2&&new SeasonBook(store,p).pending()!=null?"核对扣款":"开始兑换") : page == GROW ? (GrowthProject.mode(p)==GrowthProject.FAVOR?"开始突破":"开始培养") : page == EVENT ? (new SeasonBook(store,p).differentBoard()?"检查活动更新":"开始活动") : page == TRIAL ? "开始试炼" : page == RESEARCH ? (weeklyTab==1?"开始研学":"开始周常") : val("phone").isEmpty() ? "填写手机号" : "开始执行";
    foot.addView(
        action(
            label,
            running ? R.drawable.ui_stop : R.drawable.ui_play,
            true,
            () -> {
              if (active()) {
                DailyService.live.stopWork();
                toast("已请求停止");
              } else if(page==SERIES) SeriesPage.start(this);
              else if(page==STORY) SeasonProject.start(this,true);
              else if(page==TRADE) TradeProject.start(this);
              else if(page==EVENT&&new SeasonBook(store,p).differentBoard())checkEvents();
              else if (page == GROW) GrowthProject.start(this);
              else if (page >= RESEARCH) startRun(false, false);
              else if (val("phone").isEmpty()) phoneDialog(index);
              else start();
            }),
        lp(-2, 44));
  }

  void tasks() {
    try{
      DailyProgress record=new DailyProgress(store,p);
      String pending=record.summary();
      if(!pending.isEmpty()){
        option(card(content),"本账号日常可续跑",pending+"。重新启动会跳过已完成和回执不明的项目，点此查看。",()->{
          if(active()){toast("请先停止队列");return;}
          new AlertDialog.Builder(this).setTitle("本账号日常进度").setMessage(pending+"。续跑时仍会核对账号。回执不明的任务请先在游戏内核实，已确认需要补做时可单独启动。清除进度后重新运行整队可能再次消耗体力或材料。")
              .setNegativeButton("保留进度",null).setPositiveButton("已核实，清除进度",(d,i)->{
                if(active()||!record.key.equals(DailyProgress.key(p)))return;
                try{record.clear();redraw();}catch(Exception e){toast(e.getMessage());}
              }).show();
        });
      }
    }catch(Exception e){content.addView(secondary("日常进度读取异常，请核对执行记录",14));}
    LinearLayout batch = row(content);
    int count = store.batchProfiles(true).size();
    batch.addView(action(count==0?"选择多账号名单":"一键多账号日常（" + count + "）", R.drawable.ui_play, true, this::startBatch));
    space(batch, 8);
    batch.addView(action("选择与排序", 0, false, this::batchSettings));
    space(content, 10);
    String result = GameData.prefs(store).getString("eventReport", "");
    String stored = GameData.prefs(store).getString("eventDetails", "");
    // Never reuse a different account's clear marks, including older summary-prefixed reports.
    EventHistory history = null;
    boolean boardResult = result.contains(EventBoard.MAP+" · ") && !result.contains("检查中止");
    boolean boardStored = EventReport.isBoard(stored);
    if (boardStored) stored = "";
    if (boardResult) result = "";
    SeasonBook activeSeason=new SeasonBook(store,p);
    if(activeSeason.differentBoard()){
      if(!stored.startsWith(activeSeason.name()))stored="";
      if(!result.contains(activeSeason.name()))result="";
    } else if (boardStored || stored.isEmpty()) {
      try {
        EventHistory current = new EventHistory(store,p,game.editions.get(EventBoard.EVENT));
        String counts = current.counts();
        if (!counts.isEmpty()) {
          history = current;
          if (!result.contains("检查中止") && !result.contains("未更新") && !result.contains("已撤回")) {
            String stamp = current.board.optString("scannedAt");
            result = stamp.isEmpty() ? counts : stamp + " · " + counts;
          }
        }
      } catch (JSONException ignored) { result = "活动记录读取失败，请重新检查活动更新"; }
    }
    final EventHistory report = history;
    boolean canUndo = GameData.prefs(store).contains(EventUpdate.UNDO);
    final String drops = stored;
    LinearLayout event = card(content);
    LinearLayout header = row(event);
    pad(header,14,10);

    LinearLayout summary=column();
    boolean mapped = report != null;
    summary.addView(text(mapped?EventBoard.MAP:"活动关卡",16,true));
    String[] status = result.split(" · ",2);
    boolean timed = status.length==2 && status[0].matches("[0-9]{2}/[0-9]{2} [0-9]{2}:[0-9]{2}");
    if(timed||result.isEmpty()){
      space(summary,3);
      summary.addView(secondary(timed?"上次检查 "+status[0]:"尚未检查",12));
    }
    stretch(header,summary);
    LinearLayout update=action("检查更新",R.drawable.ui_search,false,this::checkEvents);
    update.setContentDescription("检查活动更新");
    touchable(update,soft,10,false,this::checkEvents);
    header.addView(update);
    SeasonProject.status(this,event);
    if(!result.isEmpty()){
      String info=timed?status[1]:result;
      if(mapped&&info.startsWith(EventBoard.MAP+" · "))info=info.substring(EventBoard.MAP.length()+3);
      TextView line=secondary(info,13);
      line.setPadding(dp(15),0,dp(15),dp(12));
      event.addView(line);
    }
    if(mapped||!drops.isEmpty()||canUndo){
      divider(event);
      LinearLayout links=row(event);
      pad(links,5,1);
      if(mapped||!drops.isEmpty()){
        TextView detailsLink=text("关卡与掉落",14,true);
        detailsLink.setTextColor(green);
        pad(detailsLink,10,0);
        detailsLink.setMinimumHeight(dp(44));
        detailsLink.setContentDescription("查看主活动关卡和掉落");
        touchable(detailsLink,0,8,false,()->EventReport.open(this,report,drops));
        links.addView(detailsLink);
      }
      stretch(links,new Space(this));
      if(canUndo){
        TextView undo=secondary("撤回更新",13);
        pad(undo,10,0);
        undo.setMinimumHeight(dp(44));
        undo.setContentDescription("撤回上次活动更新");
        touchable(undo,0,8,false,()->new AlertDialog.Builder(this)
            .setTitle("撤回上次活动更新？").setMessage("恢复更新前的活动资料，保留之后单独核对的记录。")
            .setNegativeButton("取消",null).setPositiveButton("撤回",(d,i)->undoEventUpdate()).show());
        links.addView(undo);
      }
    }
    space(content, 10);
    LinearLayout sign = card(content);
    LinearLayout a = row(sign);
    pad(a, 14, 12);
    a.addView(icon(R.drawable.ui_calendar, green), lp(23, 23));
    space(a, 12);
    LinearLayout label = column();
    label.addView(text("每日签到", 16, true));
    space(label, 4);
    String lastSign = store.lastSign(p);
    label.addView(secondary(lastSign.isEmpty() ? "核对手机号后自动检查并领取" : "上次 " + lastSign, 13));
    stretch(a, label);
    TextView auto = text("自动", 12, true);
    auto.setTextColor(green);
    pad(auto, 9, 4);
    auto.setBackground(shape(soft, 8, false));
    a.addView(auto);
    space(content, 16);
    LinearLayout title = row(content);
    stretch(title, text("执行顺序", 18, true));
    title.addView(
        action(
            sorting ? "完成排序" : "调整顺序",
            sorting ? R.drawable.ui_check : R.drawable.ui_sort,
            false,
            () -> {
              sorting = !sorting;
              redraw();
            }));
    space(content, 8);
    LinearLayout list = card(content);
    List<String> sections = Store.order(p, false), children = Store.order(p, true);
    for (int i = 0; i < sections.size(); i++) {
      String id = sections.get(i);
      if (i > 0) divider(list);
      if (Store.COMPANY.equals(id)) {
        LinearLayout head = row(list);
        pad(head, 12, 6);
        head.setMinimumHeight(dp(52));
        head.setBackgroundColor(soft);
        stretch(head, text(String.format(Locale.ROOT, "%02d   派遣公司", i + 1), 17, true));
        if (sorting) arrows(head, id, i, sections.size());
        for (int j = 0; j < children.size(); j++) {
          divider(list);
          taskRow(list, children.get(j), j, children.size(), true);
        }
      } else taskRow(list, id, i, sections.size(), false);
    }
  }

  void taskRow(LinearLayout list, String id, int pos, int count, boolean child) {
    boolean on = Store.enabled(p, id);
    LinearLayout r = row(list);
    if (split && id.equals(selectedTask)) r.setBackgroundColor(0xffeef6ef);
    pad(r, child ? 25 : 10, 3);
    r.setMinimumHeight(dp(58));
    TextView seq = text(child ? Integer.toString(pos + 1) : String.format(Locale.ROOT, "%02d", pos + 1), 12, true);
    seq.setGravity(Gravity.CENTER);
    seq.setTextColor(on ? green : muted);
    seq.setBackground(shape(on ? soft : canvas, 8, false));
    r.addView(seq, lp(30, 28));
    space(r, 10);
    LinearLayout labels = column();
    labels.addView(text(Store.label(id), 16, true));
    String hint = taskHint(id);
    if (!hint.isEmpty()) {
      space(labels, 3);
      labels.addView(secondary(hint, 12));
    }
    stretch(r, labels);
    if (sorting) {
      arrows(r, id, pos, count);
    } else {
      Switch sw =
          toggle(
              Store.label(id) + "开关",
              on,
              b -> {
                Store.put(p.optJSONObject("enabled"), id, b);
                persist();
                redraw();
              });
      if (configurable(id)) {
        LinearLayout settings = action("设置", 0, false, () -> openTask(id));
        settings.setContentDescription(Store.label(id) + "设置");
        r.addView(settings, lp(-2, 42));
        space(r, 6);
        labels.setOnClickListener(v -> openTask(id));
      }
      r.addView(sw, lp(-2, 48));
    }
  }

  void arrows(LinearLayout r, String id, int pos, int count) {
    for (int d : new int[] {-1, 1}) {
      String alt = (d < 0 ? "上移" : "下移") + Store.label(id);
      ImageView arrow = icon(d < 0 ? R.drawable.ui_up : R.drawable.ui_down, green);
      pad(arrow, 10, 10);
      arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
      arrow.setContentDescription(alt);
      touchable(arrow, soft, 8, false, () -> { Store.move(p, id, d); persist(); redraw(); });
      boolean allowed = pos + d >= 0 && pos + d < count;
      arrow.setEnabled(allowed);
      arrow.setAlpha(allowed ? 1 : .25f);
      r.addView(arrow, lp(40, 40));
      space(r, 4);
    }
  }

  boolean configurable(String id) {
    return Arrays.asList("stamina", "field", "recruit", "tea").contains(id);
  }

  String runCap() {
    int n = p.optInt("runs", 1);
    return n == 0 ? "用尽可用体力" : "最多 " + n + " 次";
  }

  JSONObject character() {
    for (int i = 0; i < people.length(); i++)
      if (people.optJSONObject(i).optString("name").equals(val("char")))
        return people.optJSONObject(i);
    return null;
  }

  String teaName() {
    JSONObject c = character();
    if (c == null) return "";
    return val("tea").isEmpty() ? c.optJSONArray("teas").optString(0) : val("tea");
  }

  JSONArray stage() {
    return game.stages.optJSONArray(game.index(game.selectedKey(p)));
  }

  String taskHint(String id) {
    switch (id) {
      case "stamina":
        return stage() == null ? "关卡已下架或未开放，请重新选择" : stage().optString(2) + " · " + runCap();
      case "field":
        return p.optInt("hours", 20) + " 小时";
      case "recruit":
        return p.optInt("summons", 1) == 0 ? "最大 · 按空位和征集信" : "最多 " + p.optInt("summons", 1) + " 次";
      case "collect":
        return "领取已完成的征集结果";
      case "tea":
        if(character()!=null&&teaName().isEmpty()&&GameData.hasAnswers(character()))
          return val("char")+" · 自动识别适配茶叶 · "+teaPortions();
        if (character() == null || !GameData.offers(character(), teaName()))
          return val("char") + " · 请核对适配茶叶";
        if (!GameData.hasAnswers(GameData.answers(character(), teaName())))
          return val("char") + " · 品茗资料待补充";
        return val("char") + " · " + teaName() + " · " + teaPortions();
      case "cats":
        return "按门牌猫爪寻找，每日最多 3 次";
      default:
        return "";
    }
  }

  void openTask(String id) {
    selectedTask = id;
    if (split) {
      redraw();
      return;
    }
    LinearLayout panel = column();
    pad(panel, 16, 10);
    taskDetail(panel, id);
    new AlertDialog.Builder(this).setView(scrolling(panel)).setPositiveButton("完成", null).show();
    detailPanel = panel;
  }

  LinearLayout detailPanel;

  void changed() {
    persist();
    redraw();
    if (detailPanel != null && detailPanel.isAttachedToWindow()) {
      detailPanel.removeAllViews();
      taskDetail(detailPanel, selectedTask);
    } else detailPanel = null;
  }

  void taskDetail(LinearLayout parent, String id) {
    TextView kicker = secondary("任务设置", 13);
    parent.addView(kicker);
    space(parent, 5);
    parent.addView(text(Store.label(id), 22, true));
    space(parent, 14);
    LinearLayout card = card(parent);
    switch (id) {
      case "stamina":
        option(
            card,
            "刷取关卡或材料",
            stage() == null
                ? "原目标不可用 · 点此重选"
                : stage().optString(2) + "  ·  " + stage().optString(0),
            this::stagePicker);
        divider(card);
        option(
            card,
            "速通次数",
            runCap(),
            () -> numbers("runs", "速通次数", new int[] {0, 1, 2, 3, 5, 7, 10, 20}, " 次"));
        if (stage() != null) {
          heading(parent, "关卡掉落");
          StageDrops.render(
              this, parent, new StageCatalog.Stage(game.index(game.selectedKey(p)), stage()), null);
        }
        break;
      case "field":
        option(
            card,
            "外勤时长",
            p.optInt("hours", 20) + " 小时",
            () -> numbers("hours", "外勤时长", new int[] {4, 8, 12, 20}, " 小时"));
        break;
      case "recruit":
        option(
            card,
            "新开征集",
            taskHint("recruit"),
            () -> numbers("summons", "开始征集次数", new int[] {0, 1, 2, 3, 4}, " 次"));
        break;
      case "tea":
        option(
            card,
            "邀约器者",
            val("char"),
            () -> {
              List<String> names = new ArrayList<>();
              for (int i = 0; i < people.length(); i++)
                names.add(people.optJSONObject(i).optString("name"));
              List<String> labels=new ArrayList<>();
              for(String n:names)labels.add(n+" · "+WeeklyProject.favorText(store.favor(p,n)));
              selectFavor(
                  "邀约器者",
                  labels,names,
                  i -> {
                    Store.put(p, "char", names.get(i));
                    Store.put(p, "tea", "");
                    changed();
                  });
            });
        divider(card);
        option(
            card,
            "适配茶叶",
            teaName().isEmpty() ? "从茶室自动识别" : teaName(),
            () -> {
              List<String> teas = new ArrayList<>();
              JSONArray a = character() == null ? null : character().optJSONArray("teas");
              if (a == null || a.length() == 0) {
                toast("开始喝茶时会按头像查找，也可在资料工具识别适配茶叶");
                return;
              }
              for (int i = 0; i < a.length(); i++) teas.add(a.optString(i));
              select(
                  "选择适配茶叶",
                  teas,
                  i -> {
                    Store.put(p, "tea", teas.get(i));
                    changed();
                  });
            });
        divider(card);
        option(
            card,
            "使用份数",
            teaPortions(),
            () -> numbers("cups", "茶叶份数", new int[] {0, 1, 2, 3, 4, 5, 6, 7}, " 份"));
        divider(card);
        option(card, "房内衣装资料", val("char"), () -> showOutfits(val("char")));
        divider(card);
        option(card, "导入新皮肤", val("char"), () -> roleForm(true,false,val("char")));
        divider(card);
        option(card, "编辑角色资料", val("char"), () -> roleForm(false,true,val("char")));
        divider(card);
        option(card, "品茗话题与选项", val("char"), this::showAnswers);
        card.addView(secondary("优先邀请指定器者。请不到时改邀在场器者，沿用已泡好的茶，不修改首选。",13));
        divider(card);
        option(card, "本账号好感度", favorLabel(), this::editFavor);
        divider(card);
        option(card,"检查好感度","读取器者详情和感应进度",()->startSpecial("favor"));
        break;
    }
  }

  String teaPortions() {
    int cups = p.optInt("cups", 1);
    return cups == 0 ? "最大" : cups + " 份";
  }

  void numbers(String key, String title, int[] values, String unit) {
    List<String> labels = new ArrayList<>();
    String zero = key.equals("cups") ? "最大" : key.equals("summons") ? "最大（按空位和征集信）" : "用尽可用体力";
    for (int n : values) labels.add(n == 0 ? zero : n + unit);
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setSingleChoiceItems(
            labels.toArray(new String[0]),
            Arrays.binarySearch(values, p.optInt(key, 1)),
            (dialog, i) -> {
              Store.put(p, key, values[i]);
              dialog.dismiss();
              changed();
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private static final int PICK_STAGE = 120;

  String stockHint() {
    if (Phones.full(val("phone")).isEmpty()) return "请先填写手机号";
    return "已选 " + new Stock(this, val("pkg"), val("phone")).selected().size() + " 种材料";
  }

  void openStock(boolean edit) {
    if (Phones.full(val("phone")).isEmpty()) {
      phoneDialog(index);
      return;
    }
    startActivityForResult(
        new Intent(this, StockPage.class)
            .putExtra("phone", val("phone"))
            .putExtra("pkg", val("pkg"))
            .putExtra("edit", edit),
        121);
  }

  void stagePicker() {
    startActivityForResult(
        new Intent(this, StagePicker.class).putExtra(GameData.KEY, game.selectedKey(p)),
        PICK_STAGE);
  }

  String favorLabel() {
    String value = store.favor(p, val("char"));
    return WeeklyProject.favorText(value);
  }

  void editFavor() {
    if (Phones.full(val("phone")).isEmpty()) {
      phoneDialog(index);
      return;
    }
    String name = val("char");
    EditText field = new EditText(this);
    field.setSingleLine();
    field.setHint("填写游戏显示的等级或数值");
    field.setText(store.favor(p, name));
    field.setSelectAllOnFocus(true);
    LinearLayout box = column();
    pad(box, 20, 8);
    box.addView(field);
    new AlertDialog.Builder(this)
        .setTitle(name + " · " + phoneLabel(p) + " 好感度")
        .setView(box)
        .setPositiveButton(
            "保存",
            (d, i) -> {
              store.setFavor(p, name, field.getText().toString().trim());
              changed();
            })
        .setNeutralButton(
            "标记已满",
            (d, i) -> {
              store.setFavor(p, name, "已满");
              changed();
            })
        .setNegativeButton("取消", null)
        .show();
  }

  void showAnswers() {
    JSONObject who = character();
    String tea = teaName();
    JSONObject a = who == null ? null : GameData.answers(who, tea);
    StringBuilder info = new StringBuilder();
    if (who != null) info.append("适配茶叶　").append(GameData.join(who.optJSONArray("teas"), "、"));
    if (who != null && GameData.offers(who, tea) && GameData.hasAnswers(a)) {
      JSONArray topics = a.optJSONArray("topics"), branches = a.optJSONArray("branches");
      if (topics.length() > 0) info.append("\n\n话题\n").append(GameData.join(topics, "、"));
      for (int i = 0; i < branches.length(); i++)
        info.append("\n\n分支 ")
            .append(i + 1)
            .append("\n")
            .append(GameData.join(branches.optJSONArray(i), " → "));
    } else info.append("\n\n当前茶叶的对话资料待补充");
    new AlertDialog.Builder(this)
        .setTitle(val("char") + " · " + (tea.isEmpty() ? "品茗" : tea))
        .setMessage(info.toString().trim())
        .setPositiveButton("关闭", null)
        .show();
  }

  static final int IMPORT_DATA = 143;
  void roleForm(boolean skin,boolean edit,String who) {
    Bundle state=new Bundle();
    state.putString("name",who);state.putBoolean("skin",skin);state.putBoolean("edit",edit);
    showRoleForm(state);
  }

  void showRoleForm(Bundle state) {
    roleForm=new RoleForm(this,state);
    roleForm.show();
  }

  void pickPack() {
    Intent pick =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*");
    startActivityForResult(pick, IMPORT_DATA);
  }

  void applyPack(android.net.Uri uri) {
    // Document providers can be remote. Keep file I/O off the activity thread.
    new Thread(
            () -> {
              try {
                JSONObject pack = GameData.readPack(getContentResolver().openInputStream(uri));
                GameData.install(store, pack);
                JSONArray events = pack.optJSONArray("events"),
                    characters = pack.optJSONArray("characters");
                runOnUiThread(
                    () -> {
                      if (isFinishing() || isDestroyed()) return;
                      loadGameData();
                      redraw();
                      new AlertDialog.Builder(this)
                          .setTitle("资料已更新")
                          .setMessage(
                              "活动 "
                                  + (events == null ? 0 : events.length())
                                  + " 项 · 器者 "
                                  + (characters == null ? 0 : characters.length())
                                  + " 位")
                          .setPositiveButton("完成", null)
                          .show();
                    });
              } catch (Exception e) {
                runOnUiThread(
                    () -> {
                      if (!isFinishing() && !isDestroyed())
                        new AlertDialog.Builder(this)
                            .setTitle("导入失败")
                            .setMessage(e.getMessage())
                            .setPositiveButton("关闭", null)
                            .show();
                    });
              }
            },
            "GameDataImport")
        .start();
  }

  void showGameData() {
    loadGameData();
    StringBuilder msg = new StringBuilder();
    try {
      JSONObject slots = Discovery.group(Discovery.layer(store, "seen"), "banners");
      for (int i = 1; i <= 3; i++) {
        JSONObject slot = slots.optJSONObject(Integer.toString(i));
        if (slot == null) continue;
        String page = slot.optString("page"), label = slot.optString("label");
        msg.append("主页入口 ")
            .append(i)
            .append("　")
            .append(
                page.isEmpty()
                    ? (label.isEmpty() ? "入口图已记录，标题待核" : label + " · 画面读数")
                    : page + " · 已核对页面")
            .append("\n");
      }
    } catch (JSONException ignored) {
    }
    for (Map.Entry<String, String> e : game.eventStatus.entrySet()) {
      int activeStages = 0;
      for (int i = 0; i < game.stages.length(); i++)
        if (game.stages.optJSONArray(i).optString(1).startsWith(e.getKey() + "／")
            || game.stages.optJSONArray(i).optString(1).equals(e.getKey())) {
          activeStages++;
        }
      msg.append(e.getKey()).append("　").append(e.getValue());
      if ("开放中".equals(e.getValue()))
        msg.append(activeStages == 0 ? " · 关卡掉落待识别" : " · 可选 " + activeStages + " 关");
      msg.append("\n");
    }
    try {
      for (JSONObject item : GameData.entries(Discovery.layer(store, "seen"), "pendingStages")) {
        String event = item.optString("event");
        if (!game.eventStatus.containsKey(event) && item.optBoolean("verified"))
          msg.append(event)
              .append(" · 开放时间待核 · ")
              .append(item.optString("name"))
              .append("　")
              .append(GameData.join(item.optJSONArray("fixed"), "、"))
              .append(" / ")
              .append(GameData.join(item.optJSONArray("random"), "、"))
              .append("\n");
      }
    } catch (JSONException ignored) {
    }
    msg.append("\n已收录 ").append(people.length()).append(" 位器者");
    new AlertDialog.Builder(this)
        .setTitle("活动与器者")
        .setMessage(msg)
        .setPositiveButton("完成", null)
        .setNeutralButton("导入资料包", (d, i) -> pickPack())
        .show();
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request==RoleForm.PORTRAIT || request==RoleForm.SPRITE) {
      if (result==RESULT_OK && data!=null && data.getData()!=null && roleForm!=null)
        roleForm.received(request,data.getData());
      return;
    }
    if (request == IMPORT_DATA) {
      if (result == RESULT_OK && data != null && data.getData() != null) applyPack(data.getData());
      return;
    }
    if (request == 121) {
      changed();
      if (result == RESULT_OK
          && data != null
          && val("pkg").equals(data.getStringExtra("pkg"))
          && val("phone").equals(data.getStringExtra("phone"))) start(true);
      return;
    }
    if (request != PICK_STAGE || result != RESULT_OK || data == null) return;
    String choice = data.getStringExtra(GameData.KEY);
    loadGameData();
    if (game.index(choice) < 0) {
      toast("关卡已下架或未开放，请重新选择");
      return;
    }
    Store.put(p, GameData.KEY, choice);
    Store.put(
        p, "stageRevision", game.selectionRevision(game.stages.optJSONArray(game.index(choice))));
    changed();
  }

  void switcher() {
    String[] labels = new String[accounts.length()];
    for (int i = 0; i < labels.length; i++) {
      JSONObject a = accounts.optJSONObject(i);
      labels[i] = a.optString("name") + "  ·  " + phoneLabel(a);
    }
    new AlertDialog.Builder(this)
        .setTitle("切换执行账号")
        .setSingleChoiceItems(
            labels,
            index,
            (d, i) -> {
              d.dismiss();
              choose(i);
            })
        .setPositiveButton("管理账号", (d, i) -> go(ACCOUNTS))
        .setNegativeButton("取消", null)
        .show();
  }

  void choose(int i) {
    index = i;
    p = accounts.optJSONObject(i);
    scrollY = 0;
    persist();
    draw();
  }

  void batchSettings() {
    List<JSONObject> order = store.batchProfiles(false);
    if (order.isEmpty()) { go(ACCOUNTS); toast("请先添加游戏手机号"); return; }
    Set<String> selected = new LinkedHashSet<>();
    for (JSONObject profile : store.batchProfiles(true)) selected.add(Store.accountKey(profile));
    ScrollView scroller = new ScrollView(this);
    LinearLayout rows = column();
    scroller.addView(rows);
    Runnable render = new Runnable() {
      public void run() {
        rows.removeAllViews();
        for (int i = 0; i < order.size(); i++) {
          final int at = i;
          JSONObject profile = order.get(i);
          String key = Store.accountKey(profile);
          LinearLayout row = row(rows);
          CheckBox check = new CheckBox(Main.this);
          check.setText(phoneLabel(profile) + "  " + store.homeNickname(profile));
          check.setChecked(selected.contains(key));
          check.setOnCheckedChangeListener((v, on) -> { if (on) selected.add(key); else selected.remove(key); });
          stretch(row, check);
          for (int delta : new int[]{-1, 1}) {
            View move = action(delta < 0 ? "上移" : "下移", 0, false, () -> {
              Collections.swap(order, at, at + delta);
              run();
            });
            move.setEnabled(at + delta >= 0 && at + delta < order.size());
            row.addView(move);
          }
        }
      }
    };
    render.run();
    new AlertDialog.Builder(this).setTitle("多账号执行顺序").setView(scroller)
        .setPositiveButton("保存", (d, w) -> { store.saveBatch(order, selected); redraw(); })
        .setNegativeButton("取消", null).show();
  }

  void startBatch() {
    List<JSONObject> profiles = store.batchProfiles(true);
    if (profiles.isEmpty()) { batchSettings(); return; }
    if (!serviceReady()) return;
    if (!DailyService.live.startBatch()) { toast("有队列正在执行"); return; }
    moveTaskToBack(true);
  }

  void library() {
    WeeklyProject.favorTools(this);
    TradeProject.library(this);
    heading(content, "当前账号的材料");
    LinearLayout stock=card(content);
    option(stock,"识别材料库存",stockHint(),()->{
      if(Phones.full(val("phone")).isEmpty()){phoneDialog(index);return;}
      if(new Stock(this,val("pkg"),val("phone")).selected().isEmpty()){openStock(true);return;}
      start(true);
    });
    divider(stock);
    option(stock,"选择识别材料","按材料分类勾选",()->openStock(true));
    divider(stock);
    option(stock,"库存记录","查看数量与上次识别时间",()->openStock(false));
    heading(content,"器者与衣装");
    LinearLayout archive=card(content);
    option(archive,"识别器者和衣装","从顿舍入驻页和衣装预览读取小人图",()->startSpecial("dress"));
    divider(archive);
    option(archive,"识别适配茶叶","按头像读取茶室名单，不消耗茶叶或体力",()->startSpecial("teaScan"));
    divider(archive);
    option(archive,"同步本号焕彰进度","只看列表角标，白色已焕彰，深色未焕彰",()->startSpecial("awaken"));
    divider(archive);
    option(archive,"填写品茗选项","选择器者，保留已识别图片",()->{
      List<String> names=new ArrayList<>();
      for(int i=0;i<people.length();i++)names.add(people.optJSONObject(i).optString("name"));
      selectPerson("品茗选项",names,names,i->{
        Bundle state=new Bundle();
        state.putString("name",names.get(i));state.putBoolean("edit",true);
        state.putBoolean("answersOnly",true);showRoleForm(state);
      });
    });
    heading(content,"活动与公开资料");
    LinearLayout dataCard = card(content);
    long attempt = GameData.prefs(store).getLong("attempt", 0);
    String checked =
        attempt == 0
            ? "首次检查中"
            : new java.text.SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())
                    .format(new Date(attempt))
                + " · "
                + GameData.prefs(store).getString("webStatus", "");
    option(
        dataCard,
        "检查公开资料更新",
        PublicUpdates.busy ? "正在检查" : checked,
        () -> {
          if (PublicUpdates.busy) {
            toast("正在检查");
            return;
          }
          PublicUpdates.check(
              this,
              true,
              () -> {
                if (!isDestroyed()) {
                  loadGameData();
                  redraw();
                  toast(GameData.prefs(store).getString("webStatus", "已检查"));
                }
              });
          redraw();
        });
    divider(dataCard);
    option(dataCard, "检查活动更新", "打开游戏，核对商店、剧情、战斗关卡和掉落", this::checkEvents);
    if (GameData.prefs(store).contains(EventUpdate.UNDO)) {
      divider(dataCard);
      option(dataCard, "撤回上次活动更新", "恢复更新前的活动资料", this::undoEventUpdate);
    }
    heading(content,"手动导入");
    LinearLayout imports=card(content);
    option(imports, "导入新角色", "名字、立绘、小人和品茗选项", () -> roleForm(false,false,""));
    divider(imports);
    option(imports, "导入新皮肤", "选择所属角色和皮肤小人图", () -> roleForm(true,false,val("char")));
    divider(dataCard);
    option(
        dataCard,
        "活动与器者",
        people.length() + " 位器者 · " + game.stages.length() + " 个可选关卡",
        this::showGameData);
    divider(imports);
    option(imports, "导入资料包", "更新限时活动、掉落和品茗选项", this::pickPack);
  }

  void accountsPage() {
    if(store.profilesDb.locked()){
      content.addView(secondary("账号资料异常，当前只读，原始记录已保留。请先核对账号，恢复前将保留损坏记录。",15));
      if(store.profilesDb.canRestore()){
        boolean backup=store.profilesDb.hasBackup();
        content.addView(action(backup?"恢复上次正常配置":"恢复仍可读取的账号",R.drawable.ui_person,false,()->
            new AlertDialog.Builder(this).setTitle("恢复本机账号配置")
                .setMessage(backup?"将以最近一次正常保存的账号列表替换当前列表。原始记录保留在本机。":"没有可用备份。仅恢复能完整读取的账号。异常记录隔离保存在本机。")
                .setNegativeButton("取消",null).setPositiveButton("恢复",(d,i)->{
                  if(active()||!store.profilesDb.restore()){toast("未能恢复，请核对当前状态");return;}
                  accounts=store.profiles();index=store.selected(accounts);p=accounts.optJSONObject(index);
                  redraw();
                }).show()));
      }
      for(int j=0;j<accounts.length();j++)content.addView(secondary(phoneLabel(accounts.optJSONObject(j)),14));
      return;
    }
    LinearLayout heading = row(content);
    stretch(heading, text("游戏账号", 18, true));
    heading.addView(
        action(
            "添加账号",
            R.drawable.ui_plus,
            false,
            () -> phoneDialog(val("phone").isEmpty() ? index : -1)));
    space(content, 8);
    LinearLayout list = card(content);
    for (int i = 0; i < accounts.length(); i++) {
      final int number = i;
      JSONObject a = accounts.optJSONObject(i);
      LinearLayout r = row(list);
      pad(r, 10, 6);
      RadioButton rb = new RadioButton(this);
      rb.setChecked(i == index);
      rb.setButtonTintList(android.content.res.ColorStateList.valueOf(green));
      rb.setContentDescription("选择" + phoneLabel(a));
      rb.setOnClickListener(v -> choose(number));
      r.addView(rb, lp(40, 46));
      LinearLayout label = column();
      label.addView(text(phoneLabel(a), 17, true));
      space(label, 4);
      String nickname = store.homeNickname(a);
      if (!nickname.isEmpty()) label.addView(text("游戏昵称 · " + nickname, 14, false));
      label.addView(secondary(a.optString("name") + (index == i ? " · 当前账号" : ""), 13));
      stretch(r, label);
      label.setOnClickListener(v -> choose(number));
      r.addView(action("编辑", 0, false, () -> phoneDialog(number)));
      if (i + 1 < accounts.length()) divider(list);
    }
    option(card(content), "多账号执行顺序", "勾选账号并调整先后", this::batchSettings);
    heading(content, "当前账号的启动设置");
    LinearLayout config = card(content);
    String nickname = store.homeNickname(p);
    option(
        config,
        "绑定游戏昵称",
        nickname.isEmpty() ? "核对手机号后自动读取，也可手动填写" : nickname,
        this::nicknameDialog);
    divider(config);
    flag(config, "launch", "自动启动游戏");
    divider(config);
    flag(config, "login", "自动登录指定手机号");
    divider(config);
    flag(config, "popups", "自动关闭已识别的公告弹窗");
    divider(config);
    option(config, "游戏渠道", val("pkg"), this::packages);
    if (!wide) {
      heading(content, "系统权限");
      serviceLink(card(content));
    }
  }

  void flag(LinearLayout parent, String key, String title) {
    LinearLayout r = row(parent);
    pad(r, 14, 0);
    stretch(r, text(title, 15, false));
    r.addView(
        toggle(
            title,
            p.optBoolean(key, true),
            b -> {
              Store.put(p, key, b);
              persist();
            }));
  }

  void serviceLink(LinearLayout parent) {
    option(
        parent,
        "无障碍服务",
        DailyService.live != null ? "已开启" : "前往开启",
        () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  }

  void phoneDialog(int pos) {
    JSONObject data =
        pos < 0 ? Store.fresh("账号 " + (accounts.length() + 1)) : accounts.optJSONObject(pos);
    LinearLayout box = column();
    pad(box, 22, 10);
    box.addView(text("登录手机号", 15, true));
    EditText tel = new EditText(this);
    tel.setSingleLine();
    tel.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
    tel.setHint("输入完整手机号，可带 + 区号");
    tel.setText(data.optString("phone"));
    tel.setSelectAllOnFocus(true);
    tel.setContentDescription("登录手机号");
    box.addView(tel);
    space(box, 12);
    box.addView(text("账号备注（选填）", 15, true));
    EditText alias = new EditText(this);
    alias.setSingleLine();
    alias.setText(data.optString("name"));
    alias.setContentDescription("账号备注");
    box.addView(alias);
    box.addView(secondary("用于匹配游戏已保存的手机号，仅保存在本机。", 13));
    AlertDialog d =
        new AlertDialog.Builder(this)
            .setTitle(pos < 0 ? "添加账号" : "编辑账号")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .create();
    d.setOnShowListener(
        ev ->
            d.getButton(-1)
                .setOnClickListener(
                    btn -> {
                      String full = Phones.full(tel.getText().toString());
                      if (full.isEmpty()) {
                        tel.setError("请输入完整手机号，非 +86 号码请带国际区号");
                        return;
                      }
                      for (int i = 0; i < accounts.length(); i++)
                        if (i != pos && full.equals(accounts.optJSONObject(i).optString("phone"))) {
                          tel.setError("这个手机号已经添加");
                          return;
                        }
                      String name = alias.getText().toString().trim();
                      Store.put(
                          data,
                          "name",
                          name.isEmpty()
                              ? "账号 " + (pos < 0 ? accounts.length() + 1 : pos + 1)
                              : name);
                      Store.put(data, "phone", full);
                      if (pos < 0) {
                        accounts.put(data);
                        index = accounts.length() - 1;
                        p = data;
                      }
                      persist();
                      d.dismiss();
                      redraw();
                    }));
    d.show();
  }

  void nicknameDialog() {
    if (val("phone").isEmpty()) {
      phoneDialog(index);
      return;
    }
    EditText input = new EditText(this);
    input.setSingleLine();
    input.setHint("填写游戏主界面左上角的昵称");
    input.setText(store.homeNickname(p));
    input.setSelectAllOnFocus(true);
    LinearLayout box = column();
    pad(box, 22, 8);
    box.addView(input);
    new AlertDialog.Builder(this)
        .setTitle("绑定游戏昵称 · " + phoneLabel(p))
        .setView(box)
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "保存",
            (d, w) -> {
              store.setHomeNickname(p, input.getText().toString());
              redraw();
            })
        .show();
  }

  void packages() {
    ArrayList<String> names = new ArrayList<>(), pkgs = new ArrayList<>();
    Intent in = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    for (android.content.pm.ResolveInfo a : getPackageManager().queryIntentActivities(in, 0)) {
      String pkg = a.activityInfo.packageName;
      String label = a.loadLabel(getPackageManager()).toString();
      String name = (label + " " + pkg).toLowerCase(Locale.ROOT);
      if (name.matches(".*(物华|物華|cipaishe|wuhua|whmx|neo artifacts).*")) {
        pkgs.add(pkg);
        names.add(label + "　" + pkg);
      }
    }
    if (names.isEmpty()) {
      toast("未找到已安装的物华弥新");
      return;
    }
    select(
        "选择游戏渠道",
        names,
        i -> {
          Store.put(p, "pkg", pkgs.get(i));
          persist();
          redraw();
        });
  }

  void journal() {
    String records = getSharedPreferences("journal", 0).getString("text", "").trim();
    if (records.isEmpty()) {
      LinearLayout blank = card(content);
      pad(blank, 18, 22);
      blank.addView(text("还没有执行记录", 17, true));
      space(blank, 6);
      blank.addView(secondary("开始执行后，这里会显示手机号核对、签到和每项任务的结果。", 14));
      return;
    }
    heading(content,"最近执行的记录");
    int retries=0,stops=0;
    for(String line:records.split("\n")){
      if(line.contains("导航 · 已点「")&&!line.endsWith("第 1 次"))retries++;
      if(line.contains("队列停止 ·"))stops++;
    }
    content.addView(secondary("当前记录内 · 导航重试 "+retries+" 次 · 队列中止 "+stops+" 次",13));
    space(content, 10);
    LinearLayout list = card(content);
    for (String s : records.split("\n")) {
      if (s.trim().isEmpty()) continue;
      LinearLayout r = row(list);
      pad(r, 13, 10);
      int at = s.indexOf("  ");
      String message = at < 0 ? s : s.substring(at + 2);
      if (at > 0) {
        r.addView(secondary(s.substring(0, at), 12), lp(65, -2));
      }
      TextView item = text(message, 14, false);
      if (message.contains("待复核") || message.contains("停止")) item.setTextColor(amber);
      stretch(r, item);
      divider(list);
    }
  }

  void select(String title, List<String> labels, java.util.function.IntConsumer pick) {
    selectPerson(title,labels,null,pick);
  }

  void selectPerson(String title,List<String> labels,List<String> names,java.util.function.IntConsumer pick) {
    selectPerson(title,labels,names,null,pick);
  }

  void selectPerson(String title,List<String> labels,List<String> names,Map<String,String> ranks,java.util.function.IntConsumer pick) {
    selectPerson(title,labels,names,ranks,null,pick);
  }

  void selectFavor(String title,List<String> labels,List<String> names,java.util.function.IntConsumer pick){
    selectPerson(title,labels,names,null,new FavorSort(store,p,names),pick);
  }

  private void selectPerson(String title,List<String> labels,List<String> names,Map<String,String> ranks,
      FavorSort favor,java.util.function.IntConsumer pick) {
    Map<String,String> jobs=names==null?null:Professions.index(people);
    String[] filter={Professions.ALL,Professions.ALL};
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(1);
    box.setFocusableInTouchMode(true);
    box.setPadding(dp(12), 0, dp(12), 0);
    EditText search = new EditText(this);
    search.setSingleLine();
    search.setHint("输入关键词筛选");
    box.addView(search);
    ListView list = new ListView(this);
    box.addView(
        list,
        new LinearLayout.LayoutParams(
            -1,
            dp(
                Math.max(
                    98, Math.min(360, getResources().getConfiguration().screenHeightDp - (names==null?235:ranks==null&&favor==null?277:315))))));
    List<Integer> ids = new ArrayList<>();
    ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
    list.setAdapter(adapter);
    Runnable refresh =
        () -> {
          ids.clear();
          adapter.setNotifyOnChange(false);
          adapter.clear();
          String k = search.getText().toString().trim();
          for (int i = 0; i < labels.size(); i++)
            if (labels.get(i).contains(k) && (names==null || names.get(i).isEmpty()
                || Professions.matches(jobs,names.get(i),filter[0]) && (ranks==null||Professions.matches(ranks,names.get(i),filter[1])))) {
              ids.add(i);
            }
          if(favor!=null)ids.sort((a,b)->favor.compare(names.get(a),names.get(b)));
          for(int i:ids){
            String who=names==null?"":names.get(i);
            adapter.add(who.isEmpty()?labels.get(i):labels.get(i)+"　· "+(ranks==null?"":ranks.getOrDefault(who,Professions.UNKNOWN)+" · ")+jobs.getOrDefault(who,Professions.UNKNOWN));
          }
          adapter.notifyDataSetChanged();
        };
    if(names!=null){
      box.addView(Professions.tabs(this,false,job->{filter[0]=job;refresh.run();list.setSelection(0);}),0);
      if(favor!=null)box.addView(favor.bar(this,false,()->{refresh.run();list.setSelection(0);}),1);
      if(ranks!=null)box.addView(Professions.tabs(this,false,"品级",Professions.RANKS,
        rank->{filter[1]=rank;refresh.run();list.setSelection(0);}),0);
      TextView empty=secondary("没有匹配的器者",14);
      empty.setGravity(Gravity.CENTER);
      box.addView(empty,lp(-1,64));
      list.setEmptyView(empty);
    }
    refresh.run();
    search.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

          public void afterTextChanged(Editable s) {
            refresh.run();
          }

          public void onTextChanged(CharSequence s, int a, int b, int c) {}
        });
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setNegativeButton("取消", null)
            .create();
    list.setOnItemClickListener(
        (a, v, i, id) -> {
          int key = ids.get(i);
          dialog.dismiss();
          pick.accept(key);
        });
    dialog.show();
  }

  void showOutfits(String name) {
    JSONArray rows;
    try {
      rows = RoomPictures.all(this, looks, name);
    } catch (Exception e) {
      toast("读取衣装资料失败");
      return;
    }
    if (rows.length() == 0) {
      toast("该器者暂无房内衣装资料");
      return;
    }
    ArrayList<String> labels = new ArrayList<>();
    for (int j = 0; j < rows.length(); j++) {
      JSONObject row = rows.optJSONObject(j);
      labels.add(row.optString("skin") + "　" + row.optString("note"));
    }
    select(
        name + " · 房内衣装资料",
        labels,
        i -> {
          JSONObject item = rows.optJSONObject(i);
          LinearLayout panel = new LinearLayout(this);
          panel.setOrientation(1);
          panel.setPadding(dp(18), dp(10), dp(18), dp(8));
          String file = item.optString("file");
          if (item.has("local")) {
            ImageView ref = new ImageView(this);
            ref.setAdjustViewBounds(true);
            ref.setImageBitmap(
                android.graphics.BitmapFactory.decodeFile(
                    RoomPictures.file(this, item.optString("local")).getPath()));
            panel.addView(ref, new LinearLayout.LayoutParams(-1, dp(210)));
          }
          if (!file.isEmpty())
            try (java.io.InputStream in = getAssets().open("looks/" + file + ".webp")) {
              ImageView ref = new ImageView(this);
              ref.setAdjustViewBounds(true);
              ref.setImageBitmap(android.graphics.BitmapFactory.decodeStream(in));
              panel.addView(ref, new LinearLayout.LayoutParams(-1, dp(210)));
            } catch (java.io.IOException ignored) {
            }
          panel.addView(text(item.optString("note"), 15, false));
          AlertDialog.Builder preview =
              new AlertDialog.Builder(this)
                  .setTitle(name + " · " + item.optString("skin"))
                  .setView(panel)
                  .setPositiveButton("关闭", null);
          if (item.has("local"))
            preview.setNeutralButton(
                "移除此图",
                (dialog, which) -> {
                  try {
                    RoomPictures.remove(this, name, item.getString("local"));
                    toast("已移除小人图");
                  } catch (Exception e) {
                    toast("移除小人图失败");
                  }
                });
          preview.show();
        });
  }

  void start() {
    start(false);
  }

  void checkEvents() {
    startRun(false, true);
  }

  void undoEventUpdate() {
    if (DailyService.live != null && DailyService.live.active) {
      toast("请等当前队列结束后再撤回活动更新");
      return;
    }
    try {
      EventUpdate.undo(store);
      loadGameData();
      redraw();
      toast("已撤回上次活动更新");
    } catch (Exception e) { toast(e.getMessage()); }
  }

  void start(boolean inventoryOnly) {
    startRun(inventoryOnly, false);
  }

  boolean serviceReady() {
    if(store.profilesDb.locked()){toast("账号资料异常，请先核对账号管理");go(ACCOUNTS);return false;}
    if (DailyService.live == null) {
      new AlertDialog.Builder(this)
          .setTitle("开启" + getString(R.string.app_name) + "无障碍服务")
          .setMessage("游戏以画面呈现按钮。服务通过本机截图识别文字和按钮，并执行当前队列。")
          .setPositiveButton(
              "打开设置", (a, b) -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
          .setNegativeButton("取消", null)
          .show();
      return false;
    }
    return true;
  }

  void startRun(boolean inventoryOnly, boolean eventOnly) {
    startRun(inventoryOnly,eventOnly,"");
  }
  void startSpecial(String mode){startRun(false,false,mode);}
  void startRun(boolean inventoryOnly,boolean eventOnly,String mode) {
    boolean weekly=mode.equals("scan") || mode.isEmpty() && page==RESEARCH && weeklyTab==0 && !eventOnly;
    boolean favor=mode.equals("favor");
    boolean demo=DemoProject.page(page)&&!eventOnly&&!inventoryOnly&&
        (mode.isEmpty()||mode.equals(DemoProject.mode(DemoProject.kind(page),true))||page==AWAKEN_TRIAL&&mode.equals("trialReview"));
    String extra=page==GROW&&mode.isEmpty()&&!eventOnly?"growth":mode;
    boolean growing=extra.equals("growth")||extra.equals("preview");
    boolean discover=extra.equals("dress")||extra.equals("awaken")||extra.equals("teaScan")||extra.equals("gearRead");
    boolean season=mode.equals("seasonChapters")||mode.equals("seasonRead")||mode.equals("seasonBuy")||mode.equals("seasonStory");
    boolean trade=extra.equals("marketRead")||extra.equals("marketBuy")||extra.equals("journey");
    if((growing||discover||trade||season)&&Store.accountKey(p).isEmpty()){phoneDialog(index);return;}
    if(growing)try{
      String issue=GrowthProject.invalid(p,store.asset("growth.json"));
      if(issue!=null){toast(issue);return;}
    }catch(Exception ex){toast("无法读取培养资料");return;}
    if((weekly||favor||demo)&&Store.accountKey(p).isEmpty()){phoneDialog(index);return;}
    if(weekly && mode.isEmpty()){
      String issue=WeeklyProject.invalid(p);
      if(issue!=null){toast(issue);return;}
    }
    if(!eventOnly&&mode.isEmpty()&&page==RESEARCH&&weeklyTab==2)return;
    if (page < RESEARCH && !eventOnly && Phones.full(val("phone")).isEmpty()) {
      phoneDialog(index);
      return;
    }
    if (!serviceReady()) return;
    try {
      JSONObject run = OverlayActions.clean(p);
      if(mode.equals("series")){
        run.put(Series.RUN,true);
        run.put("seriesWashApproved",Series.selected(p).contains("g2"));
      }
      boolean firstTeam=mode.matches("winterFirst[A-F]");
      run.put("winterAction",firstTeam?"winterAuto":WinterRun.mode(mode)?mode:"");
      if(firstTeam)run.put("winterFirst",mode.substring(mode.length()-1));
      else run.remove("winterFirst");
      run.put("seasonAction",season?mode:"");
      if(mode.equals("seasonBuy"))run.put("approvedSeason",seasonRevision);
      run.put("tradeAction",trade?extra:"");
      if(mode.equals("marketBuy"))run.put("approvedTrade",tradeDraft==null?"":tradeDraft.toString());
      run.put("growthAction",growing||discover?extra:"");
      run.put("weeklyOnly",weekly);
      run.put("weeklyScan",mode.equals("scan"));
      run.put("favorOnly",favor);
      run.put("researchOnly", page == RESEARCH && weeklyTab==1 && mode.isEmpty() && !eventOnly);
      if(demo&&mode.equals("trialReview"))run.put("reviewTrials",true);
      run.put("demoAction",demo?DemoProject.mode(DemoProject.kind(page),!mode.isEmpty()):"");
      run.put("trialOnly", page == TRIAL && !eventOnly);
      run.put("eventBattle", page == EVENT && !eventOnly && !season);
      run.put("inventoryOnly", inventoryOnly);
      run.put("eventOnly", eventOnly);
      run.put("readGame", eventOnly);
      if (!DailyService.live.startWork(run)) {
        toast("有队列正在执行，请先停止");
        return;
      }
      if (page >= RESEARCH || favor || eventOnly || p.optBoolean("launch", true)) {
        Intent it = getPackageManager().getLaunchIntentForPackage(val("pkg"));
        if (it == null) {
          DailyService.live.stopWork();
          toast("未安装选定的游戏");
          return;
        }
        startActivity(it);
      } else moveTaskToBack(true);
    } catch (Exception e) {
      if (DailyService.live != null) DailyService.live.stopWork();
      toast("启动失败：" + e.getClass().getSimpleName());
    }
  }
}
