package cn.wuhua.daybook;

import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static cn.wuhua.daybook.DashboardUi.*;

final class GearPicker {
  static final class Item {
    final String name, job, kind, series, key;

    Item(String name, JSONObject info) {
      this.name = name;
      job = info.optString("job", Professions.UNKNOWN);
      kind = info.optString("kind", Professions.UNKNOWN);
      series = info.optString("series", Professions.UNKNOWN);
      key = StageCatalog.key(name + " " + job + " " + kind + " " + series);
    }

    boolean matches(String occupation, String type, String family, String query) {
      if (!occupation.isEmpty() && !job.equals(occupation)
          || !type.isEmpty() && !kind.equals(type)
          || !family.isEmpty() && !series.equals(family)) return false;
      for (String word : query.trim().split("\\s+"))
        if (!key.contains(StageCatalog.key(word))) return false;
      return true;
    }
  }

  final Main m;
  final int mode;
  final PickerUi dialog;
  final List<Item> all = new ArrayList<>(), shown = new ArrayList<>();
  final GridView grid;
  final LinearLayout facets;
  final TextView count;
  final EditText search;
  final String selected;
  final Entries entries = new Entries();
  String job = "", type = "", family = "", needle = "";

  GearPicker(Main m, JSONObject data, int mode) {
    this.m = m;
    this.mode = mode;
    selected = m.val("growWho" + mode);
    for (Iterator<String> it = data.keys(); it.hasNext();) {
      String name = it.next();
      all.add(new Item(name, data.optJSONObject(name)));
    }
    all.sort(Comparator.comparing((Item item) -> !selected.equals(item.name))
        .thenComparingInt(item -> Professions.JOBS.indexOf(item.job)));
    dialog = new PickerUi(m, "盈级武器", 720, 630);
    LinearLayout controls = m.column();
    m.pad(controls, 14, 0);
    dialog.root.addView(controls);
    search = PickerUi.search(m, controls, "搜索名称、职业、类型或系列", "", value -> {
      needle = value;
      refresh();
    });
    m.space(controls, 8);
    facets = m.row(controls);
    LinearLayout summary = m.row(controls);
    count = m.secondary("", 13);
    m.stretch(summary, count);
    summary.addView(PickerUi.link(m, "重置筛选", this::reset));
    m.divider(dialog.root);
    grid = new GridView(m);
    grid.setBackgroundColor(canvas);
    grid.setNumColumns(GridView.AUTO_FIT);
    grid.setColumnWidth(m.dp(228));
    grid.setHorizontalSpacing(m.dp(9));
    grid.setVerticalSpacing(m.dp(9));
    grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    grid.setClipToPadding(false);
    m.pad(grid, 12, 11);
    grid.setAdapter(entries);
    grid.setOnItemClickListener((parent, v, pos, id) -> choose(shown.get(pos).name));
    dialog.root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout empty = m.column();
    empty.setGravity(Gravity.CENTER);
    empty.setBackgroundColor(canvas);
    empty.addView(m.text("没有符合条件的武器", 16, true), m.lp(-2, -2));
    m.space(empty, 10);
    empty.addView(m.action("清空条件", 0, false, this::reset), m.lp(-2, -2));
    dialog.root.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
    grid.setEmptyView(empty);
    filters();
    refresh();
  }

  void choose(String name) {
    if (m.active() || GrowthProject.mode(m.p) != mode) return;
    if (!name.equals(m.val("growWho" + mode))) {
      for (int i = 0; i < 3; i++) m.p.remove("growTerms" + mode + "_" + i);
      if(mode==1){m.p.remove("lowWeapon");m.p.remove("lowStats");}
        WeeklyProject.save(m, "growWho" + mode, name);
    }
    dialog.dismiss();
  }

  void reset() {
    job = type = family = "";
    search.setText("");
    filters();
  }

  void filters() {
    facets.removeAllViews();
    Map<String,String> jobs = new LinkedHashMap<>(), types = new LinkedHashMap<>(),
        families = new LinkedHashMap<>();
    for (Item item : all) {
      jobs.put(item.job, item.job);
      if (job.isEmpty() || job.equals(item.job)) types.put(item.kind, item.kind);
      if (item.matches(job, type, "", "")) families.put(item.series, item.series);
    }
    PickerUi.facet(m, facets, "职业", job, jobs, value -> {
      job = value;
      if (!all.stream().anyMatch(i -> i.matches(job, type, "", ""))) type = "";
      filterFamily();
    });
    PickerUi.facet(m, facets, "武器类型", type, types, value -> {
      type = value;
      filterFamily();
    });
    PickerUi.facet(m, facets, "系列", family, families, value -> {
      family = value;
      filters();
      refresh();
    });
  }

  void filterFamily() {
    if (!all.stream().anyMatch(i -> i.matches(job, type, family, ""))) family = "";
    filters();
    refresh();
  }

  void refresh() {
    shown.clear();
    for (Item item : all) if (item.matches(job, type, family, needle)) shown.add(item);
    count.setText(shown.size() + " / " + all.size() + " 件"
        + (selected.isEmpty() ? "" : "   ·   当前 " + selected));
    entries.notifyDataSetChanged();
    grid.setSelection(0);
  }

  final class Entries extends BaseAdapter {
    public int getCount() { return shown.size(); }
    public Object getItem(int i) { return shown.get(i); }
    public long getItemId(int i) { return i; }

    public View getView(int i, View recycled, ViewGroup parent) {
      Item item = shown.get(i);
      boolean active = selected.equals(item.name);
      LinearLayout tile = new LinearLayout(m);
      tile.setGravity(Gravity.CENTER_VERTICAL);
      tile.setBackground(m.shape(active ? soft : white, 12, true));
      tile.setSelected(active);
      m.pad(tile, 12, 10);
      m.picture(tile,item.name,54);
      LinearLayout description=m.column();
      m.stretch(tile,description);
      LinearLayout row = m.row(description);
      m.stretch(row, m.text(item.name, 16, true));
      if (active) row.addView(m.icon(R.drawable.ui_check, green), m.lp(18,18));
      m.space(description, 6);
      LinearLayout meta = m.row(description);
      meta.addView(PickerUi.tag(m, item.job, green, active ? white : soft));
      m.space(meta, 8);
      m.stretch(meta, m.secondary(item.kind + "  ·  " + item.series + "系列", 13));
      return tile;
    }
  }
}
