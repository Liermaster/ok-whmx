package cn.wuhua.daybook;

import java.util.*;
import org.json.*;

final class Discovery {
  static JSONObject layer(Store store, String key) throws JSONException {
    if ("seen".equals(key) && store.eventUpdate != null)
      return new JSONObject(store.eventUpdate.staged.toString());
    return new JSONObject(GameData.prefs(store).getString(key, "{}"));
  }

  static JSONObject group(JSONObject obj, String key) throws JSONException {
    if (!obj.has(key)) obj.put(key, new JSONObject());
    return obj.getJSONObject(key);
  }

  static JSONObject emptyPerson(String name, String source) throws JSONException {
    return new JSONObject()
        .put("name", name)
        .put("source", source)
        .put("teas", new JSONArray())
        .put("topics", new JSONArray())
        .put("branches", new JSONArray());
  }

  static JSONObject combined(Store store) throws JSONException {
    JSONObject merged = layer(store, "web");
    JSONObject seen = layer(store, "seen");
    append(merged, seen);
    if (seen.has("stages")) merged.put("observedStages", seen.getJSONObject("stages"));
    append(merged, GameData.overrides(store));
    merged.put("teaNotes", layer(store, "teaNotes"));
    merged.put("teaLinks", layer(store,"teaLinks"));
    return merged;
  }

  static void append(JSONObject dest, JSONObject src) throws JSONException {
    for (String group : new String[] {"events", "characters"}) {
      JSONObject map = group(dest, group);
      for (JSONObject add : GameData.entries(src, group)) {
        String name = add.getString("name");
        JSONObject existing = map.optJSONObject(name);
        if (existing == null) {
          map.put(name, add);
          continue;
        }
        if (group.equals("events")
            && !existing.optBoolean("archived")
            && !add.optBoolean("archived")) {
          int order =
              GameData.timestamp(add, "startsAt")
                  .compareTo(GameData.timestamp(existing, "startsAt"));
          if (order < 0) continue;
          if (order > 0) {
            map.put(name, add);
            continue;
          }
        }
        if (group.equals("characters")
            && !GameData.hasAnswers(add)
            && GameData.hasAnswers(existing)) continue;
        JSONObject value = new JSONObject(existing.toString());
        for (Iterator<String> it = add.keys(); it.hasNext(); ) {
          String f = it.next();
          value.put(f, add.get(f));
        }
        map.put(name, value);
      }
    }
  }

  static synchronized boolean remember(Store store, String group, String name, JSONObject obj)
      throws Exception {
    if (group.equals("stages") && !obj.optBoolean("verified")) group = "pendingStages";
    JSONObject layer = store.eventUpdate == null ? layer(store, "seen") : store.eventUpdate.staged,
        map = group(layer, group),
        old = map.optJSONObject(name);
    if (group.equals("pendingStages") && old != null && old.optBoolean("verified")
        && !obj.optBoolean("verified")) return false;
    if (group.equals("stages") && old != null && old.optString("edition").equals(obj.optString("edition"))
        && obj.optString("tab").isEmpty() && !old.optString("tab").isEmpty())
      obj.put("tab",old.getString("tab"));
    if (group.equals("stages") && old != null && old.optString("edition").equals(obj.optString("edition"))
        && !obj.has("mapTitle") && old.has("mapTitle")) obj.put("mapTitle",old.getString("mapTitle"));
    if (old != null && old.toString().equals(obj.toString())) return false;
    map.put(name, obj);
    if (store.eventUpdate != null) return true;
    GameData.prefs(store)
        .edit()
        .putString("seen", layer.toString())
        .putLong("changed", System.currentTimeMillis())
        .apply();
    return true;
  }

  static void recordRole(Store store, String name, String source) throws Exception {
    GameData data = new GameData(store);
    for (int i = 0; i < data.people.length(); i++)
      if (name.equals(data.people.getJSONObject(i).getString("name"))) return;
    remember(store, "characters", name, emptyPerson(name, source));
  }
}
