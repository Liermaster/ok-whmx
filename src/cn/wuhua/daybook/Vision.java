package cn.wuhua.daybook;

import android.content.*;
import android.graphics.*;
import java.io.*;
import java.util.*;
import org.json.*;

final class Vision {
  static final Rect ALL = new Rect(0, 0, 1280, 720);
  final Context ctx;
  final Map<String, Patch> patches = new HashMap<>();
  final JSONObject config;
  final Ocr ocr;
  Bitmap image;
  long recognizedAt;

  void recognized() {
    recognizedAt = android.os.SystemClock.uptimeMillis();
  }

  final int[] pixels = new int[1280 * 720];
  int left, top, viewW, viewH;
  final Map<String, List<Ocr.Word>> words = new HashMap<>();
  final Map<String, Point> matches = new HashMap<>();

  Vision(Context c, Ocr o) throws Exception {
    ctx = c;
    ocr = o;
    config = new Store(c).asset("templates.json");
  }

  void frame(Bitmap b) throws Exception {
    if (b.getWidth() < b.getHeight()) {
      b.recycle();
      throw new Exception("游戏尚未进入横屏");
    }
    float scale = Math.min(b.getWidth() / 1280f, b.getHeight() / 720f);
    viewW = Math.round(1280 * scale);
    viewH = Math.round(720 * scale);
    left = (b.getWidth() - viewW) / 2;
    top = (b.getHeight() - viewH) / 2;
    if (left > 2 && !blackBars(b, left, 0)) {
      left = 0;
      viewW = b.getWidth();
    }
    if (top > 2 && !blackBars(b, 0, top) && !decoratedLetterbox(b, top)) {
      top = 0;
      viewH = b.getHeight();
    }
    if (image != null) image.recycle();
    Bitmap part = Bitmap.createBitmap(b, left, top, viewW, viewH);
    image = Bitmap.createScaledBitmap(part, 1280, 720, true);
    if (part != image) part.recycle();
    if (b != part && b != image) b.recycle();
    image.getPixels(pixels, 0, 1280, 0, 0, 1280, 720);
    recognizedAt = 0;
    words.clear();
    matches.clear();
  }

  boolean blackBars(Bitmap b, int marginX, int marginY) {
    for (int side = 0; side < 2; side++)
      for (int step = 1; step <= 5; step++) {
        int x =
            marginX == 0
                ? b.getWidth() * step / 6
                : side == 0 ? marginX / 2 : b.getWidth() - 1 - marginX / 2;
        int y =
            marginY == 0
                ? b.getHeight() * step / 6
                : side == 0 ? marginY / 2 : b.getHeight() - 1 - marginY / 2;
        int z = b.getPixel(x, y);
        if (Color.red(z) > 18 || Color.green(z) > 18 || Color.blue(z) > 18) return false;
      }
    return true;
  }

  // Some tablets draw a dark patterned mat above and below the 16:9 game.
  // Require a mostly neutral mat and a horizontal seam on both sides.
  private static boolean decoratedLetterbox(Bitmap b, int margin) {
    int w = b.getWidth(), h = b.getHeight();
    if (margin < 10) return false;
    int span = Math.max(2, Math.round(w / 640f));
    int weakestSeam = 40, strongestSeam = 0;
    for (int side = 0; side < 2; side++) {
      int neutral = 0, outerNeutral = 0;
      for (int row = 1; row <= 2; row++) {
        int y = margin * row / 3;
        for (int col = 1; col <= 40; col++) {
          int p = b.getPixel(w * col / 41, side == 0 ? y : h - 1 - y);
          int hi = Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p)));
          int lo = Math.min(Color.red(p), Math.min(Color.green(p), Color.blue(p)));
          if (hi < 62 && hi - lo < 15) {
            neutral++;
            if (col <= 12 || col >= 29) outerNeutral++;
          }
        }
      }
      // The assistant's status panel may cover the middle of the upper mat.
      if (neutral < 58 && outerNeutral < 38) return false;
      int widest = 0;
      for (int y = Math.max(span, margin - 3 * span); y <= margin + 3 * span; y++) {
        int edges = 0, strong = 0;
        int center = side == 0 ? y : h - 1 - y;
        for (int col = 1; col <= 40; col++) {
          int x = w * col / 41;
          int a = b.getPixel(x, center - span), z = b.getPixel(x, center + span);
          int delta = Math.max(Math.abs(Color.red(a) - Color.red(z)),
              Math.max(Math.abs(Color.green(a) - Color.green(z)), Math.abs(Color.blue(a) - Color.blue(z))));
          if (delta >= 6) edges++;
          if (delta >= 12) strong++;
        }
        widest = Math.max(widest, edges);
        strongestSeam = Math.max(strongestSeam, strong);
      }
      weakestSeam = Math.min(weakestSeam, widest);
    }
    // Dark title artwork can merge into part of the bottom mat. Require a
    // wider high-contrast boundary opposite it when accepting a shorter seam.
    return (weakestSeam >= 20 && strongestSeam >= 17)
        || (weakestSeam >= 12 && strongestSeam >= 25);
  }

  float sx(int x) {
    return left + viewW * x / 1280f;
  }

  float sy(int y) {
    return top + viewH * y / 720f;
  }

  static String norm(String s) {
    return s == null
        ? ""
        : s.replaceAll("[\\s·•：:（）()，,。…｜|_—-]", "").toLowerCase(java.util.Locale.ROOT);
  }

  List<Ocr.Word> words(Rect roi) throws Exception {
    String key = roi.toShortString();
    if (!words.containsKey(key)) {
      words.put(key, ocr.read(image, roi));
      recognized();
    }
    return words.get(key);
  }

  Point text(String requested, Rect roi, boolean exact) throws Exception {
    String target = norm(requested);
    if (target.isEmpty()) return null;
    for (Ocr.Word w : words(roi)) {
      String s = norm(w.text);
      if (exact ? s.equals(target) : s.contains(target))
        return new Point(w.box.centerX(), w.box.centerY());
    }
    return null;
  }

  static class Patch {
    int w, h, n;
    int[] x, y, r, g, b;
    float[] lum;
    float mean, variance;

    Patch(Bitmap im) {
      w = im.getWidth();
      h = im.getHeight();
      int[] data = new int[w * h];
      im.getPixels(data, 0, w, 0, 0, w, h);
      ArrayList<Integer> candidates = new ArrayList<>();
      for (int j = 1; j < h - 1; j++)
        for (int i = 1; i < w - 1; i++)
          if ((data[j * w + i] >>> 24) > 168) candidates.add(j * w + i);
      Collections.shuffle(candidates, new Random(593));
      n = Math.min(88, candidates.size());
      x = new int[n];
      y = new int[n];
      r = new int[n];
      g = new int[n];
      b = new int[n];
      lum = new float[n];
      for (int i = 0; i < n; i++) {
        int at = candidates.get(i), z = data[at];
        x[i] = at % w;
        y[i] = at / w;
        r[i] = (z >> 16) & 255;
        g[i] = (z >> 8) & 255;
        b[i] = z & 255;
        lum[i] = (r[i] + 2 * g[i] + b[i]) / 4f;
        mean += lum[i];
      }
      mean /= Math.max(1, n);
      for (float a : lum) variance += (a - mean) * (a - mean);
    }

    double score(int[] frame, int X, int Y) {
      if (n < 6) return -1;
      int off = Y * 1280 + X;
      float sum = 0, sq = 0, dot = 0;
      int color = 0;
      for (int i = 0; i < n; i++) {
        int z = frame[off + y[i] * 1280 + x[i]], R = z >> 16 & 255, G = z >> 8 & 255, B = z & 255;
        float l = (R + 2 * G + B) / 4f;
        sum += l;
        sq += l * l;
        dot += l * (lum[i] - mean);
        color += Math.abs(R - r[i]) + Math.abs(G - g[i]) + Math.abs(B - b[i]);
        if ((i == 7 || i == 19) && color > (i + 1) * 178) return -1;
      }
      float v = sq - sum * sum / n;
      double corr = variance < 20 || v < 20 ? 0 : dot / Math.sqrt(variance * v);
      return .72 * corr + .28 * (1 - color / (n * 330.0));
    }
  }

  List<Point> find(String name, Rect area, int limit) throws Exception {
    JSONObject meta = config.optJSONObject(name);
    if (meta == null) return Collections.emptyList();
    Rect roi = area;
    if (roi == null) {
      JSONArray a = meta.optJSONArray("roi");
      roi = a == null ? ALL : new Rect(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3));
    }
    if (!patches.containsKey(name)) {
      try (InputStream s =
          ctx.getAssets().open("images/" + meta.optString("file", name) + ".png")) {
        Bitmap b = BitmapFactory.decodeStream(s);
        patches.put(name, new Patch(b));
        b.recycle();
      }
    }
    Patch p = patches.get(name);
    ArrayList<Point> out = new ArrayList<>();
    ArrayList<Double> scores = new ArrayList<>();
    int x0 = Math.max(0, roi.left),
        y0 = Math.max(0, roi.top),
        x1 = Math.min(1280, roi.right) - p.w,
        y1 = Math.min(720, roi.bottom) - p.h;
    double th = meta.optDouble("threshold", .78);
    int step = meta.optBoolean("dense", false) ? 1 : 2;
    for (int y = y0; y <= y1; y += step)
      for (int x = x0; x <= x1; x += step) {
        double rough = p.score(pixels, x, y);
        if (rough < th - .17) continue;
        int bx = x, by = y;
        double best = rough;
        for (int dy = 0; dy < step && y + dy <= y1; dy++)
          for (int dx = 0; dx < step && x + dx <= x1; dx++)
            if (dx + dy > 0) {
              double s = p.score(pixels, x + dx, y + dy);
              if (s > best) {
                best = s;
                bx = x + dx;
                by = y + dy;
              }
            }
        if (best < th) continue;
        Point center = new Point(bx + p.w / 2, by + p.h / 2);
        int near = -1;
        for (int j = 0; j < out.size(); j++)
          if (Math.abs(out.get(j).x - center.x) < Math.max(6, p.w / 2)
              && Math.abs(out.get(j).y - center.y) < Math.max(6, p.h / 2)) {
            near = j;
            break;
          }
        if (near >= 0) {
          if (best > scores.get(near)) {
            out.set(near, center);
            scores.set(near, best);
          }
          continue;
        }
        if (out.size() < limit) {
          out.add(center);
          scores.add(best);
        } else {
          int worst = scores.indexOf(Collections.min(scores));
          if (best > scores.get(worst)) {
            out.set(worst, center);
            scores.set(worst, best);
          }
        }
      }
    recognized();
    return out;
  }

  Point match(String name, Rect area) throws Exception {
    if (area == null && matches.containsKey(name)) return matches.get(name);
    List<Point> a = find(name, area, 1);
    Point match = a.isEmpty() ? null : a.get(0);
    if (area == null) matches.put(name, match);
    return match;
  }
}
