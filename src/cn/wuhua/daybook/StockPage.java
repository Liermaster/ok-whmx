package cn.wuhua.daybook;

import android.content.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

public final class StockPage extends DashboardUi {
  Stock stock;
  Set<String> selected;
  JSONObject records;
  long lastScan;
  boolean edit;
  String query = "", type = "";
  int sort;
  static final String[] SORTS = {"类型内默认顺序", "类型内数量从少到多", "类型内数量从多到少", "类型内未确认优先"};
  LinearLayout typeButton, sortButton;
  LinearLayout root, details, footer;
  EditText search;
  TextView total;
  ScrollView scroll;
  int offset;
  final SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    stock = new Stock(this, getIntent().getStringExtra("pkg"), getIntent().getStringExtra("phone"));
    type = stock.db.getString("type/" + stock.key, "");
    if (!stock.types.contains(type)) type = "";
    sort = Math.max(0, Math.min(SORTS.length - 1, stock.db.getInt("sort/" + stock.key, 0)));
    edit = getIntent().getBooleanExtra("edit", false);
    if (saved != null) {
      edit = saved.getBoolean("edit");
      query = saved.getString("query", "");
      offset = saved.getInt("offset");
    }
    selected = stock.selected();
    records = stock.records();
    lastScan = stock.scanTime(records);
    layout();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (details != null) {
      records = stock.records();
      lastScan = stock.scanTime(records);
      render();
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putBoolean("edit", edit);
    b.putString("query", query);
    b.putInt("offset", scroll.getScrollY());
  }

  void mode(boolean next) {
    if (edit == next) return;
    edit = next;
    offset = 0;
    query = "";
    ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(root.getWindowToken(), 0);
    layout();
  }

  void layout() {
    root = column();
    root.setFocusableInTouchMode(true);
    root.setBackgroundColor(canvas);
    setContentView(root);
    int lightBars =
        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
    getWindow().getInsetsController().setSystemBarsAppearance(lightBars, lightBars);
    root.setOnApplyWindowInsetsListener(
        (v, ins) -> {
          android.graphics.Insets a =
              ins.getInsets(
                  WindowInsets.Type.systemBars()
                      | WindowInsets.Type.ime()
                      | WindowInsets.Type.displayCutout());
          v.setPadding(a.left, a.top, a.right, a.bottom);
          return ins;
        });
    LinearLayout header = row(root);
    pad(header, 12, 5);
    header.setBackgroundColor(white);
    ImageView back = icon(R.drawable.ui_chevron, green);
    back.setRotation(180);
    pad(back, 11, 11);
    back.setContentDescription("返回");
    touchable(back, white, 8, false, this::finish);
    header.addView(back, lp(44, 44));
    space(header, 6);
    LinearLayout title = column();
    title.addView(text("材料库存", 21, true));
    title.addView(secondary(Phones.mask(getIntent().getStringExtra("phone")), 13));
    stretch(header, title);
    LinearLayout tabs = row(root);
    pad(tabs, 12, 5);
    for (boolean target : new boolean[] {false, true}) {
      if (target) space(tabs, 6);
      tabs.addView(
          action(target ? "选择材料" : "库存记录", 0, target == edit, () -> mode(target)),
          new LinearLayout.LayoutParams(0, -2, 1));
    }
    LinearLayout filters = row(root);
    pad(filters, 12, 2);
    typeButton =
        action(
            type.isEmpty() ? "全部类型 ▾" : type + " ▾",
            0,
            false,
            () -> {
              ArrayList<String> choices = new ArrayList<>(stock.types);
              choices.add(0, "全部类型");
              new android.app.AlertDialog.Builder(this)
                  .setTitle("材料类型")
                  .setSingleChoiceItems(
                      choices.toArray(new String[0]),
                      type.isEmpty() ? 0 : choices.indexOf(type),
                      (dialog, index) -> {
                        type = index == 0 ? "" : choices.get(index);
                        stock.db.edit().putString("type/" + stock.key, type).apply();
                        relabel(typeButton, choices.get(index) + " ▾");
                        dialog.dismiss();
                        render();
                        scroll.scrollTo(0, 0);
                      })
                  .show();
            });
    sortButton =
        action(
            SORTS[sort] + " ▾",
            0,
            false,
            () ->
                new android.app.AlertDialog.Builder(this)
                    .setTitle("材料排序")
                    .setSingleChoiceItems(
                        SORTS,
                        sort,
                        (dialog, index) -> {
                          sort = index;
                          stock.db.edit().putInt("sort/" + stock.key, sort).apply();
                          relabel(sortButton, SORTS[sort] + " ▾");
                          dialog.dismiss();
                          render();
                          scroll.scrollTo(0, 0);
                        })
                    .show());
    stretch(filters, typeButton);
    space(filters, 6);
    stretch(filters, sortButton);
    if (edit) {
      Switch exact = new Switch(this);
      pad(exact, 16, 3);
      exact.setText("点开货币详情读取完整币数");
      exact.setChecked(stock.exactCoins());
      exact.setOnCheckedChangeListener((v, on) ->
          stock.db.edit().putBoolean("exactCoins/" + stock.key, on).apply());
      root.addView(exact);
      LinearLayout bar = row(root);
      pad(bar, 12, 2);
      search = new EditText(this);
      search.setSingleLine();
      search.setTextSize(16);
      search.setHint("搜索材料，例如金刚砂");
      search.setContentDescription("搜索库存材料");
      search.setText(query);
      search.setSelection(query.length());
      search.setTextColor(ink);
      search.setHintTextColor(muted);
      pad(search, 12, 0);
      search.setBackground(shape(white, 8, true));
      bar.addView(search, lp(-1, 44));
      search.addTextChangedListener(
          new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

            public void onTextChanged(CharSequence s, int st, int b, int c) {
              query = s.toString();
              render();
              scroll.scrollTo(0, 0);
            }

            public void afterTextChanged(Editable e) {}
          });
    }
    LinearLayout info = row(root);
    pad(info, 16, 6);
    total = secondary("", 14);
    stretch(info, total);
    if (edit) {
      info.addView(action("全选当前结果", 0, false, () -> batch(true)));
      space(info, 4);
      info.addView(action("清除勾选", 0, false, () -> batch(false)));
    }
    details = column();
    pad(details, 12, 0);
    scroll = scrolling(details);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    footer = row(root);
    pad(footer, 12, 6);
    footer.setBackgroundColor(white);
    render();
    if (offset > 0) scroll.post(() -> scroll.scrollTo(0, offset));
  }

  void relabel(LinearLayout button, String text) {
    button.setContentDescription(text);
    ((TextView) button.getChildAt(0)).setText(text);
  }

  boolean matches(Stock.Item item) {
    String q = Vision.norm(query);
    if (!type.isEmpty() && !type.equals(item.type)) return false;
    return q.isEmpty()
        || Vision.norm(item.type + item.group + item.name).contains(q)
        || (q.equals("冬菇币") && CoinDetail.currency(item.name));
  }

  void batch(boolean enable) {
    for (Stock.Item item : stock.items)
      if (matches(item)) {
        if (enable) selected.add(item.name);
        else selected.remove(item.name);
      }
    stock.select(selected);
    render();
  }

  void status() {
    int fresh = 0, historical = 0;
    for (String key : selected) {
      JSONObject row = records.optJSONObject(key);
      if (current(row)) fresh++;
      else if (row != null && row.has("observed")) historical++;
    }
    total.setText("已选 " + selected.size() + " 种" + (edit ? "" :
        "  ·  本次确认 " + fresh + " 种" + (historical == 0 ? "" : "  ·  仅有历史读数 " + historical + " 种")));
    footer.removeAllViews();
    LinearLayout btn =
        action(
            "只识别选中材料",
            0,
            true,
            () -> {
              setResult(
                  RESULT_OK,
                  new Intent()
                      .putExtra("pkg", getIntent().getStringExtra("pkg"))
                      .putExtra("phone", getIntent().getStringExtra("phone")));
              finish();
            });
    btn.setEnabled(!selected.isEmpty());
    btn.setAlpha(selected.isEmpty() ? .48f : 1);
    footer.addView(btn, lp(-1, -2));
  }

  boolean current(JSONObject row) {
    return row != null && row.optBoolean("confirmed") && !row.has("delta")
        && (row.optLong("observed") == lastScan || row.has("source"));
  }

  void render() {
    details.removeAllViews();
    status();
    int count = 0;
    List<Stock.Item> ordered = new ArrayList<>(stock.items);
    List<String> groups=new ArrayList<>(stock.types);
    if(!edit){
      groups.add("培养与结算");
      Set<String> known=new HashSet<>();
      for(Stock.Item item:ordered)known.add(item.name);
      for(Iterator<String> it=records.keys();it.hasNext();){
        String name=it.next();if(!known.contains(name))ordered.add(new Stock.Item(name));
      }
    }
    ordered.sort(
        (a, b) -> {
          JSONObject x = records.optJSONObject(a.name), y = records.optJSONObject(b.name);
          int cmp = 0;
          if (sort == 1 || sort == 2) {
            long u = Stock.amount(x == null ? "" : x.optString("value"));
            long v = Stock.amount(y == null ? "" : y.optString("value"));
            cmp =
                u < 0 || v < 0
                    ? Boolean.compare(u < 0, v < 0)
                    : sort == 1 ? Long.compare(u, v) : Long.compare(v, u);
          } else if (sort == 3) {
            cmp =
                Boolean.compare(
                    current(x), current(y));
          }
          return cmp == 0 ? Integer.compare(a.rank, b.rank) : cmp;
        });
    for (String g : groups) {
      LinearLayout card = null;
      for (Stock.Item item : ordered) {
        if (!item.type.equals(g)) continue;
        JSONObject rec = records.optJSONObject(item.name);
        if (!matches(item) || (!edit && rec == null && !selected.contains(item.name))) continue;
        if (card == null) {
          heading(details, g);
          card = card(details);
        } else divider(card);
        count++;
        LinearLayout row = row(card);
        pad(row, 12, 7);
        row.setMinimumHeight(dp(54));
        if (edit) {
          stretch(row, text(item.name, 16, false));
          Switch sw =
              toggle(
                  item.name,
                  selected.contains(item.name),
                  on -> {
                    if (on) selected.add(item.name);
                    else selected.remove(item.name);
                    stock.select(selected);
                    status();
                  });
          row.addView(sw);
          row.setOnClickListener(v -> sw.toggle());
        } else {
          LinearLayout label = column();
          label.addView(text(item.name, 16, true));
          String value = rec == null ? "" : rec.optString("value");
          boolean calculated=rec!=null&&rec.has("delta")&&rec.optBoolean("confirmed");
          if (rec != null) {
            if(rec.has("source")){
              int change=rec.optInt("delta");
              String amount=change==0?"":(change>0?" +":" ")+change;
              space(label,3);
              label.addView(secondary(rec.optString("source")+amount+"  ·  "+when(rec,"attempted"),12));
            }
            if (!value.isEmpty()&&(!current(rec)||!rec.has("source"))) {
              space(label, 3);
              label.addView(
                  secondary(
                      (calculated?"按变动推算  ":rec.optBoolean("absent") ? "上次未持有  " : "上次读到  ") + when(rec, "observed"),
                      12));
            }
            if (!current(rec)) {
              space(label, 3);
              TextView missed = secondary(rec.has("source")?(rec.optBoolean("pending")?"变动待核对":rec.has("delta")?"变动已确认 · 余额待实读":"余额待核对"):rec.optLong("attempted") < lastScan ? "本次未查到此项" : "本次未确认  " + when(rec, "attempted"), 12);
              missed.setTextColor(amber);
              label.addView(missed);
            }
          }
          stretch(row, label);
          space(row, 7);
          TextView balance =
              text(
                  value.isEmpty() ? (rec == null ? "待识别" : "未读到") : (calculated?"约 ":"")+Stock.display(value),
                  value.isEmpty() ? 14 : 20,
                  true);
          balance.setTextColor(current(rec) ? brand : muted);
          row.addView(balance);
        }
      }
    }
    if (count == 0) {
      space(details, 18);
      LinearLayout empty = card(details);
      pad(empty, 16, 18);
      empty.addView(text(edit ? "没有匹配的材料" : "还没有库存记录", 18, true));
      if (!edit) {
        space(empty, 8);
        empty.addView(secondary("先选择这个账号要识别的材料。", 15));
        space(empty, 12);
        empty.addView(action("去选择材料", 0, false, () -> mode(true)));
      }
    }
    space(details, 12);
  }

  String when(JSONObject r, String field) {
    return date.format(new Date(r.optLong(field)));
  }
}
