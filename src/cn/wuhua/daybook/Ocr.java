package cn.wuhua.daybook;

import ai.onnxruntime.*;
import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

final class Ocr implements AutoCloseable {
  static final class Word {
    final String text;
    final Rect box;

    Word(String t, Rect b) {
      text = t;
      box = b;
    }
  }

  final OrtEnvironment env = OrtEnvironment.getEnvironment();
  final OrtSession det, rec;
  final String[] keys;

  Ocr(Context ctx) throws Exception {
    try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
      opts.setIntraOpNumThreads(2);
      opts.setInterOpNumThreads(1);
      det = env.createSession(model(ctx, "det.onnx"), opts);
      rec = env.createSession(model(ctx, "rec.onnx"), opts);
    }
    String raw = Store.read(ctx.getAssets().open("ocr/keys.txt"));
    keys = raw.replace("\r", "").split("\n");
  }

  String model(Context c, String name) throws Exception {
    File target = new File(c.getCacheDir(), "v1-" + name);
    if (!target.isFile()) {
      File tmp = new File(c.getCacheDir(), name + ".tmp");
      try (InputStream in = c.getAssets().open("ocr/" + name);
          FileOutputStream out = new FileOutputStream(tmp)) {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
      }
      if (!tmp.renameTo(target)) throw new IOException("识别模型初始化失败");
    }
    return target.getPath();
  }

  float[] tensor(Bitmap b, int w, int h, boolean detection) {
    Bitmap scaled = Bitmap.createScaledBitmap(b, w, h, true);
    int[] px = new int[w * h];
    scaled.getPixels(px, 0, w, 0, 0, w, h);
    if (scaled != b) scaled.recycle();
    float[] v = new float[px.length * 3];
    float[] mean = {.485f, .456f, .406f}, std = {.229f, .224f, .225f};
    for (int c = 0; c < 3; c++) {
      int shift = (2 - c) * 8;
      for (int i = 0; i < px.length; i++) {
        float z = ((px[i] >> shift) & 255) / 255f;
        v[c * px.length + i] = detection ? (z - mean[c]) / std[c] : (z - .5f) * 2;
      }
    }
    return v;
  }

  OnnxTensor input(Bitmap b, int w, int h, boolean detection) throws Exception {
    return OnnxTensor.createTensor(
        env, FloatBuffer.wrap(tensor(b, w, h, detection)), new long[] {1, 3, h, w});
  }

  String line(Bitmap b) throws Exception {
    return line(b, .32f);
  }

  String line(Bitmap b, float minimum) throws Exception {
    return line(b, minimum, 1f);
  }

  String line(Bitmap b, float minimum, float aspect) throws Exception {
    int w = Math.max(16, Math.min(960, Math.round(b.getWidth() * 48f * aspect / b.getHeight())));
    try (OnnxTensor t = input(b, w, 48, false);
        OrtSession.Result result = rec.run(Collections.singletonMap("x", t))) {
      float[][] seq = ((float[][][]) result.get(0).getValue())[0];
      StringBuilder s = new StringBuilder();
      int previous = -1;
      for (float[] step : seq) {
        int best = 0;
        for (int i = 1; i < step.length; i++) if (step[i] > step[best]) best = i;
        if (minimum > .32f && best != 0 && best != previous && step[best] < minimum) return "";
        if (best != 0 && best != previous && step[best] > .32f) {
          if (best - 1 < keys.length) s.append(keys[best - 1]);
          else s.append(' ');
        }
        previous = best;
      }
      return s.toString();
    }
  }

  List<Word> read(Bitmap frame, Rect area) throws Exception {
    return read(frame, area, 1f, 1f);
  }

  List<Word> read(Bitmap frame, Rect area, float unitX, float unitY) throws Exception {
    Bitmap part = Bitmap.createBitmap(frame, area.left, area.top, area.width(), area.height());
    try {
      float width = part.getWidth() / unitX, height = part.getHeight() / unitY;
      float scale = Math.min(1.45f, 1024f / Math.max(width, height));
      int w = Math.max(32, Math.round(width * scale / 32) * 32),
          h = Math.max(32, Math.round(height * scale / 32) * 32);
      try (OnnxTensor t = input(part, w, h, true);
          OrtSession.Result result = det.run(Collections.singletonMap("x", t))) {
        float[][] map = ((float[][][][]) result.get(0).getValue())[0][0];
        int mh = map.length, mw = map[0].length;
        byte[] bits = new byte[mw * mh];
        for (int y = 0; y < mh; y++)
          for (int x = 0; x < mw; x++) if (map[y][x] > .30f) bits[y * mw + x] = 1;
        List<Word> found = new ArrayList<>();
        int[] queue = new int[bits.length];
        for (int i = 0; i < bits.length; i++) {
          if (bits[i] == 0) continue;
          int head = 0, tail = 1;
          queue[0] = i;
          bits[i] = 0;
          int minX = mw, minY = mh, maxX = 0, maxY = 0;
          while (head < tail) {
            int at = queue[head++], x = at % mw, y = at / mw;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            if (x > 0 && bits[at - 1] != 0) {
              bits[at - 1] = 0;
              queue[tail++] = at - 1;
            }
            if (x + 1 < mw && bits[at + 1] != 0) {
              bits[at + 1] = 0;
              queue[tail++] = at + 1;
            }
            if (y > 0 && bits[at - mw] != 0) {
              bits[at - mw] = 0;
              queue[tail++] = at - mw;
            }
            if (y + 1 < mh && bits[at + mw] != 0) {
              bits[at + mw] = 0;
              queue[tail++] = at + mw;
            }
          }
          int bw = maxX - minX + 1, bh = maxY - minY + 1;
          if (tail < 8 || bw < 2 || bh < 2) continue;
          int pad = Math.max(2, Math.round(.52f * Math.min(bw, bh)));
          int l = Math.max(0, (minX - pad) * part.getWidth() / mw),
              r = Math.min(part.getWidth(), (maxX + pad + 1) * part.getWidth() / mw);
          int u = Math.max(0, (minY - pad) * part.getHeight() / mh),
              d = Math.min(part.getHeight(), (maxY + pad + 1) * part.getHeight() / mh);
          if (r - l < 4 || d - u < 4) continue;
          Bitmap crop = Bitmap.createBitmap(part, l, u, r - l, d - u);
          String value;
          try {
              value = line(crop, .32f, unitY / unitX);
          } finally {
            if (crop != part) crop.recycle();
          }
          if (!value.isEmpty())
            found.add(
                new Word(
                    value, new Rect(l + area.left, u + area.top, r + area.left, d + area.top)));
        }
        return found;
      }
    } finally {
      if (part != frame) part.recycle();
    }
  }

  public void close() {
    try {
      det.close();
      rec.close();
    } catch (Exception ignored) {
    }
  }
}
