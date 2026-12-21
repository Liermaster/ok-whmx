package cn.wuhua.daybook;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.Normalizer;
import java.util.*;
import org.json.*;

final class Stock {
  static final String[] GROUPS = {"资源", "徽章", "票券"};
  final SharedPreferences db;
  final String key;
  final List<String> types = new ArrayList<>();
  final List<Item> items = new ArrayList<>();

  static final class Item {
    final String name, group, file, type;
    final int rank;

    Item(String text) {
      name=text;type="培养与结算";group=type;rank=Integer.MAX_VALUE;file="";
    }

    Item(JSONArray a, int i) throws JSONException {
      group = a.getString(0);
      name = a.getString(1);
      type = a.getString(2);
      rank = a.getInt(3);
      file = String.format(Locale.ROOT, "stock/%03d.png", i);
    }
  }

  Stock(Context c, String pkg, String number) {
    String phone = Phones.full(number);
    if (phone.isEmpty() || pkg.isEmpty()) throw new IllegalArgumentException("请先设置手机号和游戏渠道");
    key = pkg + "/" + phone;
    db = c.getSharedPreferences("warehouse", Context.MODE_PRIVATE);
    try {
      JSONObject catalog = new Store(c).asset("stock.json");
      JSONArray typeList = catalog.getJSONArray("types");
      for (int i = 0; i < typeList.length(); i++) types.add(typeList.getString(i));
      JSONArray a = catalog.getJSONArray("items");
      for (int i = 0; i < a.length(); i++) items.add(new Item(a.getJSONArray(i), i));
    } catch (Exception e) {
      throw new IllegalStateException("材料目录无法读取", e);
    }
  }

  Set<String> selected() {
    return new LinkedHashSet<>(db.getStringSet("select/" + key, Collections.emptySet()));
  }

  void select(Set<String> names) {
    db.edit().putStringSet("select/" + key, new LinkedHashSet<>(names)).apply();
  }

  boolean exactCoins() {
    return db.getBoolean("exactCoins/" + key, false);
  }

  boolean needsExact(String name, String quantity) {
    return exactCoins() && CoinDetail.currency(name) && (quantity.isEmpty() || quantity.endsWith("万") || quantity.endsWith("亿"));
  }

  long scanTime(JSONObject rows) {
    long time = db.getLong("lastScan/" + key, 0);
    if (time != 0) return time;
    for (Iterator<String> it = rows.keys(); it.hasNext(); ) {
      JSONObject row = rows.optJSONObject(it.next());
      if (row != null) time = Math.max(time, row.optLong("attempted"));
    }
    return time;
  }

  JSONObject records() {
    try {
      return new JSONObject(db.getString("records/" + key, "{}"));
    } catch (JSONException e) {
      throw new IllegalStateException("库存记录无法读取", e);
    }
  }

  // A missed card or unreadable amount only updates the attempt, never the last observed balance.
  synchronized void record(Set<String> attempted, Map<String, String> seen, long time)
      throws Exception {
    record(attempted, seen, time, Collections.emptySet());
  }

  synchronized void record(
      Set<String> attempted, Map<String, String> seen, long time, Set<String> absent)
      throws Exception {
    synchronized(MaterialLedger.class){
      JSONObject rows = records();
      for (String name : attempted) {
        JSONObject row = rows.optJSONObject(name);
        if (row == null) row = new JSONObject();
        String quantity = quantity(seen.get(name));
        if (!quantity.isEmpty()) {
          MaterialLedger.clear(row);
          row.put("value", quantity);
          row.put("observed", time);
          row.put("absent", absent.contains(name));
        }
        row.put("confirmed", !quantity.isEmpty());
        row.put("attempted", time);
        rows.put(name, row);
      }
      if (!db.edit().putString("records/" + key, rows.toString()).putLong("lastScan/" + key, time).commit())
        throw new java.io.IOException("库存记录保存失败");
    }
  }

  static String quantity(String raw) {
    if (raw == null) return "";
    String s =
        Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC)
            .replace('萬', '万')
            .replace('億', '亿')
            .replaceFirst("^[×xX]\\s*", "")
            .trim();
    if (!s.matches(
        "(?:0|[1-9][0-9]{0,11}|[1-9][0-9]{0,2}(?:,[0-9]{3}){1,3})(?:[万亿]|\\.[0-9]{1,3}[万亿])?"))
      return "";
    return s.replace(",", "");
  }

  static long amount(String value) {
    if (value.isEmpty()) return -1;
    int power = value.endsWith("万") ? 4 : value.endsWith("亿") ? 8 : 0;
    return new java.math.BigDecimal(power == 0 ? value : value.substring(0, value.length() - 1))
        .movePointRight(power)
        .min(java.math.BigDecimal.valueOf(Long.MAX_VALUE))
        .longValue();
  }

  static String display(String value) {
    if (value.endsWith("万") || value.endsWith("亿")) return "约 " + value;
    return value.replaceAll("(?<=\\d)(?=(?:\\d{3})+$)", ",");
  }
}
