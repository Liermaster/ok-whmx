package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

final class HomeBanners {
  final int top, split, bottom;
  final int[] edges;

  HomeBanners(int t, int m, int b) {
    this(new int[]{t,m,b});
  }

  private HomeBanners(int[] bounds) {
    edges = bounds;
    top = bounds[0]; split = bounds[1]; bottom = bounds[bounds.length-1];
  }

  int count() { return edges.length-1; }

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
    int first = edge(p, 79, 110);
    if (valid(a, m, b)) return valid(first, a, m) ? new HomeBanners(new int[]{first,a,m,b})
        : new HomeBanners(a,m,b);
    return valid(first, a, m) ? new HomeBanners(first, a, m) : null;
  }

  static HomeBanners locate(int[] pixels, GameReader.Screen screen) {
    HomeBanners edges = locate(pixels);
    java.util.TreeSet<Integer> rows = new java.util.TreeSet<>();
    for (Ocr.Word w : screen.words) {
      String text = EventLayout.clean(w.text);
      if (!GameReader.Screen.inside(w,44,94,271,326) || !text.matches("[\\p{IsHan}]{2,12}")) continue;
      int y = w.box.centerY();
      if (rows.subSet(y-17,true,y+17,true).isEmpty()) rows.add(y);
    }
    if (rows.size()<2 || rows.size()>3) return edges;
    Integer[] center=rows.toArray(new Integer[0]);
    int[] bounds=new int[center.length+1];
    for (int i=1;i<center.length;i++) {
      int gap=center[i]-center[i-1];
      if (gap<42 || gap>94) return edges;
      bounds[i]=(center[i]+center[i-1])/2;
    }
    if (edges!=null && edges.count()>=center.length) return edges;
    bounds[0]=2*center[0]-bounds[1];
    bounds[center.length]=2*center[center.length-1]-bounds[center.length-1];
    return new HomeBanners(bounds);
  }

  private static boolean valid(int a, int m, int b) {
    return a >= 0 && m - a >= 42 && m - a <= 89 && b - m >= 35 && b - m <= 83;
  }

  int center(int i) {
    return (edges[i] + edges[i+1]) / 2;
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
    for (int i = 0; i < layout.count(); i++) {
      boolean matched = false;
      for (int j = 1; j <= 3; j++) {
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
    Ocr.Word largest = null;
    for (Ocr.Word w : s.words) {
      if (!GameReader.Screen.inside(w, 44, y-22, 267, y+22)) continue;
      String n = EventLayout.clean(w.text);
      if (n.contains("新人入职")) return "新人入职";
      if (PublicUpdates.name(n) && (largest == null || w.box.height() > largest.box.height())) largest=w;
    }
    return largest == null ? "" : EventLayout.clean(largest.text);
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
