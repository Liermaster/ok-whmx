package cn.wuhua.daybook;

import android.content.SharedPreferences;
import java.io.*;
import java.time.*;
import java.util.*;
import org.json.*;

/** Imported entries are shared game knowledge. Account settings refer to names and stage paths. */
final class GameData {
  static final String KEY = "stageKey";
  final JSONArray stages = new JSONArray(), people = new JSONArray(), original;
  final Map<String, String> eventStatus = new LinkedHashMap<>();
  final Map<String, String> editions = new HashMap<>();
  final Map<String, String> originalEditions = new HashMap<>();
  long nextChange = Long.MAX_VALUE;

  GameData(Store store) throws Exception {
    this(
        store.asset("catalog.json"),
        store.asset("events.json"),
        Discovery.combined(store),
        Instant.now());
    JSONObject classes=store.asset("professions.json");
    for(int i=0;i<people.length();i++){
      JSONObject person=people.getJSONObject(i);
      String job=person.optString("profession",classes.optString(person.getString("name"),prefs(store).getString("scannedJob."+person.getString("name"),"")));
      person.put("profession",Professions.valid(job));
    }
  }

  GameData(JSONObject base, JSONObject schedule, JSONObject changes, Instant now) throws Exception {
    original = base.getJSONArray("stages");
    LinkedHashMap<String, JSONObject> events = new LinkedHashMap<>();
    for (Iterator<String> it = schedule.keys(); it.hasNext(); ) {
      String name = it.next();
      JSONObject builtin = schedule.getJSONObject(name);
      events.put(name, builtin);
      originalEditions.put(name, timestamp(builtin, "startsAt").toString());
    }
    for (JSONObject entry : entries(changes, "events")) events.put(entry.getString("name"), entry);
    for (Map.Entry<String, JSONObject> pair : events.entrySet()) {
      JSONObject event = pair.getValue();
      String status;
      if (event.optBoolean("archived")) status = "已下架";
      else {
        Instant start = timestamp(event, "startsAt"), end = timestamp(event, "endsAt");
        editions.put(pair.getKey(), start.toString());
        if (now.isBefore(start)) {
          status = "未开放";
          nextChange = Math.min(nextChange, start.toEpochMilli());
        } else if (!now.isBefore(end)) status = "已结束";
        else {
          status = "开放中";
          nextChange = Math.min(nextChange, end.toEpochMilli());
        }
      }
      eventStatus.put(pair.getKey(), status);
    }
    Set<String> written = new HashSet<>();
    for (int i = 0; i < original.length(); i++) {
      JSONArray row = original.getJSONArray(i);
      if (!"活动限时".equals(row.getString(0))) {
        stages.put(row);
        continue;
      }
      String name = row.getString(1).split("／", 2)[0];
      if (!"开放中".equals(eventStatus.get(name))) continue;
      JSONObject event = events.get(name);
      if (!event.has("stages")) {
        if (editions.get(name).equals(originalEditions.get(name))) stages.put(row);
      } else if (written.add(name)) appendStages(event);
    }
    for (JSONObject e : events.values()) {
      String name = e.getString("name");
      if ("开放中".equals(eventStatus.get(name)) && e.has("stages") && written.add(name))
        appendStages(e);
    }
    JSONObject observed = changes.optJSONObject("observedStages");
    if (observed == null) observed = new JSONObject();
    for (int i = stages.length() - 1; i >= 0; i--) {
      JSONArray row = stages.getJSONArray(i);
      if (!"活动限时".equals(row.getString(0))) continue;
      String event = row.getString(1).split("／", 2)[0];
      JSONObject seen = observed.optJSONObject(key(row));
      if (seen != null && seen.optBoolean("verified") && editions.get(event).equals(seen.optString("edition")))
        stages.put(i, observedRow(seen));
    }
    for (JSONObject seen : entries(changes, "observedStages")) {
      String event = seen.getString("event");
      if (!"开放中".equals(eventStatus.get(event))
          || !editions.get(event).equals(seen.optString("edition"))
          || !seen.optBoolean("verified")) continue;
      JSONArray row = observedRow(seen);
      if (index(key(row)) < 0) stages.put(row);
    }
    LinkedHashMap<String, JSONObject> characters = new LinkedHashMap<>();
    JSONArray existing = base.getJSONArray("tea");
    for (int i = 0; i < existing.length(); i++) {
      JSONObject p = existing.getJSONObject(i);
      characters.put(p.getString("name"), p);
    }
    for (JSONObject p : entries(changes, "characters")) {
      JSONObject previous = characters.get(p.getString("name"));
      if (previous == null || hasAnswers(p) || !hasAnswers(previous))
        characters.put(p.getString("name"), p);
    }
    for (JSONObject note : entries(changes, "teaNotes")) {
      String name = note.getString("name");
      JSONObject previous = characters.get(name);
      JSONObject person =
          previous == null
              ? Discovery.emptyPerson(name, "本机补录")
              : new JSONObject(previous.toString());
      person
          .put("topics", note.getJSONArray("topics"))
          .put("branches", note.getJSONArray("branches"));
      if(note.has("profession"))person.put("profession",Professions.valid(note.optString("profession")));
      JSONArray teas = person.getJSONArray("teas");
      String leaf = note.optString("leaf");
      if (!leaf.isEmpty() && !offers(person, leaf)) teas.put(leaf);
      if (!leaf.isEmpty() && hasAnswers(note) && person.optJSONObject("byTea")!=null)
        person.getJSONObject("byTea").put(leaf,note);
      characters.put(name, person);
    }
    // A tea can be identified before a conversation has been transcribed.
    // Never discard manually selected leaves, alternate conversations or local images.
    for (JSONObject person : characters.values()) {
      for(String layer : new String[]{"teaLinks","preferredTeas"}){
        JSONObject leaves=changes.optJSONObject(layer);
        JSONArray known=leaves==null?null:leaves.optJSONArray(person.getString("name"));
        for(int i=0;known!=null&&i<known.length();i++){
          String leaf=known.optString(i).trim();
          if(!leaf.isEmpty()&&!offers(person,leaf))person.getJSONArray("teas").put(leaf);
        }
      }
      people.put(person);
    }
  }

  static JSONArray observedRow(JSONObject item) throws JSONException {
    return new JSONArray()
        .put("活动限时")
        .put(
            item.getString("event")
                + (item.optString("section").isEmpty() ? "" : "／" + item.getString("section")))
        .put(item.getString("name"))
        .put(item.getInt("cost"))
        .put(join(item.optJSONArray("fixed"), "、"))
        .put(join(item.optJSONArray("random"), "、"))
        .put("")
        .put(item.optString("note", "数量待核"))
        .put("游戏内战前奖励页");
  }

  static Set<String> items(String text) {
    Set<String> names = new TreeSet<>();
    for (String part : text.split("、")) {
      String n = part.replaceFirst("\\s*[×x]\\s*[0-9,，]+.*$", "").trim();
      if (!n.isEmpty() && !n.equals("—")) names.add(n);
    }
    return names;
  }

  static boolean matchesReading(JSONArray row, JSONObject seen) {
    return row.optInt(3) == seen.optInt("cost", -1)
        && items(row.optString(4)).equals(items(join(seen.optJSONArray("fixed"), "、")))
        && items(row.optString(5)).equals(items(join(seen.optJSONArray("random"), "、")));
  }

  String selectionRevision(JSONArray row) {
    if (row == null || !"活动限时".equals(row.optString(0))) return "";
    return editions.get(row.optString(1).split("／", 2)[0])
        + "/"
        + row.optInt(3)
        + "/"
        + items(row.optString(4))
        + "/"
        + items(row.optString(5));
  }

  boolean selectionCurrent(JSONObject profile, JSONArray row) {
    if (row == null) return false;
    if (!"活动限时".equals(row.optString(0))) return true;
    String stored = profile.optString("stageRevision");
    if (!stored.isEmpty()) return stored.equals(selectionRevision(row));
    String event = row.optString(1).split("／", 2)[0];
    if (!editions.get(event).equals(originalEditions.get(event))) return false;
    for (int i = 0; i < original.length(); i++) {
      JSONArray old = original.optJSONArray(i);
      if (key(old).equals(key(row))) return selectionRevision(row).equals(selectionRevision(old));
    }
    return false;
  }

  void appendStages(JSONObject event) throws JSONException {
    JSONArray rows = event.getJSONArray("stages");
    for (int i = 0; i < rows.length(); i++) {
      JSONObject s = rows.getJSONObject(i);
      String path = event.getString("name");
      if (!s.optString("section").isEmpty()) path += "／" + s.getString("section");
      JSONArray row =
          new JSONArray().put("活动限时").put(path).put(s.getString("name")).put(s.getInt("cost"));
      for (String kind : new String[] {"fixed", "random", "pity"})
        row.put(join(s.optJSONArray(kind), "、"));
      stages.put(row.put(s.optString("note")).put(event.getString("source")));
    }
  }

  static String join(JSONArray a, String separator) {
    List<String> text = new ArrayList<>();
    if (a != null) for (int i = 0; i < a.length(); i++) text.add(a.optString(i));
    return String.join(separator, text);
  }

  static String key(JSONArray row) {
    return row.optString(1) + "\n" + row.optString(2);
  }

  String selectedKey(JSONObject profile) {
    if (profile.has(KEY)) return profile.optString(KEY);
    JSONArray old = original.optJSONArray(profile.optInt("stage", 13));
    return old == null ? "" : key(old);
  }

  int index(String key) {
    for (int i = 0; i < stages.length(); i++) if (key(stages.optJSONArray(i)).equals(key)) return i;
    return -1;
  }

  static JSONObject answers(JSONObject person, String tea) {
    JSONObject variants = person.optJSONObject("byTea");
    return variants != null && variants.has(tea) ? variants.optJSONObject(tea) : person;
  }

  static boolean offers(JSONObject person, String tea) {
    JSONArray teas = person.optJSONArray("teas");
    for (int i = 0; teas != null && i < teas.length(); i++)
      if (tea.equals(teas.optString(i))) return true;
    return false;
  }

  static boolean hasAnswers(JSONObject info) {
    return info != null
        && info.optJSONArray("topics").length() > 0
        && info.optJSONArray("branches").length() > 0;
  }

  static Instant timestamp(JSONObject item, String field) throws JSONException {
    try {
      return OffsetDateTime.parse(required(item, field)).toInstant();
    } catch (java.time.DateTimeException ex) {
      throw new JSONException(field + " 需要带时区的日期时间");
    }
  }

  static SharedPreferences prefs(Store store) {
    return store.context.getSharedPreferences("gameData", 0);
  }

  static JSONObject overrides(Store store) throws JSONException {
    return new JSONObject(prefs(store).getString("entries", "{}"));
  }

  static List<JSONObject> entries(JSONObject data, String group) throws JSONException {
    List<JSONObject> list = new ArrayList<>();
    JSONObject map = data.optJSONObject(group);
    if (map != null)
      for (Iterator<String> it = map.keys(); it.hasNext(); ) list.add(map.getJSONObject(it.next()));
    return list;
  }

  static String required(JSONObject o, String field) throws JSONException {
    Object v = o.opt(field);
    if (!(v instanceof String)
        || ((String) v).trim().isEmpty()
        || !v.equals(((String) v).trim())
        || ((String) v).matches("(?s).*[\\p{Cntrl}].*")) throw new JSONException("请核对字段 " + field);
    return (String) v;
  }

  static void strings(JSONArray a) throws JSONException {
    for (int i = 0; i < a.length(); i++) {
      Object v = a.get(i);
      if (!(v instanceof String) || ((String) v).trim().isEmpty())
        throw new JSONException("列表含空白或无效文字");
    }
  }

  static void checkAnswers(JSONObject item) throws JSONException {
    strings(item.getJSONArray("topics"));
    JSONArray branches = item.getJSONArray("branches");
    for (int i = 0; i < branches.length(); i++) {
      JSONArray b = branches.getJSONArray(i);
      if (b.length() == 0) throw new JSONException("对话分支为空");
      strings(b);
    }
  }

  static void validateEvent(JSONObject e) throws Exception {
    String name = required(e, "name");
    if (name.contains("／") || name.equals("演训") || name.equals("执行"))
      throw new JSONException("活动名称无效");
    if (e.has("archived") && !(e.get("archived") instanceof Boolean))
      throw new JSONException("archived 需要布尔值");
    if (e.optBoolean("archived")) return;
    Instant start = timestamp(e, "startsAt"), end = timestamp(e, "endsAt");
    start.toEpochMilli();
    end.toEpochMilli();
    if (!start.isBefore(end)) throw new JSONException("活动结束时间应晚于开始时间");
    JSONArray rows = e.getJSONArray("stages");
    if (rows.length() == 0) throw new JSONException("活动缺少可重复刷取的关卡");
    Set<String> keys = new HashSet<>();
    for (int i = 0; i < rows.length(); i++) {
      JSONObject s = rows.getJSONObject(i);
      String section = s.optString("section", "");
      if (!section.isEmpty() && (required(s, "section").contains("／")))
        throw new JSONException("分区需填写单个游戏入口");
      String k = section + "\n" + required(s, "name");
      if (!keys.add(k)) throw new JSONException("同一分区关卡重名");
      if (!Boolean.TRUE.equals(s.opt("repeatable"))
          || !(s.get("cost") instanceof Integer)
          || s.getInt("cost") < 0) throw new JSONException("关卡缺少重复刷取标记或活力消耗");
      int drops = 0;
      for (String field : new String[] {"fixed", "random", "pity"})
        if (s.has(field)) {
          JSONArray items = s.getJSONArray(field);
          strings(items);
          drops += items.length();
        }
      if (drops == 0) throw new JSONException("请填写重复刷取掉落");
    }
  }

  static void validateCharacter(JSONObject p) throws JSONException {
    strings(p.getJSONArray("teas"));
    checkAnswers(p);
    if (p.has("byTea")) {
      JSONObject variants = p.getJSONObject("byTea");
      for (Iterator<String> it = variants.keys(); it.hasNext(); ) {
        String tea = it.next();
        if (!offers(p, tea)) throw new JSONException("对话引用了未列入适配茶叶的茶名");
        checkAnswers(variants.getJSONObject(tea));
      }
    }
  }

  static JSONObject merge(JSONObject old, JSONObject pack) throws Exception {
    if (!Integer.valueOf(1).equals(pack.opt("format"))
        || !(pack.opt("revision") instanceof Integer)
        || pack.getInt("revision") < 1) throw new JSONException("资料格式或修订号无效");
    JSONObject result = new JSONObject(old.toString());
    int count = 0;
    for (String group : new String[] {"events", "characters"}) {
      if (!pack.has(group)) continue;
      JSONArray rows = pack.getJSONArray(group);
      JSONObject map = result.optJSONObject(group);
      if (map == null) {
        map = new JSONObject();
        result.put(group, map);
      }
      Set<String> names = new HashSet<>();
      for (int i = 0; i < rows.length(); i++) {
        JSONObject e = new JSONObject(rows.getJSONObject(i).toString());
        String name = required(e, "name");
        required(e, "source");
        if (!names.add(name)) throw new JSONException("重复条目 " + name);
        if (group.equals("events")) validateEvent(e);
        else validateCharacter(e);
        e.put("_rev", pack.getInt("revision"));
        JSONObject prev = map.optJSONObject(name);
        if (prev != null
            && prev.optInt("_rev") >= pack.getInt("revision")
            && !prev.toString().equals(e.toString()))
          throw new JSONException(name + " 已有相同或更新修订，请核对修订号");
        map.put(name, e);
        count++;
      }
    }
    if (count == 0) throw new JSONException("资料包没有活动或器者");
    return result;
  }

  static synchronized void install(Store store, JSONObject pack) throws Exception {
    JSONObject changes = merge(overrides(store), pack);
    new GameData(store.asset("catalog.json"), store.asset("events.json"), changes, Instant.now());
    if (!prefs(store).edit().putString("entries", changes.toString()).commit())
      throw new IOException("资料保存失败");
  }

  static JSONObject readPack(InputStream input) throws Exception {
    if (input == null) throw new IOException("无法打开资料包");
    try (InputStream in = input;
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) != -1) {
        if (out.size() + n > 2 * 1024 * 1024) throw new IOException("资料包超过 2 MB");
        out.write(buf, 0, n);
      }
      return new JSONObject(out.toString("UTF-8"));
    }
  }
}
