package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Point;
import java.io.InputStream;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

/** Matches the two eyes, red inner ear and shaded face as the cat rolls in midair. */
final class CatJumpFace {
  private static final int W = 1280, H = 720;
  private final ArrayList<Pose> poses = new ArrayList<>();
  private final ArrayList<Running> running = new ArrayList<>();

  private static final class Running {
    final Vision.Patch forehead;
    final float scale;
    final int sign, seedX, seedY;

    Running(Bitmap image, float scale, int sign) {
      forehead = new Vision.Patch(image);
      this.scale = scale;
      this.sign = sign;
      seedX = sign > 0 ? Math.round(12*scale) : image.getWidth()-1-Math.round(12*scale);
      seedY = Math.round(18*scale);
    }
  }

  private static final class Pose {
    final int eye, ear, tapX, tapY, margin, earRadius;
    final int[] offsets, colors;

    Pose(JSONObject o, float sx, float sy) throws Exception {
      JSONArray a = o.getJSONArray("eye"), b = o.getJSONArray("ear"), t = o.getJSONArray("tap");
      eye = offset(a, sx, sy);
      ear = offset(b, sx, sy);
      earRadius = Math.round(o.optInt("earRadius", 0) * sy);
      tapX = Math.round(t.getInt(0) * sx);
      tapY = Math.round(t.getInt(1) * sy);
      JSONArray samples = o.getJSONArray("samples");
      offsets = new int[samples.length()];
      colors = new int[offsets.length];
      int extent = 0;
      for (int i = 0; i < offsets.length; i++) {
        JSONArray s = samples.getJSONArray(i);
        offsets[i] = offset(s, sx, sy);
        colors[i] = s.getInt(2) << 16 | s.getInt(3) << 8 | s.getInt(4);
        extent = Math.max(extent, Math.max(Math.abs(Math.round(s.getInt(0)*sx)), Math.abs(Math.round(s.getInt(1)*sy))));
      }
      int earExtent = Math.max(Math.abs(Math.round(b.getInt(0)*sx)), Math.abs(Math.round(b.getInt(1)*sy)));
      int eyeExtent = Math.max(Math.abs(Math.round(a.getInt(0)*sx)), Math.abs(Math.round(a.getInt(1)*sy)));
      margin = Math.max(extent, Math.max(earExtent, eyeExtent)) + 3;
    }

    static int offset(JSONArray v, float sx, float sy) throws Exception {
      return Math.round(v.getInt(1)*sy)*W + Math.round(v.getInt(0)*sx);
    }

    boolean matches(int[] frame, int at) {
      int error = 0;
      for (int i = 0; i < offsets.length; i++) {
        int p = frame[at + offsets[i]], q = colors[i];
        error += Math.min(260, Math.abs((p >> 16 & 255) - (q >> 16 & 255))
            + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)));
        if ((i == 25 || i == 51) && error > (i+1)*83) return false;
      }
      // The floor-facing head changes shade between strides as it turns towards the camera.
      return error < offsets.length * (earRadius == 0 ? 52 : 57);
    }
  }

  CatJumpFace(Context context) throws Exception {
    try (InputStream in = context.getAssets().open("cat-sites/run-forehead.png")) {
      Bitmap source = BitmapFactory.decodeStream(in);
      Matrix flip = new Matrix();
      flip.setScale(-1,1);
      for (float scale : new float[]{1f,1.24f,.82f,1.50f,.67f,1.85f}) {
        Bitmap b = Bitmap.createScaledBitmap(source,Math.round(source.getWidth()*scale),
            Math.round(source.getHeight()*scale),true);
        running.add(new Running(b,scale,1));
        Bitmap mirrored = Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),flip,true);
        running.add(new Running(mirrored,scale,-1));
        mirrored.recycle();
        if (b != source) b.recycle();
      }
      source.recycle();
    }
    try (InputStream in = context.getAssets().open("cat-jump-faces.json")) {
      JSONArray data = new JSONArray(Store.read(in));
      for (float scale : new float[]{1f,.87f,1.14f,.72f,1.32f}) {
        for (int i = 0; i < data.length(); i++) {
          poses.add(new Pose(data.getJSONObject(i),scale,scale));
          poses.add(new Pose(data.getJSONObject(i),-scale,scale));
        }
      }
    }
  }

  private static boolean light(int p) {
    return (p >> 16 & 255) >= 151 && (p >> 8 & 255) >= 145 && (p & 255) >= 145;
  }

  private static boolean red(int p) {
    int r = p >> 16 & 255;
    return r > 88 && r-(p >> 8 & 255) > 46 && r-(p & 255) > 35;
  }

  Point locate(int[] frame, Point reject) {
    for (int y = 46; y < H-2; y += 2) {
      int row = y*W, x = 0;
      while (x < W) {
        while (x < W && !light(frame[row+x])) x++;
        int start = x;
        while (x < W && light(frame[row+x])) x++;
        if (x-start < 2 || x-start > 13) continue;
        int cx = (start+x-1)/2, at = row+cx;
        if (start < 3 || x > W-4 || Math.min(frame[row+start-3] >> 8 & 255, frame[row+x+2] >> 8 & 255) > 79) continue;
        int margin = Math.min(Math.min(cx,W-1-cx), Math.min(y,H-1-y));
        for (int k = 0; k < poses.size(); k++) {
          Pose p = poses.get(k);
          if (margin < p.margin) continue;
          int eye = at+p.eye;
          if (!light(frame[eye]) && !light(frame[eye+2]) && !light(frame[eye-2]) && !light(frame[eye+2*W])) continue;
          int ear = at+p.ear;
          if (!red(frame[ear]) && !red(frame[ear+2]) && !red(frame[ear-2])
              && (p.earRadius == 0 || !near(frame, ear%W, ear/W, p.earRadius, true))) continue;
          int tx = cx+p.tapX, ty = y+p.tapY;
          if (reject != null && Math.abs(tx-reject.x)<20 && Math.abs(ty-reject.y)<17) continue;
          if (p.matches(frame, at)) return new Point(tx,ty);
        }
      }
    }
    return runningFace(frame, reject);
  }

  private Point runningFace(int[] pixels,Point reject) {
    for(int y=48;y<H-5;y+=2) {
      int x=0, row=y*W;
      while(x<W) {
        while(x<W && !red(pixels[row+x])) x++;
        int start=x;
        while(x<W && red(pixels[row+x])) x++;
        if(x-start<2 || x-start>15) continue;
        int seed=(start+x-1)/2;
        for(Running pose:running) {
          int left=seed-pose.seedX, top=y-pose.seedY;
          if(left<3 || top<3 || left+pose.forehead.w+3>=W || top+pose.forehead.h+3>=H) continue;
          int targetX=left+pose.forehead.w/2, targetY=top+pose.forehead.h/2;
          if(reject!=null && Math.abs(targetX-reject.x)<20 && Math.abs(targetY-reject.y)<17) continue;
          int fur=pixels[targetY*W+targetX], r=fur>>16&255, g=fur>>8&255, b=fur&255;
          if(r<43 || r>147 || r-g<4 || r-g>44 || b-g < -5 || b-g>28) continue;
          int earX=seed+pose.sign*Math.round(28*pose.scale), earY=y-Math.round(5*pose.scale);
          if(!near(pixels,earX,earY,Math.max(3,Math.round(5*pose.scale)),true)) continue;
          int eyeX=seed+pose.sign*Math.round(30*pose.scale), eyeY=y+Math.round(20*pose.scale);
          if(!near(pixels,eyeX,eyeY,Math.max(4,Math.round(7*pose.scale)),false)) continue;
          for(int dy=-3;dy<=3;dy++) for(int dx=-3;dx<=3;dx++) {
            if(pose.forehead.score(pixels,left+dx,top+dy)>=.81)
              return new Point(targetX+dx,targetY+dy);
          }
        }
      }
    }
    return null;
  }

  private static boolean near(int[] pixels,int cx,int cy,int radius,boolean ear) {
    for(int y=Math.max(0,cy-radius);y<=Math.min(H-1,cy+radius);y+=2)
      for(int x=Math.max(0,cx-radius);x<=Math.min(W-1,cx+radius);x+=2) {
        int p=pixels[y*W+x];
        if(ear ? red(p) : light(p)) return true;
      }
    return false;
  }
}
