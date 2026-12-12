package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Point;
import java.io.InputStream;
import java.util.ArrayList;

/** The office desk label and countdown can hide all but a strip of the cat's face. */
final class UnderDeskCat {
  private static final int W = 1280, H = 720;
  private final ArrayList<Face> faces = new ArrayList<>();

  private static final class Face {
    final Vision.Patch patch;
    final int eyeX, eyeY, otherEye, cheek, pupilHeight;
    Face(Bitmap b, Bitmap original, boolean mirrored, int leftEyeX, int leftEyeY, int spacing,
        int cheekOffset, int rise) {
      patch = new Vision.Patch(b);
      float sx = (float)b.getWidth()/original.getWidth(), sy = (float)b.getHeight()/original.getHeight();
      int sign = mirrored ? -1 : 1;
      eyeX = mirrored ? patch.w-1-Math.round(leftEyeX*sx) : Math.round(leftEyeX*sx);
      eyeY = Math.round(leftEyeY*sy);
      otherEye = sign*Math.round(spacing*sx);
      cheek = sign*Math.round(cheekOffset*sx);
      pupilHeight = Math.max(2, Math.round(rise*sy));
    }
  }

  UnderDeskCat(Context ctx) throws Exception {
    addPose(ctx,"under-desk-face.png",1f,8,9,16,33,4);
    addPose(ctx,"14.png",2.65f,8,3,6,13,2);
  }

  private void addPose(Context ctx, String file, float displayScale, int eyeX, int eyeY,
      int spacing, int cheek, int rise) throws Exception {
    try (InputStream in = ctx.getAssets().open("cat-sites/" + file)) {
      Bitmap base = BitmapFactory.decodeStream(in);
      Matrix flip = new Matrix();
      flip.setScale(-1, 1);
      for (float sx : new float[]{1f,.86f,1.16f,.71f,1.36f,.56f,1.6f,1.9f}) {
        for (float aspect : new float[]{1f,.78f,1.27f}) {
          Bitmap scaled = Bitmap.createScaledBitmap(base,Math.round(base.getWidth()*sx*displayScale),
              Math.round(base.getHeight()*sx*aspect*displayScale),true);
          faces.add(new Face(scaled,base,false,eyeX,eyeY,spacing,cheek,rise));
          Bitmap mirror = Bitmap.createBitmap(scaled,0,0,scaled.getWidth(),scaled.getHeight(),flip,true);
          faces.add(new Face(mirror,base,true,eyeX,eyeY,spacing,cheek,rise));
          mirror.recycle();
          if (scaled != base) scaled.recycle();
        }
      }
      base.recycle();
    }
  }

  private static int green(int pixel) { return pixel>>8 & 255; }

  private static boolean teal(int pixel) {
    int r = pixel>>16 & 255, g = green(pixel), b = pixel&255;
    return g>42 && g<155 && g-r>22 && b-r>16 && Math.abs(b-g)<18;
  }

  // Check the level or timer panel only after finding both eyes and the cheek.
  private static boolean nearPanel(int[] pixels, int x, int y, int scale) {
    int left=Math.max(0,x-6*scale), right=Math.min(W-7,x+8*scale);
    for (int yy=Math.max(0,y-3*scale); yy<Math.min(H,y+3*scale); yy+=4)
      for (int xx=left; xx<right; xx+=6) {
        int at=yy*W+xx;
        if (teal(pixels[at]) && teal(pixels[at+6])) return true;
      }
    return false;
  }

  Point locate(int[] pixels, Point rejected) {
    for (int y=H-4; y>=H*3/5; y-=2) {
      for (int x=1; x<W-1; x++) {
        int at=y*W+x, rim=green(pixels[at]);
        if (rim<117 || rim-green(pixels[at-4*W])<34) continue;
        for (Face face : faces) {
          Vision.Patch p=face.patch;
          int left=x-face.eyeX, top=y-face.eyeY;
          if (left<0 || top<0 || left+p.w>W || top+p.h>H) continue;
          int second=at+face.otherEye;
          int white=green(pixels[second]);
          if (white<109 || white-green(pixels[second-W*face.pupilHeight])<30) continue;
          int fur=pixels[at+face.cheek], r=fur>>16 & 255, g=green(fur);
          if (r<29 || r>158 || r-g<6 || (fur&255)<g-2 || rim-g<38) continue;
          int hitX=x+face.cheek;
          if (rejected!=null && Math.abs(hitX-rejected.x)<20 && Math.abs(y-rejected.y)<17) continue;
          if (p.score(pixels,left,top)>=.87 && nearPanel(pixels,x,y,Math.abs(face.otherEye)))
            return new Point(hitX,y);
        }
      }
    }
    return null;
  }
}
