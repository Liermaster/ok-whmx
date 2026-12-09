package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import java.io.InputStream;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

/** Follow the two short hops over the office monitors, relative to their nameplate. */
final class DeskJump {
  private static final int W = 1280;
  private static final Rect NAME_BAND = new Rect(0, 632, W, 682);
  private final CatFinder.Sprite label, hinge;
  private final ArrayList<Pose[]> arcs = new ArrayList<>();
  private Point desk;
  private long nextSearch;
  boolean matched;

  private static final class Pose {
    final int x, y, tapX, tapY;
    final int[] offsets, colors;
    Pose(JSONObject p) throws Exception {
      JSONArray seed = p.getJSONArray("seed"), tap = p.getJSONArray("tap");
      x = seed.getInt(0); y = seed.getInt(1);
      tapX = tap.getInt(0); tapY = tap.getInt(1);
      JSONArray samples = p.getJSONArray("samples");
      offsets = new int[samples.length()];
      colors = new int[offsets.length];
      for (int i=0; i<offsets.length; i++) {
        JSONArray s = samples.getJSONArray(i);
        offsets[i] = s.getInt(0) + W*s.getInt(1);
        colors[i] = (s.getInt(2)<<16) | (s.getInt(3)<<8) | s.getInt(4);
      }
    }

    static int distance(int a, int b) {
      return Math.abs((a>>16&255)-(b>>16&255)) + Math.abs((a>>8&255)-(b>>8&255)) + Math.abs((a&255)-(b&255));
    }

    int error(int[] pixels, int at) {
      int sum=0;
      for (int i=0; i<offsets.length; i++) {
        sum += Math.min(180, distance(pixels[at+offsets[i]], colors[i]));
        if (i==7 && sum>8*62) return 255;
      }
      return sum / offsets.length;
    }
  }

  DeskJump(Context ctx) throws Exception {
    label=marker(ctx,"desk-label");
    hinge=marker(ctx,"desk-hinge");
    try (InputStream in=ctx.getAssets().open("cat-sites/desk-jumps.json")) {
      JSONArray data=new JSONArray(Store.read(in));
      for (int i=0; i<data.length(); i++) {
        JSONArray entries=data.getJSONArray(i);
        Pose[] arc=new Pose[entries.length()];
        for (int j=0; j<arc.length; j++) arc[j]=new Pose(entries.getJSONObject(j));
        arcs.add(arc);
      }
    }
  }

  private static CatFinder.Sprite marker(Context ctx,String name) throws Exception {
    try (InputStream in=ctx.getAssets().open("cat-sites/"+name+".png")) {
      Bitmap bitmap=BitmapFactory.decodeStream(in);
      CatFinder.Sprite sprite=new CatFinder.Sprite(bitmap);
      bitmap.recycle();
      return sprite;
    }
  }

  private static boolean stillVisible(int[] pixels, CatFinder.Sprite marker, int x, int y) {
    Vision.Patch p=marker.patch;
    int left=x-p.w/2, top=y-p.h/2;
    return left>=0 && left+p.w<=W && top>=0 && top+p.h<=720 && p.score(pixels,left,top)>.85;
  }

  void reset() { desk=null; nextSearch=0; matched=false; }

  boolean anchor(int[] pixels) {
    if (desk!=null && (stillVisible(pixels,label,desk.x,desk.y)
        || stillVisible(pixels,hinge,desk.x+32,desk.y-124)))
      return true;
    desk=null;
    long now=SystemClock.uptimeMillis();
    if (now>=nextSearch) {
      desk=label.search(pixels,NAME_BAND,null,.86);
      if (desk==null) {
        Point seam=hinge.search(pixels,new Rect(0,518,W,546),null,.93);
        if (seam!=null) desk=new Point(seam.x-32,seam.y+124);
      }
      nextSearch=desk==null ? now+350 : 0;
    }
    return desk!=null;
  }

  private static int light(int p) {
    return Math.min(p>>16 & 255, Math.min(p>>8 & 255, p & 255));
  }

  Point locate(int[] pixels, long stamp, Point rejected) {
    matched=false;
    if (!anchor(pixels)) return null;
    int best=58, index=-1, seedX=0, seedY=0;
    Pose[] bestArc=null;
    // The eye's bright leading edge is visible against the shaded fur even
    // when the large video screen behind the cat changes.
    int left=Math.max(58,desk.x-125), right=Math.min(W-60,desk.x+177);
    for (int y=Math.max(45,desk.y-440); y<Math.min(668,desk.y-244); y++) {
      int row=y*W;
      for (int x=left; x<right; x++) {
        int at=row+x;
        int value=light(pixels[at]);
        if (value<149 || value-light(pixels[at-1])<14) continue;
        for (Pose[] arc : arcs) {
          for (int i=0;i<arc.length;i++) {
            Pose pose=arc[i];
            int dx=Math.abs(x-desk.x-pose.x), dy=Math.abs(y-desk.y-pose.y);
            if (dx>80 || dy>36) continue;
            int score=pose.error(pixels,at)+(dx+2*dy)/9;
            if (score<best) {best=score;bestArc=arc;index=i;seedX=x;seedY=y;}
          }
        }
      }
    }
    if (bestArc==null) return null;
    matched=true;
    long age=Math.max(0,SystemClock.uptimeMillis()-stamp);
    // Use the registered phase to aim where the body will be at touch-down.
    // If it will have passed behind the desk, wait for a new appearance.
    if (age>=165) return null;
    double ahead=index+(age+18)*.030;
    if (ahead>bestArc.length-1) return null;
    Pose seen=bestArc[index], a=bestArc[(int)ahead], b=bestArc[(int)Math.ceil(ahead)];
    double f=ahead-(int)ahead;
    int tx=seedX-seen.x+a.tapX+(int)Math.round((b.tapX-a.tapX)*f);
    int ty=seedY-seen.y+a.tapY+(int)Math.round((b.tapY-a.tapY)*f);
    if (tx<1 || tx>=W-1 || ty<1 || ty>=719 ||
        (rejected!=null && Math.abs(tx-rejected.x)<20 && Math.abs(ty-rejected.y)<17)) return null;
    return new Point(tx,ty);
  }
}
