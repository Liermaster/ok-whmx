package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.*;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** The striped curled tail stays visible when the seated cat blinks or lowers its ears. */
final class CatCoil {
  private static final int W = 1280, H = 720;
  private final List<Shape> shapes = new ArrayList<>();

  private static final class Shape {
    final Vision.Patch patch;
    final int seedX, seedY, secondX, secondY, tapX, tapY;
    final float scale;
    final int sign;

    Shape(Bitmap image, float scale, boolean mirror) {
      patch = new Vision.Patch(image);
      this.scale = scale;
      sign = mirror ? -1 : 1;
      seedX = mirror ? image.getWidth() - 1 - Math.round(5 * scale) : Math.round(5 * scale);
      seedY = Math.round(52 * scale);
      secondX = sign * Math.round(27 * scale);
      secondY = Math.round(3 * scale);
      tapX = sign * Math.round(53 * scale);
      tapY = -Math.round(18 * scale);
    }
  }

  CatCoil(Context c) throws IOException {
    try (InputStream in = c.getAssets().open("images/catCoil.png")) {
      Bitmap base = BitmapFactory.decodeStream(in);
      Matrix flip = new Matrix();
      flip.setScale(-1, 1);
      for (float scale : new float[]{1f, .92f, 1.09f, .82f, 1.21f, .72f, 1.35f}) {
        Bitmap b = Bitmap.createScaledBitmap(base, Math.round(base.getWidth() * scale),
            Math.round(base.getHeight() * scale), true);
        shapes.add(new Shape(b, scale, false));
        Bitmap mirrored = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), flip, true);
        shapes.add(new Shape(mirrored, scale, true));
        mirrored.recycle();
        if (b != base) b.recycle();
      }
      base.recycle();
    }
  }

  private static boolean red(int pixel) {
    int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
    return r >= 65 && g < 115 && r - g > 30 && r - b > 23;
  }

  private static boolean secondTip(int[] pixels, int x, int y) {
    if (x < 2 || x >= W - 2 || y < 4 || y >= H - 4) return false;
    for (int yy = y - 4; yy <= y + 4; yy += 2)
      for (int xx = x - 2; xx <= x + 2; xx++)
        if (red(pixels[yy * W + xx])) return true;
    return false;
  }

  private static boolean ear(int[] pixels, Shape s, int seed, int y) {
    for (int dy = -56; dy <= -18; dy += 3) {
      int yy = y + Math.round(dy * s.scale);
      if (yy < 0 || yy >= H) continue;
      for (int dx = 20; dx <= 49; dx += 3) {
        int xx = seed + s.sign * Math.round(dx * s.scale);
        if (xx < 0 || xx >= W) continue;
        int p = pixels[yy * W + xx], r = p >> 16 & 255;
        if (r >= 93 && r - (p >> 8 & 255) > 49 && r - (p & 255) > 38) return true;
      }
    }
    return false;
  }

  Point locate(int[] pixels, Point reject) {
    for (int y = 48; y < H - 3; y += 2) {
      int row = y * W;
      int x = 0;
      while (x < W) {
        while (x < W && !red(pixels[row + x])) x++;
        int start = x;
        while (x < W && red(pixels[row + x])) x++;
        int length = x - start;
        if (length == 0 || length > 8) continue;
        int seed = (start + x - 1) / 2;
        for (Shape s : shapes) {
          int other = seed + s.secondX, otherY = y + s.secondY;
          if (!secondTip(pixels, other, otherY)) continue;
          int tapX = seed + s.tapX, tapY = y + s.tapY;
          if (reject != null && Math.abs(tapX - reject.x) < 20 && Math.abs(tapY - reject.y) < 17) continue;
          if (tapX < 0 || tapX >= W || tapY < 0 || tapY >= H) continue;
          int cheek = pixels[tapY * W + tapX];
          if ((cheek >> 16 & 255) > 145 || (cheek >> 8 & 255) > 115 || (cheek & 255) > 125) continue;
          int left = seed - s.seedX, top = y - s.seedY;
          for (int yy = Math.max(0, top-2); yy <= Math.min(H-s.patch.h, top+2); yy++)
            for (int xx = Math.max(0, left-2); xx <= Math.min(W-s.patch.w, left+2); xx++)
              if (s.patch.score(pixels, xx, yy) >= .90 && ear(pixels, s, seed, y)) return new Point(tapX, tapY);
        }
      }
    }
    return null;
  }
}
