package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

final class HomeBanners {
  final int top, split, bottom;

  HomeBanners(int t, int m, int b) {
    top = t;
    split = m;
    bottom = b;
  }

  static int edge(int[] p, int start, int end) {
    int peak = 0, row = -1;
    for (int y = start; y <= end; y++) {
      int score = 0;
      for (int x = 15; x < 216; x += 4) {
        int a = p[y * 1280 + x], b = p[(y + 1) * 1280 + x];
        score +=
            Math.abs(Color.red(a) - Color.red(b))
                + Math.abs(Color.green(a) - Color.green(b))
                + Math.abs(Color.blue(a) - Color.blue(b));
      }
      if (score > peak) {
        row = y;
        peak = score;
      }
    }
    return peak >= 50 * 3 * 22 ? row : -1;
  }

  static HomeBanners locate(int[] p) {
    int a = edge(p, 130, 169), m = edge(p, 200, 234), b = edge(p, 252, 292);
    if (valid(a, m, b)) return new HomeBanners(a, m, b);
    int first = edge(p, 79, 110);
    return valid(first, a, m) ? new HomeBanners(first, a, m) : null;
  }

  private static boolean valid(int a, int m, int b) {
    return a >= 0 && m - a >= 42 && m - a <= 89 && b - m >= 35 && b - m <= 83;
  }

  int center(int i) {
    return i == 0 ? (top + split) / 2 : (split + bottom) / 2;
  }

  // A compact visual signature compares the artwork while ignoring text drawn by the status panel.
  int[] sample(int[] p, int i) {
    return sampleRow(p, center(i));
  }

  private int[] sampleRow(int[] p, int y) {
    int n = 0;
    int[] colors = new int[28];
    for (int dy = -12; dy <= 12; dy += 8)
      for (int x = 24; x <= 204; x += 30) colors[n++] = p[(y + dy) * 1280 + x];
    return colors;
  }

  boolean matches(int[] saved, int[] pixels, int slot) {
    if (saved == null) return false;
    int center = center(slot);
    for (int offset : new int[] {0, -1, 1, -2, 2, -3, 3})
      if (same(saved, sampleRow(pixels, center + offset))) return true;
    return false;
  }

  static boolean same(int[] a, int[] b) {
    if (a == null || b == null || a.length != b.length || a.length == 0) return false;
    int diff = 0;
    for (int i = 0; i < a.length; i++)
      diff +=
          Math.abs(Color.red(a[i]) - Color.red(b[i]))
              + Math.abs(Color.green(a[i]) - Color.green(b[i]))
              + Math.abs(Color.blue(a[i]) - Color.blue(b[i]));
    return diff < 24 * 3 * a.length;
  }

  static Point entry(Store store, int[] pixels, String name) throws JSONException {
    HomeBanners layout = locate(pixels);
    if (layout == null) return null;
    JSONObject saved = Discovery.group(Discovery.layer(store, "seen"), "banners");
    Point result = null;
    for (int i = 0; i < 2; i++) {
      boolean matched = false;
      for (int j = 1; j <= 2; j++) {
        JSONObject slot = saved.optJSONObject(Integer.toString(j));
        if (slot != null
            && name.equals(slot.optString("page"))
            && layout.matches(read(slot.optJSONArray("art")), pixels, i)) matched = true;
      }
      if (!matched) continue;
      if (result != null) return null;
      result = new Point(132, layout.center(i));
    }
    return result;
  }

  static String label(GameReader.Screen s, int y) {
    for (Ocr.Word w : s.words)
      if (GameReader.Screen.inside(w, 72, y - 20, 224, y + 20) && PublicUpdates.name(w.text.trim()))
        return w.text.trim();
    return "";
  }

  static JSONArray json(int[] colors) {
    JSONArray array = new JSONArray();
    for (int c : colors) array.put(c);
    return array;
  }

  static int[] read(JSONArray array) {
    if (array == null || array.length() != 28) return null;
    int[] a = new int[28];
    for (int i = 0; i < a.length; i++) a[i] = array.optInt(i);
    return a;
  }
}
