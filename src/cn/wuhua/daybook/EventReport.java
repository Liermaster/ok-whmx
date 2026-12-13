package cn.wuhua.daybook;

import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import static cn.wuhua.daybook.DashboardUi.*;

/** Read-only view of the active account's scan. Legacy drop-only reports have no clear status. */
final class EventReport {
  static final String TITLE = EventBoard.EVENT + " · " + EventBoard.MAP;
  static final Pattern LEGACY = Pattern.compile("^(.+?)\\s*　体力\\s+(\\d+)$");
  static final class Entry {
    final String name, tab;
    final int cost;
    final boolean quick, passed, verified;
    String fixed = "", random = "";

    Entry(String name, String tab, int cost, boolean quick, boolean passed, boolean verified) {
      this.name = name;
      this.tab = tab;
      this.cost = cost;
      this.quick = quick;
      this.passed = passed;
      this.verified = verified;
    }

    void readDrops(String raw) {
      for (String row : raw.split("\n")) {
        String line = row.trim();
        if (line.startsWith("固定掉落")) fixed = clean(line.substring(4));
        if (line.startsWith("随机掉落")) random = clean(line.substring(4));
      }
    }

    static String clean(String text) {
      String s = text.replace('　', ' ').trim();
      return s.equals("无") || s.equals("—") ? "" : s;
    }

    boolean matches(String group, String status, String query) {
      if (!group.isEmpty() && !group.equals(tab)) return false;
      if ("可速通".equals(status) && !quick || "已通过".equals(status) && !passed
          || "未确认通过".equals(status) && passed || "仅战斗".equals(status) && quick) return false;
      return query.isEmpty() || StageCatalog.key(name + " " + fixed + " " + random).contains(query);
    }
  }

  final List<Entry> entries = new ArrayList<>();
  final Map<String,Integer> groups = new LinkedHashMap<>();
  final Main m;
  final PickerUi dialog;
  final LinearLayout tabs, list, statusBox;
  final ScrollView scroll;
  final TextView result;
  final boolean verified;
  EditText search;
  String tab = "", status = "", needle = "";
  int columns = 1;

  static boolean isBoard(String stored) {
    // 1.8.1 also saved a one-line count summary before the report title.
    return stored.startsWith(TITLE) || stored.contains("\n" + TITLE + "\n");
  }

  static List<Entry> rows(EventHistory history) {
    List<Entry> entries = new ArrayList<>();
    JSONArray rows = history.board.optJSONArray("rows");
    if (rows == null) return entries;
    for (int i = 0; i < rows.length(); i++) {
      JSONObject row = rows.optJSONObject(i);
      if (row == null || row.optString("name").isEmpty()) continue;
      String name = row.optString("name");
      Entry e = new Entry(name, row.optString("tab"), row.optInt("cost", -1),
          row.optBoolean("repeatable"), history.passed(name), true);
      e.readDrops(row.optString("drops"));
      entries.add(e);
    }
    return entries;
  }

  static List<Entry> oldRows(String stored) {
    List<Entry> entries = new ArrayList<>();
    Entry entry = null;
    for (String line : stored.split("\n")) {
      Matcher match = LEGACY.matcher(line.trim());
      if (match.matches()) {
        String name = match.group(1);
        int pos = name.indexOf('·');
        int cost;
        try { cost = Integer.parseInt(match.group(2)); }
        catch (NumberFormatException ignored) { cost = -1; }
        entry = new Entry(name, pos > 0 ? name.substring(0, pos) : "", cost, false, false, false);
        entries.add(entry);
      } else if (entry != null) entry.readDrops(line);
    }
    return entries;
  }

  static void open(Main m, EventHistory history, String legacy) {
    List<Entry> items = history != null ? rows(history) : oldRows(legacy);
    if (items.isEmpty()) { m.toast("还没有关卡记录，请先检查活动更新"); return; }
    String title = history == null ? legacy.split("\n", 2)[0] : TITLE;
    new EventReport(m, title, items, history != null).dialog.show();
  }

  EventReport(Main m, String title, List<Entry> items, boolean verified) {
    this.m = m;
    this.verified = verified;
    entries.addAll(items);
    int quick = 0, passed = 0;
    for (Entry entry : entries) {
      if (!entry.tab.isEmpty()) groups.put(entry.tab, groups.getOrDefault(entry.tab, 0) + 1);
      if (entry.quick) quick++;
      if (entry.passed) passed++;
    }
    dialog = new PickerUi(m, title, 856, 680);
    LinearLayout top = m.column();
    m.pad(top, 14, 0);
    dialog.root.addView(top);
    LinearLayout overview = pair(top, 540, 9, 9, 0.97f, 1.03f);
    LinearLayout stats = m.row(overview);
    stat(stats, entries.size(), verified ? "战斗关" : "关卡", canvas, ink);
    if (verified) {
      stat(stats, quick, "可速通", 0xffeeebf6, 0xff564983);
      stat(stats, passed, "已通过", soft, green);
    } else {
      m.space(stats, 12);
      m.stretch(stats, m.secondary("历史掉落记录", 13));
    }
    LinearLayout controls = m.row(overview);
    LinearLayout input = m.column();
    m.stretch(controls, input);
    search = PickerUi.search(m, input, "搜索关卡或掉落", "", value -> {
      needle = StageCatalog.key(value);
      render();
    });
    statusBox = new LinearLayout(m);
    if (verified) {
      m.space(controls, 6);
      controls.addView(statusBox, m.lp(112,-2));
      statusMenu();
    }
    HorizontalScrollView scroller = new HorizontalScrollView(m);
    scroller.setHorizontalScrollBarEnabled(false);
    scroller.setFillViewport(true);
    m.space(top, 4);
    LinearLayout navigation = pair(top, 540, 16, 0, 1.85f, 1);
    navigation.addView(scroller);
    tabs = new LinearLayout(m);
    scroller.addView(tabs);
    m.pad(tabs, 0, 7);
    if (groups.size() < 2) scroller.setVisibility(View.GONE);
    LinearLayout caption = m.row(navigation);
    m.divider(dialog.root);
    result = m.secondary("", 13);
    m.stretch(caption, result);
    list = m.column();
    m.pad(list, 12, 0);
    scroll = m.scrolling(list);
    scroll.setBackgroundColor(canvas);
    scroll.setVerticalScrollBarEnabled(true);
    dialog.root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    caption.addView(PickerUi.link(m, "重置", () -> {
      tab = status = "";
      search.setText("");
      if (verified) statusMenu();
      render();
    }));
    scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
      int n = r - l >= m.dp(680) * m.getResources().getConfiguration().fontScale ? 2 : 1;
      if (columns != n) { columns = n; scroll.post(this::render); }
    });
    render();
  }

  // Put the two control groups side by side only if both retain usable touch targets.
  LinearLayout pair(LinearLayout parent, int threshold, int gap, int verticalGap, float first, float second) {
    LinearLayout pair = new LinearLayout(m) {
      @Override protected void onMeasure(int w, int h) {
        boolean stack = MeasureSpec.getSize(w) < m.dp(threshold) * getResources().getConfiguration().fontScale
            || getChildAt(0).getVisibility() == GONE;
        int orientation = stack ? VERTICAL : HORIZONTAL;
        if (getOrientation() != orientation) setOrientation(orientation);
        for (int i = 0; i < 2; i++) {
          LayoutParams params = (LayoutParams) getChildAt(i).getLayoutParams();
          params.width = stack ? -1 : 0;
          params.height = -2;
          params.weight = stack ? 0 : i == 0 ? first : second;
          params.leftMargin = i == 1 && !stack ? m.dp(gap) : 0;
          params.topMargin = i == 1 && stack ? m.dp(verticalGap) : 0;
        }
        super.onMeasure(w, h);
      }
    };
    pair.setGravity(Gravity.CENTER_VERTICAL);
    parent.addView(pair, m.lp(-1, -2));
    return pair;
  }

  void stat(LinearLayout parent, int n, String title, int bg, int color) {
    if (parent.getChildCount() > 0) m.space(parent, 6);
    TextView t = m.text(n + "  " + title, 14, true);
    t.setGravity(Gravity.CENTER);
    m.pad(t, 3, 8);
    t.setTextColor(color);
    t.setBackground(m.shape(bg, 9, false));
    m.stretch(parent, t);
  }

  void statusMenu() {
    statusBox.removeAllViews();
    Map<String,String> options = new LinkedHashMap<>();
    for (String s : new String[]{"可速通","仅战斗","已通过","未确认通过"}) options.put(s,s);
    PickerUi.facet(m, statusBox, "状态", status, options, value -> {
      status = value;
      statusMenu();
      render();
    });
  }
  void group(String label, int size) {
    boolean active = tab.equals(label);
    TextView t = m.text((label.isEmpty() ? "全部" : label) + " " + size, 14, true);
    t.setGravity(Gravity.CENTER);
    t.setSingleLine();
    m.pad(t, 8, 0);
    t.setSelected(active);
    t.setTextColor(active ? white : muted);
    m.touchable(t, active ? green : white, 9, false, () -> {
      tab = label;
      PickerUi.hideKeyboard(search);
      render();
    });
    tabs.addView(t, new LinearLayout.LayoutParams(-2, m.dp(38), 1));
  }

  void render() {
    tabs.removeAllViews();
    group("", entries.size());
    for (Map.Entry<String,Integer> g : groups.entrySet()) group(g.getKey(), g.getValue());
    list.removeAllViews();
    int count = 0;
    LinearLayout row = null;
    for (Entry entry : entries) {
      if (!entry.matches(tab, status, needle)) continue;
      if (count % columns == 0) {
        row = m.row(list);
        row.setGravity(Gravity.TOP);
      }
      else m.space(row, 10);
      m.stretch(row, tile(entry));
      if (++count % columns == 0) m.space(list, 10);
    }
    if (count == 0) {
      TextView hint = m.secondary("没有匹配的关卡，试试切换分区或重置筛选", 15);
      hint.setGravity(Gravity.CENTER);
      m.pad(hint, 14, 24);
      list.addView(hint);
    } else if (count % columns != 0) {
      m.space(row, 10);
      m.stretch(row, new Space(m));
      m.space(list, 10);
    }
    result.setText((tab.isEmpty() ? "全部分区" : tab) + "  ·  " + count + " 关");
    scroll.scrollTo(0, 0);
  }

  LinearLayout tile(Entry e) {
    LinearLayout card = m.column();
    card.setBackground(m.shape(white, 12, true));
    m.pad(card, 13, 11);
    LinearLayout header = m.row(card);
    m.stretch(header, m.text(e.name, 17, true));
    if (e.cost >= 0) header.addView(m.secondary(e.cost + " 活力", 13));
    if (e.verified) {
      m.space(card, 6);
      LinearLayout badges = m.row(card);
      badges.addView(e.passed ? PickerUi.tag(m, "已通过", green, soft)
          : PickerUi.tag(m, "未确认通过", muted, canvas));
      m.space(badges, 6);
      badges.addView(e.quick ? PickerUi.tag(m, "可速通", 0xff564983, 0xffeeebf6)
          : PickerUi.tag(m, "仅战斗", muted, canvas));
    }
    if (!e.fixed.isEmpty() || !e.random.isEmpty()) {
      m.space(card, 10);
      m.divider(card);
      drops(card, 0, e.fixed);
      drops(card, 1, e.random);
    } else if (e.quick || !e.verified) {
      m.space(card, 9);
      card.addView(m.secondary("暂无已核对的掉落", 13));
    }
    return card;
  }

  void drops(LinearLayout parent, int kind, String items) {
    if (items.isEmpty()) return;
    m.space(parent, 7);
    LinearLayout r = m.row(parent);
    r.setGravity(Gravity.TOP);
    r.addView(PickerUi.tag(m, StageCatalog.SHORT[kind], StageDrops.ACCENT[kind], StageDrops.TINT[kind]));
    m.space(r, 8);
    TextView value = m.text(items, 14, false);
    value.setLineSpacing(m.dp(3), 1);
    m.pad(value, 0, 2);
    m.stretch(r, value);
  }
}
