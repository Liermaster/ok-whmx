package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.*;
import java.io.InputStream;
import java.util.ArrayList;

/** The sleeping cat on the tea-room sill shuts its eyes and breathes a white puff. */
final class TeaSillCat {
  private final ArrayList<Face> faces = new ArrayList<>();

  private static final class Face {
    final Vision.Patch patch;
    final Point ear, eye, brow, tap;

    Face(Bitmap image, boolean mirrored) {
      patch = new Vision.Patch(image);
      ear = point(34, 27, mirrored);
      eye = point(15, 36, mirrored);
      brow = point(15, 31, mirrored);
      tap = point(26, 32, mirrored);
    }

    private Point point(int x, int y, boolean mirrored) {
      int px = Math.round((x + .5f) * patch.w / 54f - .5f);
      return new Point(mirrored ? patch.w - 1 - px : px, Math.round((y + .5f) * patch.h / 46f - .5f));
    }
  }

  TeaSillCat(Context context) throws Exception {
    try (InputStream in = context.getAssets().open("cat-sites/tea-sill-sleeping.png")) {
      Bitmap source = BitmapFactory.decodeStream(in);
      Matrix flip = new Matrix();
      flip.setScale(-1,1);
      for (float size : new float[]{1f,.86f,1.15f,.74f,1.34f,.62f,1.55f,.5f}) {
        for (float aspect : new float[]{1f,.81f,1.24f}) {
          Bitmap scaled = Bitmap.createScaledBitmap(source, Math.round(source.getWidth()*size*aspect),
              Math.round(source.getHeight()*size), true);
          faces.add(new Face(scaled,false));
          Bitmap mirror = Bitmap.createBitmap(scaled,0,0,scaled.getWidth(),scaled.getHeight(),flip,true);
          faces.add(new Face(mirror,true));
          mirror.recycle();
          if (scaled != source) scaled.recycle();
        }
      }
      source.recycle();
    }
  }

  private static boolean redEar(int color) {
    int r=color>>16&255, g=color>>8&255, b=color&255;
    return r>=86 && r-g>=25 && r-b>=23 && Math.abs(g-b)<18;
  }

  Point locate(int[] pixels, Point rejected) {
    // The cabinet can move horizontally with the camera. Start at the lower
    // edge of a red inner ear, then check the eyelid and the masked face.
    for (int y=55; y<680; y++) {
      for (int x=0; x<1280; x++) {
        int at=y*1280+x;
        if (!redEar(pixels[at]) || redEar(pixels[at+2560])) continue;
        for (Face face : faces) {
          int left=x-face.ear.x, top=y-face.ear.y;
          if (left<0 || top<0 || left+face.patch.w>1280 || top+face.patch.h>720) continue;
          int hitX=left+face.tap.x, hitY=top+face.tap.y;
          if (rejected!=null && Math.abs(hitX-rejected.x)<20 && Math.abs(hitY-rejected.y)<17) continue;
          int brow=pixels[(top+face.brow.y)*1280+left+face.brow.x]>>8&255;
          int eye=pixels[(top+face.eye.y)*1280+left+face.eye.x]>>8&255;
          if (brow<45 || brow>163 || (brow-eye<16 && eye<178)) continue;
          if (face.patch.score(pixels,left,top)>=.89) return new Point(hitX,hitY);
        }
      }
    }
    return null;
  }
}
