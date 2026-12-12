package cn.wuhua.daybook;

import android.content.SharedPreferences;
import java.util.Iterator;
import org.json.*;

/** Stage event discoveries privately until the scan returns. Undo only the records it changed. */
final class EventUpdate implements AutoCloseable {
  static final String UNDO = "lastEventUpdate";
  final JSONObject before, staged;
  private final Store store;

  EventUpdate(Store store) throws JSONException {
    this.store = store;
    before = Discovery.layer(store, "seen");
    staged = new JSONObject(before.toString());
    store.eventUpdate = this;
  }

  void publish(String main, String details) throws Exception {
    synchronized (Discovery.class) {
      SharedPreferences db = GameData.prefs(store);
      JSONObject live = new JSONObject(db.getString("seen", "{}"));
      JSONArray undo = new JSONArray();
      for (String group : new String[]{"events", "stages", "pendingStages", "banners", "eventBoards"}) {
        JSONObject updates = staged.optJSONObject(group);
        if (updates == null) continue;
        JSONObject previous = Discovery.group(before, group), current = Discovery.group(live, group);
        for (Iterator<String> it = updates.keys(); it.hasNext();) {
          String key = it.next();
          Object old = previous.opt(key), value = updates.get(key);
          JSONObject item = updates.getJSONObject(key);
          if (group.equals("events") ? !key.equals(main) :
              group.equals("banners") ? !main.equals(item.optString("page")) :
              !main.equals(item.optString("event"))) continue;
          if (String.valueOf(old).equals(value.toString())) continue;
          if (!String.valueOf(old).equals(String.valueOf(current.opt(key))))
            throw new Exception("活动资料在扫描期间已变更，请重新检查");
          undo.put(new JSONArray().put(group).put(key).put(old == null ? JSONObject.NULL : old).put(value));
          current.put(key, value);
        }
      }
      String previousDetails = db.getString("eventDetails", "");
      if (undo.length() == 0 && previousDetails.equals(details)) return;
      SharedPreferences.Editor edit = db.edit().putString("eventDetails", details)
          .putString(UNDO, undo.toString()).putString("previousEventDetails", previousDetails);
      if (undo.length() > 0) edit.putString("seen", live.toString());
      if (!edit.putLong("changed", System.currentTimeMillis()).commit())
        throw new Exception("活动资料保存失败");
    }
  }

  static void undo(Store store) throws Exception {
    synchronized (Discovery.class) {
      SharedPreferences db = GameData.prefs(store);
      JSONArray undo = new JSONArray(db.getString(UNDO, "[]"));
      if (!db.contains(UNDO)) throw new Exception("没有可撤回的活动更新");
      JSONObject live = new JSONObject(db.getString("seen", "{}"));
      for (int i = 0; i < undo.length(); i++) {
        JSONArray row = undo.getJSONArray(i);
        JSONObject current = Discovery.group(live, row.getString(0));
        String key = row.getString(1);
        if (!row.get(3).toString().equals(String.valueOf(current.opt(key)))) continue;
        if (row.isNull(2)) current.remove(key); else current.put(key, row.get(2));
      }
      if (!db.edit().putString("seen", live.toString()).remove(UNDO)
          .putString("eventDetails",db.getString("previousEventDetails","")).remove("previousEventDetails")
          .putString("eventReport", "已撤回上次活动更新，后续单独核对的记录已保留")
          .putLong("changed", System.currentTimeMillis()).commit()) throw new Exception("撤回保存失败");
    }
  }

  public void close() { store.eventUpdate = null; }
}
