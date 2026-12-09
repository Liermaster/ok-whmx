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
  JSONObject looks, p;
  JSONArray accounts, people;
  GameData game;
  long dataStamp;
  String pictureWho = "", pictureSkin = "";
  int index, page, scrollY;
  boolean sorting, wide, split;
  String selectedTask = "stamina";
  LinearLayout body, content, details;
  ScrollView scroll;
  static final String[] NAV = {"日常队列", "账号管理", "执行记录", "自动研学"};
  static final int[] ICON = {R.drawable.ui_queue, R.drawable.ui_person, R.drawable.ui_log, R.drawable.ui_calendar};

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
      pictureWho = saved.getString("pictureWho", "");
      pictureSkin = saved.getString("pictureSkin", "");
      page = saved.getInt("page");
      scrollY = saved.getInt("scroll");
      selectedTask = saved.getString("task", "stamina");
      sorting = saved.getBoolean("sort");
    }
    draw();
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
      redraw();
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
    out.putString("pictureWho", pictureWho);
    out.putString("pictureSkin", pictureSkin);
    out.putInt("page", page);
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
    } else if (page != 0) go(0);
    else super.onBackPressed();
  }

  void go(int n) {
    page = n;
    scrollY = 0;
    sorting = false;
    draw();
  }

  void persist() {
    store.save(accounts, index);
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
    split = c.screenWidthDp >= 940 && page == 0 && !sorting;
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
      rail.setBackgroundColor(0xffe9eeea);
      pad(rail, 12, 16);
      across.addView(rail, lp(154, -1));
      brand(rail);
      space(rail, 26);
      for (int i = 0; i < NAV.length; i++) {
        nav(rail, i, true);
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
    if (split) {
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
    if (page == 0) {
      tasks();
      if (split) taskDetail(details, selectedTask);
      footer();
    } else if (page == 1) accountsPage();
    else if (page == 2) journal();
    else { ResearchProject.draw(this); footer(); }
    if (!wide) {
      divider(shell);
      LinearLayout nav = row(shell);
      nav.setBackgroundColor(white);
      for (int i = 0; i < NAV.length; i++) nav(nav, i, false);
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
    int col = page == n ? green : muted;
    touchable(item, page == n && side ? 0xffd2e5da : 0, 10, false, () -> go(n));
    item.setSelected(page == n);
    item.setContentDescription(NAV[n]);
    item.addView(icon(ICON[n], col), lp(20, 20));
    space(item, side ? 10 : 3);
    TextView label = text(NAV[n], side ? 15 : 12, page == n);
    label.setTextColor(col);
    item.addView(label);
    if (side) owner.addView(item, lp(-1, 46));
    else owner.addView(item, new LinearLayout.LayoutParams(0, dp(52), 1));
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
    liveLine = secondary(page == 3 ? "金银纪行 · 一轮" : "自动签到 + " + enabledCount() + " 项任务", 12);
    note.addView(liveLine);
    stretch(foot, note);
    boolean running = active();
    String label = running ? "停止执行" : page == 3 ? "开始研学" : val("phone").isEmpty() ? "填写手机号" : "开始执行";
    foot.addView(
        action(
            label,
            running ? R.drawable.ui_stop : R.drawable.ui_play,
            true,
            () -> {
              if (active()) {
                DailyService.live.stopWork();
                toast("已请求停止");
              } else if (page == 3) startRun(false, false);
              else if (val("phone").isEmpty()) phoneDialog(index);
              else start();
            }),
        lp(-2, 44));
  }

  void tasks() {
    LinearLayout batch = row(content);
    int count = store.batchProfiles(true).size();
    batch.addView(action("一键多账号日常（" + count + "）", R.drawable.ui_play, true, this::startBatch));
    space(batch, 8);
    batch.addView(action("选择与排序", 0, false, this::batchSettings));
    space(content, 10);
    content.addView(action("检查活动更新", R.drawable.ui_search, false, this::checkEvents));
    String result = GameData.prefs(store).getString("eventReport", "");
    if (!result.isEmpty()) content.addView(secondary(result, 13));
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
    return Arrays.asList("stamina", "field", "recruit", "tea", "inventory").contains(id);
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
        if (character() == null || !GameData.offers(character(), teaName()))
          return val("char") + " · 请核对适配茶叶";
        if (!GameData.hasAnswers(GameData.answers(character(), teaName())))
          return val("char") + " · 品茗资料待补充";
        return val("char") + " · " + teaName() + " · " + teaPortions();
      case "inventory":
        return stockHint();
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
      case "inventory":
        option(card, "选择识别材料", stockHint(), () -> openStock(true));
        divider(card);
        option(card, "查看账号库存", phoneLabel(p), () -> openStock(false));
        break;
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
              select(
                  "邀约器者",
                  names,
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
            teaName().isEmpty() ? "待补充" : teaName(),
            () -> {
              List<String> teas = new ArrayList<>();
              JSONArray a = character() == null ? null : character().optJSONArray("teas");
              if (a == null || a.length() == 0) {
                toast("该器者的茶叶资料待补充");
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
        option(card, "导入小人图", val("char"), () -> pickPicture(val("char")));
        divider(card);
        option(card, "品茗话题与选项", val("char"), this::showAnswers);
        divider(card);
        option(card, "本账号好感度", favorLabel(), this::editFavor);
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
    return value.isEmpty() ? "未记录" : value;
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
  static final int IMPORT_PICTURE = 144;

  void newTeaNote() {
    LinearLayout box = column();
    pad(box, 18, 10);
    EditText who = new EditText(this), topics = new EditText(this), branches = new EditText(this);
    who.setSingleLine();
    who.setHint("器者名");
    box.addView(who);
    box.addView(text("相知话题", 15, true));
    topics.setHint("每行一个正确话题");
    box.addView(topics);
    box.addView(text("契合对话", 15, true));
    branches.setHint("每行一组：题目 → 正确回答");
    box.addView(branches);
    box.addView(text("适配茶", 15, true));
    Spinner leaves = new Spinner(this);
    ArrayList<String> options = new ArrayList<>();
    options.add("自动匹配已有资料");
    TreeSet<String> known = new TreeSet<>();
    for (int i = 0; i < people.length(); i++) {
      JSONArray ts = people.optJSONObject(i).optJSONArray("teas");
      for (int j = 0; ts != null && j < ts.length(); j++) known.add(ts.optString(j));
    }
    options.addAll(known);
    leaves.setAdapter(
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options));
    box.addView(leaves);
    who.setOnFocusChangeListener(
        (v, focused) -> {
          if (focused || topics.length() > 0 || branches.length() > 0) return;
          try {
            JSONObject saved =
                Discovery.layer(store, "teaNotes").optJSONObject(who.getText().toString().trim());
            if (saved == null) return;
            topics.setText(GameData.join(saved.getJSONArray("topics"), "\n"));
            JSONArray pairs = saved.getJSONArray("branches");
            ArrayList<String> lines = new ArrayList<>();
            for (int j = 0; j < pairs.length(); j++)
              lines.add(GameData.join(pairs.getJSONArray(j), " → "));
            branches.setText(String.join("\n", lines));
            leaves.setSelection(Math.max(0, options.indexOf(saved.optString("leaf"))));
          } catch (JSONException e) {
            toast("读取已保存选项失败");
          }
        });
    box.addView(secondary("适配茶可以稍后补。找到茶叶后即可用于自动喝茶。", 13));
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("补录新器者")
            .setView(scrolling(box))
            .setPositiveButton("保存并选小人图", null)
            .setNeutralButton("只保存选项", null)
            .setNegativeButton("取消", null)
            .create();
    dialog.setOnShowListener(
        v -> {
          for (int id : new int[] {-1, -3})
            dialog
                .getButton(id)
                .setOnClickListener(
                    button -> {
                      String n = who.getText().toString().trim();
                      try {
                        JSONObject note =
                            TeaNote.create(
                                n,
                                topics.getText().toString(),
                                branches.getText().toString(),
                                leaves.getSelectedItemPosition() == 0
                                    ? ""
                                    : leaves.getSelectedItem().toString());
                        JSONObject saved = Discovery.layer(store, "teaNotes");
                        saved.put(n, note);
                        if (!GameData.prefs(store)
                            .edit()
                            .putString("teaNotes", saved.toString())
                            .putLong("changed", System.currentTimeMillis())
                            .commit()) throw new Exception("保存失败");
                        loadGameData();
                        redraw();
                        dialog.dismiss();
                        toast("已保存 " + n + " 的品茗选项");
                        if (note.optString("leaf").isEmpty()) {
                          for (int j = 0; j < people.length(); j++) {
                            JSONObject person = people.optJSONObject(j);
                            if (n.equals(person.optString("name"))
                                && person.getJSONArray("teas").length() == 0) {
                              PublicUpdates.check(this, true, null);
                              break;
                            }
                          }
                        }
                        if (id == -1) pickPicture(n);
                      } catch (Exception e) {
                        toast(e.getMessage());
                      }
                    });
        });
    dialog.show();
  }

  void pickPicture(String initial) {
    LinearLayout box = column();
    pad(box, 20, 8);
    EditText who = new EditText(this), skin = new EditText(this);
    who.setSingleLine();
    skin.setSingleLine();
    who.setHint("器者名");
    who.setText(initial);
    who.setContentDescription("绑定器者名");
    skin.setHint("衣装名");
    skin.setText("基础外观");
    skin.setSelectAllOnFocus(true);
    skin.setContentDescription("绑定衣装名");
    box.addView(text("器者", 15, true));
    box.addView(who);
    box.addView(text("衣装", 15, true));
    box.addView(skin);
    box.addView(secondary("选择单个小人的透明图，或裁到人物边缘的截图。", 13));
    AlertDialog d =
        new AlertDialog.Builder(this)
            .setTitle("导入小人图")
            .setView(box)
            .setPositiveButton("选择图片", null)
            .setNegativeButton("取消", null)
            .create();
    d.setOnShowListener(
        v ->
            d.getButton(-1)
                .setOnClickListener(
                    b -> {
                      String n = who.getText().toString().trim(),
                          s = skin.getText().toString().trim();
                      if (!PublicUpdates.name(n)) {
                        who.setError("请填写完整器者名");
                        return;
                      }
                      if (s.isEmpty() || s.length() > 50) {
                        skin.setError("请填写衣装名");
                        return;
                      }
                      pictureWho = n;
                      pictureSkin = s;
                      d.dismiss();
                      startActivityForResult(
                          new Intent(Intent.ACTION_OPEN_DOCUMENT)
                              .addCategory(Intent.CATEGORY_OPENABLE)
                              .setType("image/*"),
                          IMPORT_PICTURE);
                    }));
    d.show();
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
      for (int i = 1; i <= 2; i++) {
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
    if (request == IMPORT_PICTURE) {
      if (result == RESULT_OK && data != null && data.getData() != null && !pictureWho.isEmpty()) {
        String n = pictureWho, skin = pictureSkin;
        android.net.Uri uri = data.getData();
        new Thread(
                () -> {
                  try {
                    RoomPictures.add(store, n, skin, uri);
                    runOnUiThread(
                        () -> {
                          if (!isDestroyed()) {
                            loadGameData();
                            redraw();
                            toast("已保存 " + n + " · " + skin);
                          }
                        });
                  } catch (Exception e) {
                    runOnUiThread(() -> toast("图片导入失败 · " + e.getMessage()));
                  }
                },
                "RoomPictureImport")
            .start();
      }
      pictureWho = pictureSkin = "";
      return;
    }
    if (request == IMPORT_DATA) {
      if (result == RESULT_OK && data != null && data.getData() != null) applyPack(data.getData());
      return;
    }
    if (request == 142) {
      if (result == RESULT_OK && data != null) {
        startForegroundService(
            new Intent(this, FastCapture.class)
                .putExtra("game", val("pkg"))
                .putExtra("grant", data));
        handler.postDelayed(this::redraw, 500);
      }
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
        .setPositiveButton("管理账号", (d, i) -> go(1))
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
    if (order.isEmpty()) { go(1); toast("请先添加游戏手机号"); return; }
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

  void accountsPage() {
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
    heading(content, "当前账号的材料");
    option(card(content), "材料库存", stockHint(), () -> openStock(false));
    heading(content, "游戏资料");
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
    option(dataCard, "检查活动更新", "打开游戏，核对活动、关卡和掉落", this::checkEvents);
    divider(dataCard);
    option(dataCard, "补录新器者", "填写品茗选项、添加 Q 版图", this::newTeaNote);
    divider(dataCard);
    option(dataCard, "导入小人图", "按器者和衣装保存", () -> pickPicture(""));
    divider(dataCard);
    option(
        dataCard,
        "活动与器者",
        people.length() + " 位器者 · " + game.stages.length() + " 个可选关卡",
        this::showGameData);
    divider(dataCard);
    option(dataCard, "导入资料包", "更新限时活动、掉落和品茗选项", this::pickPack);
    heading(content, "当前账号的启动设置");
    LinearLayout config = card(content);
    option(
        config,
        "抓猫高速取帧",
        FastCapture.live == null ? "开启后在系统窗口选择游戏" : "已开启 · 点此结束共享",
        () -> {
          if (FastCapture.live != null) {
            stopService(new Intent(this, FastCapture.class));
            handler.postDelayed(this::redraw, 250);
          } else {
            android.media.projection.MediaProjectionManager m =
                getSystemService(android.media.projection.MediaProjectionManager.class);
            startActivityForResult(m.createScreenCaptureIntent(), 142);
          }
        });
    divider(config);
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
    content.addView(secondary("最近执行的记录", 14));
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
                    110, Math.min(360, getResources().getConfiguration().screenHeightDp - 235)))));
    List<Integer> ids = new ArrayList<>();
    ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
    list.setAdapter(adapter);
    Runnable refresh =
        () -> {
          ids.clear();
          adapter.clear();
          String k = search.getText().toString().trim();
          for (int i = 0; i < labels.size(); i++)
            if (labels.get(i).contains(k)) {
              ids.add(i);
              adapter.add(labels.get(i));
            }
          adapter.notifyDataSetChanged();
        };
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

  void start(boolean inventoryOnly) {
    startRun(inventoryOnly, false);
  }

  boolean serviceReady() {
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
    if (page != 3 && !eventOnly && Phones.full(val("phone")).isEmpty()) {
      phoneDialog(index);
      return;
    }
    if (!serviceReady()) return;
    try {
      JSONObject run = new JSONObject(p.toString());
      run.put("researchOnly", page == 3);
      run.put("inventoryOnly", inventoryOnly);
      run.put("eventOnly", eventOnly);
      run.put("readGame", eventOnly);
      if (!DailyService.live.startWork(run)) {
        toast("有队列正在执行，请先停止");
        return;
      }
      if (page == 3 || eventOnly || p.optBoolean("launch", true)) {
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
