package cn.wuhua.daybook;

import android.graphics.Color;
import android.util.Base64;
import java.util.*;
import org.json.*;

final class ShelfRewards {
  final Map<String, List<byte[]>> references = new LinkedHashMap<>();

  final Store store;
  String scope = "";
  float sx=1, sy=1;
  int first=200;

  void align(Vision v, Ocr.Word label) {
    sx=v==null ? 1 : v.unitX();
    sy=v==null ? 1 : v.unitY();
    first = sx == 1f ? 200 : label.box.centerX()+Math.round(130*sx);
  }

  int slot(int i) { return first+Math.round(115*i*sx); }

  ShelfRewards(Store store) throws Exception {
    this.store = store;
    load(store.asset("reward-icons.json"));
  }

  void scope(String key) throws Exception {
    if (scope.equals(key)) return;
    scope = key;
    // Rebuild so that a later edition cannot inherit the name attached to a reused event icon.
    references.clear();
    load(store.asset("reward-icons.json"));
    load(
        new JSONObject(
            store.context.getSharedPreferences("rewardPictures", 0).getString(key, "{}")));
  }

  void load(JSONObject icons) throws JSONException {
    for (Iterator<String> it = icons.keys(); it.hasNext(); ) {
      String n = it.next();
      JSONArray a = icons.getJSONArray(n);
      List<byte[]> refs = references.computeIfAbsent(n, k -> new ArrayList<>());
      for (int i = 0; i < a.length(); i++) refs.add(Base64.decode(a.getString(i), Base64.DEFAULT));
    }
  }

  static byte[] sample(int[] pixels, int x, int y, double scale) {
    return sample(pixels,x,y,scale,scale);
  }

  static byte[] sample(int[] pixels, int x, int y, double sx, double sy) {
    byte[] result = new byte[192];
    int at = 0;
    for (int dy = -28; dy <= 28; dy += 8)
      for (int dx = -28; dx <= 28; dx += 8) {
        int c =
            pixels[(y + (int) Math.round(sy * dy)) * 1280 + x + (int) Math.round(sx * dx)];
        result[at++] = (byte) Color.red(c);
        result[at++] = (byte) Color.green(c);
        result[at++] = (byte) Color.blue(c);
      }
    return result;
  }

  static int gap(byte[] a, byte[] b) {
    int total = 0;
    for (int i = 0; i < a.length; i++) total += Math.abs((a[i] & 255) - (b[i] & 255));
    return total / a.length;
  }

  void learn(String name, byte[] signature) throws JSONException {
    if (scope.isEmpty()) return;
    android.content.SharedPreferences db = store.context.getSharedPreferences("rewardPictures", 0);
    JSONObject row = new JSONObject(db.getString(scope, "{}"));
    JSONArray a = row.optJSONArray(name);
    if (a == null) {
      a = new JSONArray();
      row.put(name, a);
    }
    String encoded = Base64.encodeToString(signature, Base64.NO_WRAP);
    for (int i = 0; i < a.length(); i++) if (encoded.equals(a.optString(i))) return;
    if (a.length() >= 12) return;
    a.put(encoded);
    db.edit().putString(scope, row.toString()).apply();
    references.computeIfAbsent(name, k -> new ArrayList<>()).add(signature);
  }

  String item(int[] pixels, int x, int y) {
    int[] v = new int[192];
    int n = 0, min = 255, max = 0;
    for (int yy = -28; yy <= 28; yy += 8)
      for (int xx = -28; xx <= 28; xx += 8) {
        int c = pixels[(y + Math.round(yy*sy)) * 1280 + x + Math.round(xx*sx)];
        v[n++] = Color.red(c);
        v[n++] = Color.green(c);
        v[n++] = Color.blue(c);
        int b = Color.green(c);
        min = Math.min(min, b);
        max = Math.max(max, b);
      }
    if (max - min < 13) return ""; // flat empty part of the reward shelf
    int best = Integer.MAX_VALUE, second = Integer.MAX_VALUE;
    String label = "";
    for (Map.Entry<String, List<byte[]>> e : references.entrySet()) {
      int score = Integer.MAX_VALUE;
      for (byte[] sample : e.getValue()) {
        int diff = 0;
        for (int i = 0; i < v.length; i++) diff += Math.abs((sample[i] & 255) - v[i]);
        score = Math.min(score, diff);
      }
      if (score < best) {
        second = best;
        best = score;
        label = e.getKey();
      } else second = Math.min(second, score);
    }
    return best < 192 * 14 && second - best > 192 * 3 ? label : null;
  }

  JSONArray row(int[] pixels, int y) {
    JSONArray centered = row(pixels, 0, y);
    if (centered != null) return centered;
    // All icons on a shelf share one alignment. Accept only a complete, unambiguous reading.
    JSONArray found = null;
    for (int dy = -4; dy <= 4; dy++) {
      for (int dx = -2; dx <= 2; dx++) {
        JSONArray candidate = row(pixels, dx, y + dy);
        if (candidate == null || candidate.length() == 0) continue;
        if (found != null && !found.toString().equals(candidate.toString())) return null;
        found = candidate;
      }
    }
    return found;
  }

  private JSONArray row(int[] pixels, int dx, int y) {
    JSONArray out = new JSONArray();
    boolean ended = false;
    for (int i = 0; i < 6; i++) {
      String name = item(pixels, slot(i) + dx, y);
      if (name == null || ended && !name.isEmpty()) return null;
      if (name.isEmpty()) ended = true;
      else out.put(name);
    }
    return out;
  }
}
