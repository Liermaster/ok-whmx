package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Point;
import android.os.SystemClock;
import java.io.InputStream;
import java.util.ArrayList;
import org.json.JSONArray;

/** A room's recorded appearances, searched at the current camera position. */
final class CatSites {
  private static final int WIDTH = 1280;
  private final ArrayList<Pose> poses = new ArrayList<>();
  private final ArrayList<Pose> workshopShelf = new ArrayList<>();
  private final WorkshopShelf shelf;
  private final ArrayList<Pose> runners=new ArrayList<>();
  private int next, row, checked;
  private Pose tracked;
  private Point last;
  private long lastSeen;

  private static final class Pose {
    final Vision.Patch patch;
    final int[] offsets = new int[4], colors = new int[4];
    final boolean needsLandmark;
    int earX,earY;
    // A runner can vanish before the rotating all-pose scan comes back to it.
    // Index one high-chroma interior ear pixel, then check the complete template.
    boolean findEar(Bitmap image){
      int best=0;
      for(int y=1;y<patch.h-1;y++)for(int x=1;x<patch.w-1;x++){
        int z=image.getPixel(x,y);
        if((z>>>24)<205)continue;
        int r=z>>16&255,g=z>>8&255,b=z&255;
        int rank=r-g-Math.abs(b-g-14);
        if(rank>best){best=rank;earX=x;earY=y;}
      }
      return best>=42;
    }
    final Vision.Patch landmark;
    Pose(Bitmap image, Bitmap scene, boolean needsLandmark) {
      patch = new Vision.Patch(image);
      this.needsLandmark = needsLandmark;
      landmark = scene == null ? null : new Vision.Patch(scene);
      // Choose four spatially distinct samples, starting with the most distinctive color.
      Vision.Patch guide = needsLandmark ? landmark : patch;
      int guideX = patch.w/2 - guide.w/2, guideY = patch.h/2 - guide.h/2;
      int[] chosen = new int[4];
      for (int a=0; a<4; a++) {
        double best = -1;
        for (int i=0; i<guide.n; i++) {
          int separation = 64;
          for (int j=0; j<a; j++) {
            int k=chosen[j];
            separation=Math.min(separation, Math.abs(guide.x[i]-guide.x[k])+Math.abs(guide.y[i]-guide.y[k]));
          }
          double contrast = Math.abs(guide.lum[i]-guide.mean) + Math.max(0,guide.r[i]-guide.g[i]-20);
          double rank = Math.min(1, separation / Math.max(3., guide.w*.23))*(10+contrast);
          if (rank>best) {best=rank;chosen[a]=i;}
        }
        int k=chosen[a];
        offsets[a]=(guide.y[k]+guideY)*WIDTH+guide.x[k]+guideX;
        colors[a]=guide.r[k]<<16 | guide.g[k]<<8 | guide.b[k];
      }
    }
    static int distance(int a,int b) {
      return Math.abs((a>>16&255)-(b>>16&255))+Math.abs((a>>8&255)-(b>>8&255))+Math.abs((a&255)-(b&255));
    }
    boolean anchors(int[] pixels,int at) {
      int misses=0;
      for (int i=0;i<4;i++) if(distance(pixels[at+offsets[i]],colors[i])>152 && ++misses>(needsLandmark?1:0)) return false;
      return true;
    }
    boolean matches(int[] pixels,int x,int y) {
      if (patch.score(pixels,x,y)<(needsLandmark?.87:.902)) return false;
      if (!needsLandmark) return true;
      int left=x+patch.w/2-landmark.w/2, top=y+patch.h/2-landmark.h/2;
      return left>=0 && top>=0 && left+landmark.w<=WIDTH && top+landmark.h<=720
          && landmark.score(pixels,left,top)>=.86;
    }
  }

  CatSites(Context c, String room) throws Exception {
    shelf=room.equals("工作间")?new WorkshopShelf(c):null;
    JSONArray all;
    try (InputStream in=c.getAssets().open("cat-sites.json")) {all=new JSONArray(Store.read(in));}
    ArrayList<ArrayList<Pose>> scales = new ArrayList<>();
    float[] sizes={1f,.86f,1.12f,.73f,1.34f,1.24f,.95f,.79f,.60f,1.48f,1.69f,1.93f,2.32f,.49f};
    for (float ignored:sizes) scales.add(new ArrayList<>());
    for (int i=0;i<all.length();i++) {
      JSONArray entry=all.getJSONArray(i);
      if (!room.equals(entry.getString(0))) continue;
      String file=entry.getString(2);
      String site=entry.getString(1);
      boolean brief=site.equals("工08")||site.equals("工09")||site.equals("工04")||site.equals("工05")||site.equals("工10")||site.equals("工11");
      boolean shelf = "工01".equals(entry.getString(1)) || "工02".equals(entry.getString(1));
      try (InputStream in=c.getAssets().open("cat-sites/"+file)) {
        Bitmap original=BitmapFactory.decodeStream(in), scene=null;
        if(entry.optBoolean(3)) try(InputStream context=c.getAssets().open("cat-sites/scene-"+file)){
          scene=BitmapFactory.decodeStream(context);
        }
        for(int k=0;k<sizes.length;k++){
          Bitmap image=scaled(original,sizes[k]), landmark=scene==null?null:scaled(scene,sizes[k]);
          if(image.getWidth()>=9 && image.getHeight()>=6) {
            Pose pose = new Pose(image,landmark,scene!=null);
            scales.get(k).add(pose);
            if(brief&&pose.findEar(image))runners.add(pose);
            if (shelf && landmark != null) {
              // Near the left edge the room may clip the outer part of the spotlight.
              // Keep the cabinet immediately around the partial head for verification.
              int w = Math.min(landmark.getWidth(), image.getWidth()*2+1);
              Bitmap cabinet = Bitmap.createBitmap(landmark, (landmark.getWidth()-w)/2, 0, w, landmark.getHeight());
              workshopShelf.add(new Pose(image, cabinet, true));
              if (cabinet!=landmark) cabinet.recycle();
            } else if (shelf) workshopShelf.add(pose);
          }
          if(image!=original) image.recycle();
          if(landmark!=null && landmark!=scene) landmark.recycle();
        }
        original.recycle();
        if(scene!=null) scene.recycle();
      }
    }
    for(ArrayList<Pose> s:scales) poses.addAll(s);
  }

  private static Bitmap scaled(Bitmap b,float scale){
    return Bitmap.createScaledBitmap(b,Math.max(1,Math.round(b.getWidth()*scale)),Math.max(1,Math.round(b.getHeight()*scale)),true);
  }
  void resetView(){resetView(false);}

  void resetView(boolean panning){
    // Keep rotating poses between adjacent camera stops, but start a fresh
    // coverage count. Wrapping to index 0 alone is not a complete search.
    if(!panning)next=0;
    row=checked=0;
    tracked=null;
    last=null;
  }
  boolean covered(){return checked>=poses.size();}

  // Both left-cabinet poses show a burgundy ear near the upper left of the head.
  // Find that color in the shelf band, then verify the whole pose at that scale.
  Point shelfCat(int[] pixels, Point reject) {return shelfCat(pixels,reject,1f);}

  Point shelfCat(int[] pixels, Point reject,float ratio) {
    if (shelf==null) return null;
    Point shaded=shelf.locate(pixels,reject,false);
    if(shaded!=null)return shaded;
    Point glass=GlassCabinet.locate(pixels,reject,ratio);
    if(glass!=null)return glass;
    for (int y=52; y<420; y++) for (int x=0; x<WIDTH; x++) {
      int c=pixels[y*WIDTH+x], red=c>>16&255, green=c>>8&255, blue=c&255;
      if (red<62 || red>200 || red-green<24 || blue-green<2 || red-blue<8) continue;
      for (int i=0; i<workshopShelf.size(); i++) {
        Pose pose=workshopShelf.get(i);
        int w=pose.patch.w, h=pose.patch.h, left=x-w/4, top=y-h/4;
        int cx=left+w/2, cy=top+h/2;
        if (left<0 || left+w>WIDTH || top<0 || top+h>720) continue;
        if (reject!=null && Math.abs(cx-reject.x)<20 && Math.abs(cy-reject.y)<17) continue;
        if (pose.needsLandmark && (cx-pose.landmark.w/2<0 || cx-pose.landmark.w/2+pose.landmark.w>WIDTH
            || cy-pose.landmark.h/2<0 || cy-pose.landmark.h/2+pose.landmark.h>720)) continue;
        if (pose.anchors(pixels,top*WIDTH+left) && pose.matches(pixels,left,top))
          return new Point(cx,cy);
      }
    }
    return null;
  }

  Point passingCat(int[] pixels,Point reject){
    if(runners.isEmpty())return null;
    Point visible=shelf.locate(pixels,reject,true);
    if(visible!=null)return visible;
    for(int y=45;y<713;y++)for(int x=0;x<WIDTH;x++){
      int c=pixels[y*WIDTH+x],r=c>>16&255,g=c>>8&255,b=c&255;
      if(r<65||r>220||g>115||r-g<37||r-b<15||b<g-6)continue;
      for(int j=0;j<runners.size();j++){
        Pose pose=runners.get(j);
        int left=x-pose.earX,top=y-pose.earY,w=pose.patch.w,h=pose.patch.h;
        if(left<0||top<0||left+w>WIDTH||top+h>720)continue;
        if(!pose.anchors(pixels,top*WIDTH+left))continue;
        int cx=left+w/2,cy=top+h/2;
        if(reject!=null&&Math.abs(cx-reject.x)<20&&Math.abs(cy-reject.y)<17)continue;
        if(pose.matches(pixels,left,top))return new Point(cx,cy);
      }
    }
    return null;
  }

  private void advancePose(){
    row=0;
    if(++next==poses.size())next=0;
    if(checked<poses.size())checked++;
  }

  Point locate(int[] pixels,Point reject){
    if(poses.isEmpty())return null;
    // A gesture can expire before it reaches Android. Verify the cat again in the new frame.
    if (tracked!=null && SystemClock.uptimeMillis()-lastSeen<1000) {
      int left=last.x-tracked.patch.w/2, top=last.y-tracked.patch.h/2;
      for(int radius:new int[]{0,4,10}) {
        int step=Math.max(1,radius/2);
        for(int dy=-radius;dy<=radius;dy+=step) for(int dx=-radius;dx<=radius;dx+=step) {
          int x=left+dx,y=top+dy;
          if(x<0 || y<0 || x+tracked.patch.w>WIDTH || y+tracked.patch.h>720) continue;
          if(reject!=null && Math.abs(last.x+dx-reject.x)<20 && Math.abs(last.y+dy-reject.y)<17) continue;
          if(tracked.matches(pixels,x,y)) return remember(tracked,last.x+dx,last.y+dy);
        }
      }
    }
    tracked=null;
    long end=SystemClock.uptimeMillis()+15;
    do{
      Pose pose=poses.get(next);
      int w=pose.patch.w,h=pose.patch.h;
      int guardX=pose.needsLandmark ? pose.landmark.w/2-w/2+1 : 0;
      int guardY=pose.needsLandmark ? pose.landmark.h/2-h/2+1 : 0;
      int startY=Math.max(Math.max(40,row),guardY);
      for(int y=startY,stop=Math.min(721-h-guardY,startY+36);y<stop;y+=2){
        for(int x=guardX;x<=WIDTH-w-guardX;x+=2){
          if(!pose.anchors(pixels,y*WIDTH+x))continue;
          // Each two-pixel grid cell covers the four possible integer origins.
          for(int yy=Math.max(0,y-1);yy<=Math.min(720-h,y+1);yy++) for(int xx=Math.max(0,x-1);xx<=Math.min(WIDTH-w,x+1);xx++){
            int cx=xx+w/2,cy=yy+h/2;
            if(reject!=null && Math.abs(cx-reject.x)<20 && Math.abs(cy-reject.y)<17)continue;
            if(pose.matches(pixels,xx,yy)){ advancePose(); return remember(pose,cx,cy); }
          }
        }
      }
      row=startY+36;
      if(row>720-h-guardY) advancePose();
    }while(SystemClock.uptimeMillis()<end);
    return null;
  }

  private Point remember(Pose pose,int x,int y) {
    tracked=pose;
    last=new Point(x,y);
    lastSeen=SystemClock.uptimeMillis();
    return last;
  }
}
