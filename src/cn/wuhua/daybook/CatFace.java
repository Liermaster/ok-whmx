package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Point;
import java.io.InputStream;

/** Finds a visible face at the current scale, including when its body is partly off screen. */
final class CatFace {
  private static final int WIDTH = 1280, HEIGHT = 720;
  private static final class Pose {
    final Vision.Patch face;
    final int eyeX, eyeY, earDx, earDy, tapDx;
    final float eyeSpacing;

    Pose(Bitmap image, int eyeX, int eyeY, float eyeSpacing, int earDx, int earDy, int tapDx) {
      this.face = new Vision.Patch(image);
      this.eyeX = eyeX;
      this.eyeY = eyeY;
      this.eyeSpacing = eyeSpacing;
      this.earDx = earDx;
      this.earDy = earDy;
      this.tapDx = tapDx;
    }
  }
  private final Pose[] poses = new Pose[4];

  private final CatJumpFace jumping;

  CatFace(Context c) throws Exception {
    jumping = new CatJumpFace(c);
    try (InputStream desk = c.getAssets().open("images/catDeskFace.png");
        InputStream jumping = c.getAssets().open("images/catJump.png")) {
      Bitmap bitmap = BitmapFactory.decodeStream(desk);
      poses[0] = new Pose(bitmap, 26, 37, 16.5f, 37, -13, 13);
      bitmap.recycle();
      bitmap = BitmapFactory.decodeStream(jumping);
      Bitmap cheek = Bitmap.createBitmap(bitmap, 5, 39, 69, 48);
      poses[1] = new Pose(cheek, 13, 29, 12.5f, 46, -24, 33);
      cheek.recycle();
      bitmap.recycle();
    }
    poses[2] = loadFace(c, "catLowEars", 19, 21, 9.5f, 24, -5, 11);
    poses[3] = loadFace(c, "catRaisedEars", 11, 35, 9.5f, 23, -12, 11);
  }

  private Pose loadFace(Context c, String name, int x, int y, float spacing, int earX, int earY, int tapX)
      throws Exception {
    try (InputStream in = c.getAssets().open("images/" + name + ".png")) {
      Bitmap image = BitmapFactory.decodeStream(in);
      Pose pose = new Pose(image, x, y, spacing, earX, earY, tapX);
      image.recycle();
      return pose;
    }
  }

  private static boolean light(int pixel) {
    int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
    return Math.min(r, Math.min(g, b)) >= 146 && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 70;
  }

  private static boolean red(int[] pixels, int x, int y) {
    if (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT) return false;
    int z = pixels[y * WIDTH + x], r = z >> 16 & 255;
    return r >= 92 && r - (z >> 8 & 255) > 59 && r - (z & 255) > 52;
  }

  Point locate(int[] pixels, Point reject) {
    return locate(pixels,reject,1f);
  }

  Point locate(int[] pixels, Point reject, float ratio) {
    Point airborne = jumping.locate(pixels, reject);
    if (airborne != null) return airborne;
    // After display scaling, the two eye whites can line up in just one scanline.
    for (int y = 45; y < HEIGHT; y++) {
      int row = y * WIDTH, previousEnd = -32, previousWidth = 0;
      int x = 0;
      while (x < WIDTH) {
        while (x < WIDTH && !light(pixels[row + x])) x++;
        int start = x;
        while (x < WIDTH && light(pixels[row + x])) x++;
        int width = x - start, gap = start - previousEnd;
        if (width >= 2 && width <= 20 && previousWidth >= 2 && previousWidth <= 20
            && gap >= 2 && gap <= 18 && Math.abs(width - previousWidth) <= 6) {
          float left = previousEnd - (previousWidth + 1) * .5f;
          float right = start + (width - 1) * .5f;
          int cx = Math.round((left + right) * .5f);
          for (Pose pose : poses) {
            float scale = (right - left) / pose.eyeSpacing;
            if (scale < .48f || scale > 1.72f) continue;
            for (int dir = -1; dir <= 1; dir += 2) {
              int tapX = cx + dir * Math.round(pose.tapDx * scale);
              if (reject != null && Math.abs(tapX - reject.x) < 20 && Math.abs(y - reject.y) < 17)
                continue;
              if(tapX<0||tapX>=WIDTH)continue;
              if (matches(pose,pixels,cx,y,dir,scale,ratio) ||
                  ratio!=1f && matches(pose,pixels,cx,y,dir,scale,1f)) return new Point(tapX,y);
            }
          }
        }
        previousEnd = x;
        previousWidth = width;
      }
    }
    return null;
  }

  private boolean matches(Pose pose, int[] pixels, int cx, int y, int direction, float scale,float ratio) {
    // White pairs are common in room signs and costumes. Require the red inner ear on the
    // same side as the broad cheek before measuring the masked face against this frame.
    int earX = cx + direction * Math.round(pose.earDx * scale);
    int earY = y + Math.round(pose.earDy * scale * ratio);
    if (!red(pixels, earX, earY) && !red(pixels, earX, earY - 3)
        && !red(pixels, earX, earY + 3) && !red(pixels, earX + direction * 3, earY - 3))
      return false;
    // Antialiasing and a blinking eyelid can shift a run endpoint by one pixel.
    // With the smaller face, half a pixel of eye separation changes the apparent scale.
    int steps = pose.eyeSpacing < 10 ? 2 : 1;
    for (int ds = -steps; ds <= steps; ds++) {
      float adjusted = scale + ds / (steps * pose.eyeSpacing);
      for (int dy = -3; dy <= 3; dy++)
        for (int dx = -1; dx <= 1; dx++)
          if (score(pose, pixels, cx + dx, y + dy, direction * adjusted, adjusted * ratio) >= .89) return true;
    }
    return false;
  }

  private double score(Pose pose, int[] pixels, int cx, int cy, float sx, float sy) {
    Vision.Patch face = pose.face;
    int visible = 0, colorError = 0;
    double targetSum = 0, actualSum = 0, targetSquared = 0, actualSquared = 0, product = 0;
    for (int i = 0; i < face.n; i++) {
      int x = cx + Math.round((face.x[i] - pose.eyeX) * sx);
      int y = cy + Math.round((face.y[i] - pose.eyeY) * sy);
      if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) continue;
      int p = pixels[y * WIDTH + x], r = p >> 16 & 255, g = p >> 8 & 255, blue = p & 255;
      double target = face.lum[i], actual = (r + 2 * g + blue) * .25;
      visible++;
      targetSum += target;
      actualSum += actual;
      targetSquared += target * target;
      actualSquared += actual * actual;
      product += target * actual;
      colorError += Math.abs(r - face.r[i]) + Math.abs(g - face.g[i]) + Math.abs(blue - face.b[i]);
    }
    if (visible < face.n * .70) return 0;
    double variance = (targetSquared - targetSum * targetSum / visible)
        * (actualSquared - actualSum * actualSum / visible);
    if (variance <= 0) return 0;
    double correlation = (product - targetSum * actualSum / visible) / Math.sqrt(variance);
    return .72 * correlation + .28 * (1 - colorError / (visible * 330.0));
  }
}
