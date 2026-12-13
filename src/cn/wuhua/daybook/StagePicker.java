package cn.wuhua.daybook;

import android.app.*;
import android.content.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public final class StagePicker extends DashboardUi {
  static final String[] SCOPES = {"全部", "常驻", "活动限时"};
  StageCatalog catalog;
  GameData data;
  int savedStage, current, filter, firstRow, offset;
  boolean byMaterial, showDetail, wide, compactBar;
  String needle = "", material = null;
  LinearLayout shell, master, detail, empty;
  ListView list;
  TextView resultCount;
  final ArrayList<Object> rows = new ArrayList<>();
  List<StageCatalog.Stage> matches = Collections.emptyList();
  View[] filters = new View[3];
  final StageCatalog.Filter extra = new StageCatalog.Filter();
  LinearLayout facets;
  Rows adapter;
  final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
  final Runnable refreshSchedule = this::refreshSchedule;

  void refreshSchedule() {
    String previous = GameData.key(data.stages.optJSONArray(current));
    try {
      data = new GameData(new Store(this));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    catalog = new StageCatalog(data.stages);
    savedStage = data.index(getIntent().getStringExtra(GameData.KEY));
    current = data.index(previous);
    if (current < 0) {
      current = Math.max(0, savedStage);
      showDetail = false;
    }
    layout();
    schedule();
  }

  void schedule() {
    handler.removeCallbacks(refreshSchedule);
    if (data.nextChange != Long.MAX_VALUE)
      handler.postDelayed(
          refreshSchedule, Math.max(1, data.nextChange - System.currentTimeMillis()));
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (System.currentTimeMillis() >= data.nextChange) refreshSchedule();
    else schedule();
  }

  @Override
  protected void onPause() {
    handler.removeCallbacks(refreshSchedule);
    super.onPause();
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    try {
      data = new GameData(new Store(this));
      catalog = new StageCatalog(data.stages);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    String selected = getIntent().getStringExtra(GameData.KEY);
    savedStage = data.index(selected);
    current = Math.max(0, savedStage);
    if (state != null) {
      int restored = data.index(state.getString(GameData.KEY));
      if (restored >= 0) current = restored;
      filter = state.getInt("filter");
      extra.category = state.getString("category", "");
      extra.kind = state.getString("kind", "");
      extra.cost = state.getString("cost", "");
      extra.path = state.getString("path", "");
      byMaterial = state.getBoolean("mode");
      showDetail = state.getBoolean("detail");
      needle = state.getString("query", "");
      material = state.getString("material");
      firstRow = state.getInt("row");
      offset = state.getInt("offset");
    }
    layout();
    if (state == null && list != null)
      for (int i = 0; i < rows.size(); i++) {
        Object value = rows.get(i);
        if (value instanceof StageCatalog.Stage && ((StageCatalog.Stage) value).id == savedStage) {
          list.setSelection(i > 0 && rows.get(i - 1) instanceof String ? i - 1 : i);
          break;
        }
      }
  }

  void rememberScroll() {
    if (list != null && list.getChildCount() > 0) {
      firstRow = list.getFirstVisiblePosition();
      offset = list.getChildAt(0).getTop();
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    rememberScroll();
    b.putString(GameData.KEY, GameData.key(data.stages.optJSONArray(current)));
    b.putInt("filter", filter);
    b.putString("category", extra.category);
    b.putString("kind", extra.kind);
    b.putString("cost", extra.cost);
    b.putString("path", extra.path);
    b.putBoolean("mode", byMaterial);
    b.putBoolean("detail", showDetail);
    b.putString("query", needle);
    b.putString("material", material);
    b.putInt("row", firstRow);
    b.putInt("offset", offset);
  }

  void keyboardOff() {
    View v = getCurrentFocus();
    if (v != null) {
      ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
          .hideSoftInputFromWindow(v.getWindowToken(), 0);
      v.clearFocus();
    }
  }

  @Override
  public void onBackPressed() {
    if (showDetail && !split()) {
      showDetail = false;
      layout();
      return;
    }
    if (material != null) {
      material = null;
      showDetail = false;
      firstRow = offset = 0;
      layout();
      return;
    }
    super.onBackPressed();
  }

  boolean split() {
    return wide && (!byMaterial || material != null);
  }

  void layout() {
    int width = getResources().getConfiguration().screenWidthDp;
    wide = width >= 730;
    compactBar = getResources().getConfiguration().screenHeightDp < 460 && width >= 510;
    shell = column();
    shell.setFocusableInTouchMode(true);
    shell.setBackgroundColor(canvas);
    setContentView(shell);
    WindowInsetsController controller = getWindow().getInsetsController();
    if (controller != null)
      controller.setSystemBarsAppearance(
          WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
              | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
          WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
              | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
    shell.setOnApplyWindowInsetsListener(
        (v, ins) -> {
          android.graphics.Insets b =
              ins.getInsets(
                  WindowInsets.Type.systemBars()
                      | WindowInsets.Type.displayCutout()
                      | WindowInsets.Type.ime());
          v.setPadding(b.left, b.top, b.right, b.bottom);
          return ins;
        });
    boolean compactDetail = showDetail && !split();
    LinearLayout top = row(shell);
    pad(top, 12, 6);
    top.setBackgroundColor(white);
    ImageView back = icon(R.drawable.ui_chevron, green);
    back.setRotation(180);
    pad(back, 12, 12);
    back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    back.setContentDescription("返回");
    touchable(back, white, 10, false, this::onBackPressed);
    top.addView(back, lp(44, 44));
    space(top, 6);
    stretch(top, text(compactDetail ? "关卡详情" : "选择刷取目标", 22, true));
    if (compactBar && !compactDetail && material == null) {
      LinearLayout tabs = modes();
      top.addView(tabs, lp(224, -2));
    }
    divider(shell);
    LinearLayout panes = new LinearLayout(this);
    shell.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
    list = null;
    master = null;
    detail = null;
    if (!compactDetail) {
      master = column();
      panes.addView(master, new LinearLayout.LayoutParams(0, -1, 1));
      controls();
    }
    if (compactDetail || split()) {
      if (split()) {
        View rule = new View(this);
        rule.setBackgroundColor(line);
        panes.addView(rule, new LinearLayout.LayoutParams(1, -1));
      }
      detail = column();
      detail.setBackgroundColor(white);
      panes.addView(detail, new LinearLayout.LayoutParams(0, -1, split() ? 1.05f : 1));
    }
    if (!compactDetail) {
      refresh(false);
      if (list != null) list.setSelectionFromTop(firstRow, offset);
    } else showStage();
  }

  LinearLayout modes() {
    LinearLayout tabs = new LinearLayout(this);
    tabs.setBackground(shape(0xffeaf0ed, 11, false));
    pad(tabs, 3, 3);
    modeButton(tabs, false, "找关卡");
    modeButton(tabs, true, "找材料");
    return tabs;
  }

  void controls() {
    LinearLayout panel = column();
    pad(panel, 12, 7);
    panel.setBackgroundColor(white);
    master.addView(panel);
    boolean oneLine = compactBar && !split() && material == null
        && getResources().getConfiguration().screenWidthDp >= 560;
    LinearLayout toolbar = oneLine ? row(panel) : panel;
    if (material == null) {
      if (!compactBar) {
        panel.addView(modes(), lp(-1, -2));
        space(panel, 8);
      }
      LinearLayout input = column();
      if (oneLine) stretch(toolbar, input);
      else panel.addView(input);
      PickerUi.search(this, input, byMaterial ? "搜索材料名称" : "搜索关卡、章节或材料", needle,
          value -> {
            needle = value;
            firstRow = offset = 0;
            refresh(true);
          });
    } else {
      LinearLayout heading = row(panel);
      picture(heading,material,35);
      stretch(heading, text(new StageCatalog.Drop(material, 0).label, 21, true));
      heading.addView(
          action(
              "更换材料",
              0,
              false,
              () -> {
                keyboardOff();
                material = null;
                showDetail = false;
                firstRow = offset = 0;
                layout();
              }));
    }
    space(toolbar, oneLine ? 8 : 2);
    LinearLayout strip = new LinearLayout(this);
    strip.setGravity(Gravity.CENTER_VERTICAL);
    toolbar.addView(strip, lp(oneLine ? -2 : -1, -2));
    for (int i = 0; i < SCOPES.length; i++) {
      TextView tab = text(SCOPES[i], 14, true);
      tab.setGravity(Gravity.CENTER);
      tab.setMinimumHeight(dp(38));
      pad(tab, 9, 0);
      strip.addView(tab);
      space(strip, 5);
      filters[i] = tab;
    }
    if (!oneLine) stretch(strip, new Space(this));
    strip.addView(PickerUi.link(this, "重置", this::reset));
    if (oneLine) space(panel, 4);
    facets = row(panel);
    showFilters();
    divider(master);
    LinearLayout caption = row(master);
    pad(caption, 17, 8);
    resultCount = secondary("", 13);
    caption.addView(resultCount);
    list = new ListView(this);
    list.setDivider(null);
    list.setCacheColorHint(0);
    list.setPadding(dp(14), 0, dp(14), dp(10));
    list.setClipToPadding(false);
    list.setChoiceMode(ListView.CHOICE_MODE_NONE);
    list.setSelector(new android.graphics.drawable.ColorDrawable(0x10176650));
    adapter = new Rows();
    list.setAdapter(adapter);
    master.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    list.setOnItemClickListener(
        (p, v, pos, id) -> {
          Object row = rows.get(pos);
          keyboardOff();
          if (row instanceof StageCatalog.Material) {
            material = ((StageCatalog.Material) row).item.name;
            firstRow = offset = 0;
            showDetail = false;
            layout();
          } else if (row instanceof StageCatalog.Stage) {
            rememberScroll();
            current = ((StageCatalog.Stage) row).id;
            if (split()) {
              adapter.notifyDataSetChanged();
              showStage();
            } else {
              showDetail = true;
              layout();
            }
          }
        });
    empty = column();
    pad(empty, 20, 20);
    empty.addView(text("没有匹配结果", 18, true));
    space(empty, 12);
    empty.addView(action("重置筛选", 0, false, this::reset), lp(-2, 44));
    master.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
  }

  void reset() {
    keyboardOff();
    filter = firstRow = offset = 0;
    extra.clear();
    needle = "";
    material = null;
    showDetail = false;
    layout();
  }

  void applyFilters() {
    firstRow = offset = 0;
    showFilters();
    refresh(true);
  }

  void showFilters() {
    facets.removeAllViews();
    Map<String,String> paths = new LinkedHashMap<>(), costs = new LinkedHashMap<>(),
        kinds = new LinkedHashMap<>(), categories = new LinkedHashMap<>();
    Set<Integer> prices = new TreeSet<>();
    for (StageCatalog.Stage s : catalog.stages) {
      if (!s.inScope(filter)) continue;
      paths.put(s.path, s.section());
      prices.add(s.cost);
      for (StageCatalog.Drop d : s.drops) {
        String kind = StageCatalog.SHORT[d.kind];
        kinds.put(kind, kind);
        categories.put(d.category(), d.category());
      }
    }
    for (int price : prices) costs.put(String.valueOf(price), String.valueOf(price));
    if (!paths.containsKey(extra.path)) extra.path = "";
    if (!costs.containsKey(extra.cost)) extra.cost = "";
    if (!kinds.containsKey(extra.kind)) extra.kind = "";
    if (!categories.containsKey(extra.category)) extra.category = "";
    PickerUi.facet(this, facets, "章节", extra.path, paths, value -> { extra.path = value; applyFilters(); });
    PickerUi.facet(this, facets, "活力", extra.cost, costs, value -> { extra.cost = value; applyFilters(); });
    PickerUi.facet(this, facets, "掉落", extra.kind, kinds, value -> { extra.kind = value; applyFilters(); });
    if (material == null)
      PickerUi.facet(this, facets, "材料分类", extra.category, categories,
          value -> { extra.category = value; applyFilters(); });
  }

  void modeButton(LinearLayout tabs, boolean mode, String title) {
    TextView tab = text(title, 16, true);
    boolean active = byMaterial == mode;
    tab.setTextColor(active ? brand : muted);
    tab.setGravity(Gravity.CENTER);
    tab.setSelected(active);
    tab.setContentDescription(title);
    touchable(
        tab,
        active ? white : 0,
        9,
        false,
        () -> {
          if (byMaterial != mode) {
            keyboardOff();
            byMaterial = mode;
            needle = "";
            material = null;
            firstRow = offset = 0;
            showDetail = false;
            layout();
          }
        });
    tabs.addView(tab, new LinearLayout.LayoutParams(0, dp(37), 1));
  }

  void refresh(boolean top) {
    if (list == null) return;
    for (int i = 0; i < filters.length; i++) {
      TextView t = (TextView) filters[i];
      final int choice = i;
      boolean selected = i == filter;
      t.setTextColor(selected ? white : muted);
      t.setSelected(selected);
      touchable(
          t,
          selected ? green : 0,
          8,
          false,
          () -> {
            filter = choice;
            showFilters();
            firstRow = offset = 0;
            refresh(true);
          });
    }
    rows.clear();
    if (byMaterial && material == null) {
      List<StageCatalog.Material> m = catalog.materials(filter, needle, extra);
      rows.addAll(m);
      matches = Collections.emptyList();
      resultCount.setText(m.size() + " 种材料");
    } else {
      matches = catalog.find(filter, needle, material, extra);
      String previous = "";
      boolean found = false;
      for (StageCatalog.Stage s : matches) {
        if (s.id == current) found = true;
        String group = s.place() + "\n" + s.scope;
        if (!group.equals(previous)) {
          rows.add(group);
          previous = group;
        }
        rows.add(s);
      }
      if (!found && !matches.isEmpty()) current = matches.get(0).id;
      resultCount.setText(
          material != null ? "掉落此材料的关卡 · " + matches.size() + " 关" : matches.size() + " 个关卡");
    }
    adapter.notifyDataSetChanged();
    list.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
    empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    if (top && !rows.isEmpty()) list.setSelection(0);
    if (detail != null) showStage();
  }

  TextView badge(String label, int color, int background) {
    TextView t = text(label, 12, true);
    t.setTextColor(color);
    pad(t, 8, 4);
    t.setBackground(shape(background, 7, false));
    return t;
  }

  TextView scopeBadge(String scope) {
    return scope.startsWith("常驻")
        ? badge(scope, green, soft)
        : badge(scope, 0xff80501c, 0xfffbefd8);
  }

  void showStage() {
    detail.removeAllViews();
    if (split() && matches.isEmpty()) {
      TextView hint = secondary("调整筛选条件后，在这里查看关卡详情", 15);
      hint.setGravity(Gravity.CENTER);
      detail.addView(hint, lp(-1,-1));
      return;
    }
    StageCatalog.Stage s = catalog.stages.get(current);
    LinearLayout panel = column();
    pad(panel, wide ? 20 : 16, 14);
    ScrollView scroll = scrolling(panel);
    detail.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout meta = row(panel);
    stretch(meta, text(s.name, 25, true));
    space(meta, 6);
    meta.addView(scopeBadge(s.scope));
    space(panel, 6);
    panel.addView(secondary(s.place(), 14));
    space(panel, 7);
    TextView cost =
        text("每次消耗  " + s.cost + " 活力" + (s.id == savedStage ? "　·　当前设置" : ""), 15, true);
    panel.addView(cost);
    space(panel, 13);
    StageDrops.render(this, panel, s, material);
    divider(detail);
    LinearLayout foot = row(detail);
    pad(foot, 16, 8);
    LinearLayout choose =
        action(
            "使用此关卡",
            R.drawable.ui_check,
            true,
            () -> {
              setResult(
                  RESULT_OK,
                  new Intent()
                      .putExtra(GameData.KEY, GameData.key(data.stages.optJSONArray(current))));
              finish();
            });
    foot.addView(choose, lp(-1, 46));
  }

  class Rows extends BaseAdapter {
    public int getCount() {
      return rows.size();
    }

    public Object getItem(int i) {
      return rows.get(i);
    }

    public long getItemId(int i) {
      return i;
    }

    public boolean areAllItemsEnabled() {
      return false;
    }

    public boolean isEnabled(int i) {
      return !(rows.get(i) instanceof String);
    }

    public View getView(int i, View old, ViewGroup parent) {
      Object value = rows.get(i);
      LinearLayout wrap = column();
      if (value instanceof String) {
        String[] pair = ((String) value).split("\n");
        LinearLayout h = row(wrap);
        pad(h, 1, 7);
        stretch(h, text(pair[0], 14, true));
        h.addView(scopeBadge(pair[1]));
        return wrap;
      }
      boolean viewed =
          value instanceof StageCatalog.Stage
              && ((StageCatalog.Stage) value).id == current
              && split();
      LinearLayout tile = column();
      tile.setBackground(shape(viewed ? 0xffe6f3eb : white, 11, true));
      pad(tile, 13, 10);
      wrap.addView(tile);
      space(wrap, 6);
      LinearLayout line = row(tile);
      if (value instanceof StageCatalog.Material) {
        StageCatalog.Material m = (StageCatalog.Material) value;
        picture(line,m.item.name,37);
        stretch(line, text(m.item.label, 18, true));
        line.addView(secondary(m.count + " 个关卡", 14));
        space(line, 6);
        line.addView(icon(R.drawable.ui_chevron, muted), lp(16, 16));
        if (!m.item.family.isEmpty()) {
          space(tile, 3);
          tile.addView(secondary(m.item.family, 13));
        }
      } else {
        StageCatalog.Stage s = (StageCatalog.Stage) value;
        stretch(line, text(s.name, 18, true));
        line.addView(secondary(s.cost + " 活力", 14));
        space(tile, 5);
        if (material == null) {
          String summary = s.preview(StageCatalog.key(needle), extra);
          if (s.id == savedStage) summary = "当前设置  ·  " + summary;
          tile.addView(secondary(summary, 14));
        } else {
          for (StageCatalog.Drop d : s.with(material)) {
            if (!extra.accepts(d)) continue;
            TextView qty = text(StageCatalog.SHORT[d.kind] + "   " + d.quantity(), 15, true);
            qty.setTextColor(StageDrops.ACCENT[d.kind]);
            tile.addView(qty);
          }
        }
      }
      return wrap;
    }
  }
}
