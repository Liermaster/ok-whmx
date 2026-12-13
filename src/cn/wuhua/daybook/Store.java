package cn.wuhua.daybook;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.util.*;
import org.json.*;

final class Store {
  static final String[] IDS = {
    "field",
    "stamina",
    "collect",
    "recruit",
    "resources",
    "machine",
    "cats",
    "sense",
    "tea",
    "daily",
    "weekly",
    "guild",
    "gift"
  };
  static final String[] LABELS = {
    "通识外勤",
    "清体力",
    "收取征集",
    "开始征集",
    "收取物资",
    "博行易物机",
    "抓猫",
    "获取感应",
    "喝茶",
    "领取每日任务奖励",
    "领取周常任务奖励",
    "行会签到",
    "每日免费礼包"
  };
  static final String DEFAULT_GAME = "com.cipaishe.laigu";
  final SharedPreferences prefs;
  final Context context;
  EventUpdate eventUpdate;

  Store(Context c) {
    context = c;
    prefs = c.getSharedPreferences("profiles", 0);
  }

  static final String COMPANY = "company";
  static final List<String> COMPANY_TASKS =
      Arrays.asList("resources", "machine", "cats", "sense", "tea");

  static List<String> order(JSONObject p, boolean children) {
    List<String> ids = new ArrayList<>();
    JSONArray order = p.optJSONArray("order");
    if (order == null) order = new JSONArray(Arrays.asList(IDS));
    for (int i = 0; i < order.length(); i++) {
      String id = order.optString(i);
      if ("inventory".equals(id)) continue;
      boolean member = COMPANY_TASKS.contains(id);
      if (children && !member) continue;
      String item = member && !children ? COMPANY : id;
      if (!ids.contains(item)) ids.add(item);
    }
    return ids;
  }

  static JSONArray flatten(List<String> sections, List<String> children) {
    JSONArray flat = new JSONArray();
    for (String id : sections) {
      if (COMPANY.equals(id)) for (String child : children) flat.put(child);
      else flat.put(id);
    }
    return flat;
  }

  static void move(JSONObject p, String id, int delta) {
    List<String> sections = order(p, false), children = order(p, true);
    List<String> list = COMPANY_TASKS.contains(id) ? children : sections;
    int from = list.indexOf(id), to = from + delta;
    if (from < 0 || to < 0 || to >= list.size()) return;
    Collections.swap(list, from, to);
    put(p, "order", flatten(sections, children));
  }

  static String label(String id) {
    if (COMPANY.equals(id)) return "派遣公司";
    for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return LABELS[i];
    return id;
  }

  static String read(InputStream in) throws IOException {
    try (InputStream s = in;
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] b = new byte[16384];
      int n;
      while ((n = s.read(b)) != -1) out.write(b, 0, n);
      return out.toString("UTF-8");
    }
  }

  JSONObject asset(String name) throws Exception {
    return new JSONObject(read(context.getAssets().open(name)));
  }

  static void put(JSONObject j, String k, Object v) {
    try {
      j.put(k, v);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
  }

  static JSONObject fresh(String name) {
    JSONObject p = new JSONObject();
    put(p, "name", name);
    TrialProject.upgradeRoster(p);
    put(p, "pkg", DEFAULT_GAME);
    put(p, "order", new JSONArray(Arrays.asList(IDS)));
    put(p, "enabled", new JSONObject());
    put(p, "launch", true);
    put(p, "login", true);
    put(p, "popups", true);
    put(p, "char", "金翅鸟");
    put(p, "stage", 13);
    put(p, "runs", 1);
    put(p, "summons", 1);
    put(p, "cups", 1);
    put(p, "hours", 20);
    return p;
  }

  JSONArray profiles() {
    try {
      JSONArray profiles = new JSONArray(prefs.getString("profiles", "[" + fresh("账号一") + "]"));
      if (profiles.length() == 0) profiles.put(fresh("账号一"));
      for (int i = 0; i < profiles.length(); i++) {
        JSONObject profile = profiles.getJSONObject(i);
        TrialProject.upgradeRoster(profile);
        JSONArray old = profile.optJSONArray("order"), order = new JSONArray();
        Set<String> remaining = new LinkedHashSet<>(Arrays.asList(IDS));
        if (old != null)
          for (int j = 0; j < old.length(); j++) {
            String id = old.optString(j);
            if (remaining.remove(id)) order.put(id);
          }
        for (String id : remaining) order.put(id);
        put(profile, "order", order);
        put(profile, "order", flatten(order(profile, false), order(profile, true)));
        JSONObject enabled = profile.optJSONObject("enabled");
        if (enabled == null) put(profile, "enabled", new JSONObject());
        else enabled.remove("sign");
        if (!profile.has("phone")) put(profile, "phone", Phones.full(profile.optString("account")));
        profile.remove("account");
        profile.remove("nick");
      }
      return profiles;
    } catch (Exception e) {
      return new JSONArray().put(fresh("账号一"));
    }
  }

  void save(JSONArray a, int i) {
    prefs.edit().putString("profiles", a.toString()).putInt("selected", i).apply();
  }

  static String accountKey(JSONObject p) {
    String phone = Phones.full(p.optString("phone"));
    return phone.isEmpty() || p.optString("pkg").isEmpty() ? "" : p.optString("pkg") + "/" + phone;
  }

  // Keys keep the saved selection attached to the phone even after profiles are edited or removed.
  List<JSONObject> batchProfiles(boolean selectedOnly) {
    Map<String, JSONObject> available = new LinkedHashMap<>();
    JSONArray all = profiles();
    for (int i = 0; i < all.length(); i++) {
      JSONObject profile = all.optJSONObject(i);
      String key = accountKey(profile);
      if (!key.isEmpty() && !available.containsKey(key)) available.put(key, profile);
    }
    List<JSONObject> result = new ArrayList<>();
    String saved = prefs.getString("batchOrder", null);
    if (saved == null) return new ArrayList<>(available.values());
    try {
      JSONArray order = new JSONArray(saved);
      for (int i = 0; i < order.length(); i++) {
        JSONObject entry = order.getJSONObject(i);
        JSONObject profile = available.remove(entry.getString("key"));
        if (profile != null && (!selectedOnly || entry.getBoolean("on"))) result.add(profile);
      }
    } catch (JSONException invalid) {
      if (selectedOnly) return Collections.emptyList();
    }
    if (!selectedOnly) result.addAll(available.values());
    return result;
  }

  void saveBatch(List<JSONObject> order, Set<String> selected) {
    JSONArray result = new JSONArray();
    for (JSONObject profile : order) {
      String key = accountKey(profile);
      JSONObject row = new JSONObject();
      put(row, "key", key);
      put(row, "on", selected.contains(key));
      result.put(row);
    }
    prefs.edit().putString("batchOrder", result.toString()).apply();
  }

  boolean hasFavor(JSONObject profile) {
    String account = accountKey(profile);
    if (account.isEmpty()) return false;
    String prefix = account + "/";
    for (Map.Entry<String, ?> entry : context.getSharedPreferences("favor", 0).getAll().entrySet()) {
      if (entry.getKey().startsWith(prefix) && entry.getKey().length() > prefix.length()
          && entry.getValue() instanceof String && !((String) entry.getValue()).trim().isEmpty())
        return true;
    }
    return false;
  }

  void setFullFavor(JSONObject profile, Set<String> names) {
    if (accountKey(profile).isEmpty() || names.isEmpty()) return;
    SharedPreferences.Editor batch = context.getSharedPreferences("favor", 0).edit();
    for (String name : names)
      if (!name.isEmpty()) batch.putString(favorKey(profile, name), FavorBook.MAX.display());
    batch.apply();
  }

  String favor(JSONObject p, String character) {
    return context.getSharedPreferences("favor", 0).getString(favorKey(p, character), "");
  }

  void setFavor(JSONObject p, String character, String value) {
    if (Phones.full(p.optString("phone")).isEmpty() || character.isEmpty()) return;
    SharedPreferences.Editor edit = context.getSharedPreferences("favor", 0).edit();
    String key = favorKey(p, character);
    if (value.isEmpty()) edit.remove(key);
    else edit.putString(key, value);
    edit.apply();
  }

  private String favorKey(JSONObject p, String character) {
    return p.optString("pkg") + "/" + Phones.full(p.optString("phone")) + "/" + character;
  }

  String homeNickname(JSONObject profile) {
    return context
        .getSharedPreferences("homeNicknames", 0)
        .getString(profile.optString("pkg") + "/" + profile.optString("phone"), "");
  }

  void setHomeNickname(JSONObject profile, String nickname) {
    String phone = Phones.full(profile.optString("phone"));
    if (phone.isEmpty()) return;
    context
        .getSharedPreferences("homeNicknames", 0)
        .edit()
        .putString(profile.optString("pkg") + "/" + phone, nickname.trim())
        .apply();
  }

  boolean uniqueNickname(JSONObject target, JSONArray profiles, String observed) {
    if (observed.isEmpty() || !observed.equals(homeNickname(target))) return false;
    for (int i = 0; i < profiles.length(); i++) {
      JSONObject other = profiles.optJSONObject(i);
      if (!other.optString("pkg").equals(target.optString("pkg"))
          || other.optString("phone").isEmpty()
          || other.optString("phone").equals(target.optString("phone"))) continue;
      String known = homeNickname(other);
      if (known.isEmpty() || known.equals(observed)) return false;
    }
    return true;
  }

  int selected(JSONArray a) {
    return Math.min(Math.max(0, prefs.getInt("selected", 0)), a.length() - 1);
  }

  String lastSign(JSONObject profile) {
    return context
        .getSharedPreferences("signin", 0)
        .getString(profile.optString("pkg") + "/" + profile.optString("phone"), "");
  }

  void rememberSign(JSONObject profile, String result) {
    String when = new java.text.SimpleDateFormat("MM/dd HH:mm", Locale.ROOT).format(new Date());
    context
        .getSharedPreferences("signin", 0)
        .edit()
        .putString(
            profile.optString("pkg") + "/" + profile.optString("phone"), when + " · " + result)
        .apply();
  }

  static synchronized void log(Context c, String line) {
    line = line.replaceAll("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)", "$1****$2");
    android.util.Log.i("DAYBOOK_QUEUE", line.replaceAll("\\d{7,}", "…"));
    SharedPreferences sp = c.getSharedPreferences("journal", 0);
    String old = sp.getString("text", "");
    String time = new java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date());
    String next = time + "  " + line + "\n" + old;
    sp.edit().putString("text", next.substring(0, Math.min(next.length(), 9000))).apply();
  }

  static boolean enabled(JSONObject p, String id) {
    JSONObject flags = p.optJSONObject("enabled");
    return !"inventory".equals(id) && (flags == null || flags.optBoolean(id, true));
  }
}
