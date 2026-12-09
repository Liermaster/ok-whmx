package cn.wuhua.daybook;

import android.graphics.*;
import java.io.InputStream;
import java.util.*;
import org.json.*;

final class ExchangeTitles {
  final ResearchScreen s;
  final String[] names;
  final int[] utility;
  private final float[][] templates;
  private static final String[] SCHOOLS = {"破军", "飞星", "谋攻", "庙算", "蓄锐", "悬壶", "墨守"};
  private static final int W = 80, H = 12;

  ExchangeTitles(ResearchCards cards) throws Exception {
    s = cards.s;
    int count = cards.catalog.length();
    names = new String[count];
    utility = new int[count];
    templates = new float[count][W * H];
    try (InputStream in = s.v.ctx.getAssets().open("research/exchangeTitles.png")) {
      Bitmap atlas = BitmapFactory.decodeStream(in);
      for (int i = 0; i < count; i++) {
        JSONArray row = cards.catalog.getJSONArray(i);
        names[i] = row.getString(0) + "·" + row.getString(1);
        utility[i] = row.getInt(3);
        for (int y = 0; y < H; y++)
          for (int x = 0; x < W; x++)
            templates[i][y * W + x] = Color.red(atlas.getPixel(x, i * H + y));
        normalize(templates[i]);
      }
      atlas.recycle();
    }
  }

  private static void normalize(float[] values) {
    double sum = 0, squares = 0;
    for (float v : values) sum += v;
    float mean = (float) (sum / values.length);
    for (int j = 0; j < values.length; j++) {
      values[j] -= mean;
      squares += values[j] * values[j];
    }
    float scale = (float) Math.sqrt(Math.max(squares, 1));
    for (int j = 0; j < values.length; j++) values[j] /= scale;
  }

  boolean titleInk(int x, int y) {
    int c = s.v.pixels[y * 1280 + x], r = Color.red(c), g = Color.green(c);
    return r - g > 38 && g < 139 && r < 220 && r > 80;
  }

  private String schoolAt(int cx, int cy) throws Exception {
    double first = 0, second = 0;
    String school = "";
    for (int i = 0; i < SCHOOLS.length; i++) {
      Vision.Patch icon = s.patch("exchangeSchool" + i);
      double score = -1;
      for (int dx = -8; dx <= 8; dx++)
        for (int dy = -3; dy <= 3; dy++)
          score = Math.max(score, icon.score(s.v.pixels, cx - 20 + dx, cy - 99 + dy));
      if (score > first) {
        second = first;
        first = score;
        school = SCHOOLS[i];
      } else second = Math.max(second, score);
    }
    return first >= .77 && first - second >= .10 ? school : "";
  }

  private int match(int cx, int cy, String school) {
    int left = cx + 90, right = cx - 90, top = cy + 11, bottom = cy - 11;
    for (int y = cy - 10; y <= cy + 10; y++)
      for (int x = cx - 89; x <= cx + 89; x++) {
        if (!titleInk(x, y)) continue;
        left = Math.min(left, x);
        right = Math.max(right, x);
        top = Math.min(top, y);
        bottom = Math.max(bottom, y);
      }
    int w = right - left + 1, h = bottom - top + 1;
    if (w < 60 || h < 10) return -1;
    float[] strip = new float[W * H];
    for (int j = 0; j < H; j++)
      for (int i = 0; i < W; i++) {
        int x0 = Math.min(w - 1, Math.round(i * w / (float) W));
        int x1 = Math.max(x0 + 1, Math.round((i + 1) * w / (float) W));
        int y0 = Math.min(h - 1, Math.round(j * h / (float) H));
        int y1 = Math.max(y0 + 1, Math.round((j + 1) * h / (float) H));
        int hits = 0;
        for (int y = y0; y < y1; y++)
          for (int x = x0; x < x1; x++) if (titleInk(left + x, top + y)) hits++;
        strip[j * W + i] = 255f * hits / ((y1 - y0) * (x1 - x0));
      }
    normalize(strip);
    int best = -1;
    float first = 0, second = 0;
    for (int i = 0; i < names.length; i++) {
      if (!names[i].startsWith(school + "·")) continue;
      if (Math.abs((names[i].length() - 1) * 20 - w) > 12) continue;
      float score = 0;
      for (int j = 0; j < strip.length; j++) score += strip[j] * templates[i][j];
      if (score > first) {
        second = first;
        first = score;
        best = i;
      } else second = Math.max(second, score);
    }
    return first >= .50f && first - second >= .095f ? best : -1;
  }

  int at(int x, int y) throws Exception {
    String school = schoolAt(x, y);
    int id = school.isEmpty() ? -1 : match(x, y, school);
    if (id >= 0) return id;
    Rect strip = new Rect(x - 93, y - 13, x + 94, y + 14);
    StringBuilder words = new StringBuilder();
    for (Ocr.Word w : s.v.words(strip)) words.append(w.text);
    id = byName(Vision.norm(words.toString()), school);
    return id >= 0 ? id : byName(s.line(strip), school);
  }

  private int byName(String text, String school) {
    for (int i = 0; i < names.length; i++) {
      if (!school.isEmpty() && !names[i].startsWith(school + "·")) continue;
      String key = Vision.norm(names[i]);
      if (text.equals(key)) return i;
    }
    return -1;
  }

  static final class Card {
    final int x, id;

    Card(int x, int id) {
      this.x = x;
      this.id = id;
    }
  }

  List<Card> visible() throws Exception {
    // Locate complete cards using either the pale band below the emblem or the title rule.
    TreeMap<Integer, Integer> widths = new TreeMap<>();
    for (int y = 279; y <= 294; y++) {
      boolean band = y <= 288;
      int start = 0;
      for (int x = 450; x <= 1215; x++) {
        int c = s.v.pixels[y * 1280 + x];
        int red = Color.red(c), green = Color.green(c), blue = Color.blue(c);
        boolean inside = band ? red > 202 && green > 194 && blue > 170 && red - blue < 59
                              : red < 110 && green < 90 && blue < 75;
        if (x < 1215 && inside) {
          if (start == 0) start = x;
          continue;
        }
        int width = x - start;
        if (start > 450 && x < 1215 && width >= (band ? 170 : 185) && width <= (band ? 185 : 209)) {
          int center = (start + x) / 2;
          Integer near = widths.ceilingKey(center - 12);
          if (near == null || near > center + 12) widths.put(center, width);
          else if (width > widths.get(near)) {
            widths.remove(near);
            widths.put(center, width);
          }
        }
        start = 0;
      }
    }
    // Resampling can break the thin rules. The school emblem is inside the same card
    // and locates both its title and its tap target independently of those rules.
    TreeMap<Integer, Point> centers = new TreeMap<>();
    for (int x : widths.keySet()) centers.put(x, new Point(x, 305));
    // At this zoom only three whole cards fit. A regular, fully read row needs no icon search.
    if (centers.size() == 3) {
      List<Card> row = new ArrayList<>(3);
      int previous = -1;
      for (int x : centers.keySet()) {
        if (previous >= 0 && Math.abs(x - previous - 238) > 8) break;
        int id = at(x, 305);
        if (id < 0) break;
        row.add(new Card(x, id));
        previous = x;
      }
      if (row.size() == 3) return row;
    }
    TreeMap<Integer, Double> scores = new TreeMap<>();
    for (int i = 0; i < SCHOOLS.length; i++) {
      Vision.Patch icon = s.patch("exchangeSchool" + i);
      for (int y = 192; y <= 220; y += 2) {
        for (int x = 516; x <= 1110; x += 2) {
          double score = icon.score(s.v.pixels, x, y);
          if (score < .77) continue;
          int cx = x + 20;
          Integer near = centers.ceilingKey(cx - 22);
          int key = near != null && near <= cx + 22 ? near : cx;
          if (score > scores.getOrDefault(key, 0d)) {
            centers.put(key, new Point(cx, y + 99));
            scores.put(key, score);
          }
        }
      }
    }
    List<Card> result = new ArrayList<>();
    for (Point center : centers.values()) result.add(new Card(center.x, at(center.x, center.y)));
    return result;
  }

  boolean protectedCard(int id) {
    return names[id].startsWith("破军·");
  }
}
