package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.*;
import java.io.InputStream;
import java.util.*;

/** At the resonance garden sometimes only a narrow red-edged ear clears the tabletop. */
final class OfficeCatEars {
  private static final class Pose {
    final Vision.Patch patch;
    final int seed, tap;
    final boolean pair;

    Pose(Bitmap image, boolean pair) {
      this.pair = pair;
      patch = new Vision.Patch(image);
      int red = 0, fur = -1;
      double bestRed = -1000, bestFur = Double.MAX_VALUE;
      for (int i = 0; i < patch.n; i++) {
        int r = patch.r[i], g = patch.g[i], b = patch.b[i];
        int strength = r - Math.max(g, b);
        if (strength > bestRed) {
          bestRed = strength;
          red = i;
        }
        // The centre of the pair can lie on the ornament. Tap opaque gray fur on one ear.
        if (r < 55 || r > 150 || r - g < 3 || r - g > 39 || Math.abs(g - b) > 20) continue;
        double cost =
            Math.abs(patch.y[i] - patch.h * .62)
                + Math.abs(patch.x[i] - patch.w * (pair ? .84 : .58));
        if (cost < bestFur) {
          bestFur = cost;
          fur = i;
        }
      }
      seed = red;
      tap = fur < 0 ? red : fur;
    }

    Point match(int[] pixels, int x, int y) {
      int left = x - patch.x[seed], top = y - patch.y[seed];
      if (left < 0 || top < 0 || left + patch.w > 1280 || top + patch.h > 720) return null;
      double shape = patch.score(pixels, left, top);
      if (shape < (pair ? .84 : .74)) return null;
      int reds = 0, sameRed = 0, similar = 0, squared = 0;
      for (int i = 0; i < patch.n; i++) {
        int p = pixels[(top + patch.y[i]) * 1280 + left + patch.x[i]];
        int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
        if (patch.r[i] - Math.max(patch.b[i], patch.g[i]) > 35) {
          reds++;
          if (r - Math.max(g, b) > 25) sameRed++;
        }
        int dr = r - patch.r[i], dg = g - patch.g[i], db = b - patch.b[i];
        squared += dr * dr + dg * dg + db * db;
        if (Math.abs(dr) + Math.abs(dg) + Math.abs(db) < 69) similar++;
      }
      if (reds < 3 || sameRed < reds * .60 || similar < patch.n * .67) return null;
      // Partial ears change silhouette between frames. Require matching fur, rim and shadow
      // colours when their contrast is weaker than the clean reference.
      if (shape < (pair ? .865 : .935) && squared > 3 * patch.n * 26 * 26) return null;
      return new Point(left + patch.x[tap], top + patch.y[tap]);
    }
  }

  private final List<Pose> poses = new ArrayList<>();

  OfficeCatEars(Context c) throws Exception {
    for (String name : new String[] {"officeCatEars", "officeCatEarUp", "officeCatEarLow"}) {
      try (InputStream in = c.getAssets().open("images/" + name + ".png")) {
        Bitmap original = BitmapFactory.decodeStream(in);
        for (float scale : new float[] {1f, .86f, 1.15f}) {
          Bitmap sample =
              Bitmap.createScaledBitmap(
                  original,
                  Math.round(original.getWidth() * scale),
                  Math.round(original.getHeight() * scale),
                  true);
          poses.add(new Pose(sample, name.equals("officeCatEars")));
          if (sample != original) sample.recycle();
        }
        original.recycle();
      }
    }
  }

  Point find(int[] pixels, int frontX, int frontY, Point rejected) {
    for (int y = Math.max(42, frontY - 118); y < Math.min(720, frontY - 25); y++) {
      for (int x = Math.max(0, frontX - 125); x < Math.min(1280, frontX + 144); x++) {
        int p = pixels[y * 1280 + x], r = Color.red(p);
        if (r < 85 || r - Math.max(Color.green(p), Color.blue(p)) < 42) continue;
        for (Pose pose : poses) {
          Point hit = pose.match(pixels, x, y);
          if (hit != null
              && (rejected == null
                  || Math.abs(hit.x - rejected.x) >= 20
                  || Math.abs(hit.y - rejected.y) >= 17)) return hit;
        }
      }
    }
    return null;
  }
}
