package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import java.io.InputStream;
import java.util.ArrayList;

/** Look for an exposed part of the cat near the office installation. */
final class CatCover {
  private final OfficeCatEars ears;
  private final ArrayList<CatFinder.Sprite> fragments = new ArrayList<>();
  private final int[] reference, summed;
  private final int referenceW, referenceH;
  private final boolean[] blocked = new boolean[1280*720];
  private int originX, originY;
  private Rect area;
  private int next;

  CatCover(Context c) throws Exception {
    ears = new OfficeCatEars(c);
    try (InputStream in=c.getAssets().open("images/resonanceCover.png")) {
      Bitmap image=BitmapFactory.decodeStream(in);
      referenceW=image.getWidth();
      referenceH=image.getHeight();
      reference=new int[referenceW*referenceH];
      summed=new int[(referenceW+1)*(referenceH+1)];
      image.getPixels(reference,0,referenceW,0,0,referenceW,referenceH);
      image.recycle();
    }
    Matrix flip = new Matrix();
    flip.setScale(-1, 1);
    for (String name : new String[]{"catPeekEyes","catPeekCheek","catPeekTail"}) {
      try (InputStream in = c.getAssets().open("images/" + name + ".png")) {
        Bitmap original = BitmapFactory.decodeStream(in);
        for (float scale : new float[]{1f,.78f,1.23f,.62f}) {
          Bitmap image = Bitmap.createScaledBitmap(original,Math.round(original.getWidth()*scale),
              Math.round(original.getHeight()*scale),true);
          fragments.add(new CatFinder.Sprite(image));
          Bitmap mirror = Bitmap.createBitmap(image,0,0,image.getWidth(),image.getHeight(),flip,true);
          fragments.add(new CatFinder.Sprite(mirror));
          mirror.recycle();
          if (image != original) image.recycle();
        }
        original.recycle();
      }
    }
  }

  void reset() {
    area = null;
    java.util.Arrays.fill(blocked,false);
  }
  boolean active() { return area != null; }

  Point anchor(Vision v) throws Exception {
    Point front = v.match("resonanceFront",null);
    if (front == null) {
      Point tree = v.match("resonanceGarden",null);
      if (tree != null) front = new Point(tree.x-4,tree.y+69);
    }
    if (front == null) {
      // The character and its heart bubble can cover both the console face and the garden.
      Point kiosk = v.match("resonanceKiosk",null);
      if (kiosk != null) front = new Point(kiosk.x+104,kiosk.y+154);
    }
    if (front != null) {
      originX=front.x-182;
      originY=front.y-132;
      area = new Rect(Math.max(0,front.x-158),Math.max(42,front.y-163),
          Math.min(1280,front.x+197),Math.min(720,front.y+96));
    }
    return front;
  }

  Point exposedPart(int[] pixels, Point rejected) {
    if (area == null) return null;
    markForeground(pixels);
    Point ear = ears.find(pixels,originX+182,originY+132,rejected);
    if (tapVisible(pixels,ear)) return ear;
    long end = SystemClock.uptimeMillis()+11;
    do {
      CatFinder.Sprite shape = fragments.get(next);
      next = (next+1)%fragments.size();
      Point p = shape.search(pixels,area,rejected,.94);
      if (tapVisible(pixels,p)) return p;
      p = partlyHidden(shape.patch,pixels,rejected);
      if (tapVisible(pixels,p)) return p;
    } while (SystemClock.uptimeMillis()<end);
    return null;
  }

  private void markForeground(int[] pixels) {
    int stride=referenceW+1;
    for(int y=0;y<referenceH;y++){
      int total=0, dest=(y+1)*stride+1;
      for(int x=0;x<referenceW;x++,dest++){
        int xx=originX+x, yy=originY+y;
        if(xx>=0 && xx<1280 && yy>=0 && yy<720){
          int at=yy*1280+xx, ref=reference[y*referenceW+x], p=pixels[at];
          int delta=Math.abs((p>>16&255)-(ref>>16&255))+Math.abs((p>>8&255)-(ref>>8&255))
              +Math.abs((p&255)-(ref&255));
          blocked[at]=(ref>>>24)>190 && delta<55;
          if(blocked[at])total++;
        }
        summed[dest]=summed[dest-stride]+total;
      }
    }
  }

  private int coverage(int x,int y,int w,int h) {
    int l=Math.max(0,x-originX),t=Math.max(0,y-originY);
    int r=Math.min(referenceW,x+w-originX),b=Math.min(referenceH,y+h-originY);
    if(r<=l || b<=t)return 0;
    int stride=referenceW+1;
    return summed[b*stride+r]-summed[t*stride+r]-summed[b*stride+l]+summed[t*stride+l];
  }

  private Point partlyHidden(Vision.Patch p,int[] pixels,Point rejected) {
    int xmin=Math.max(0,originX-p.w+3), xmax=Math.min(1280-p.w,originX+referenceW-3);
    int ymin=Math.max(42,originY-p.h+3), ymax=Math.min(720-p.h,originY+referenceH-3);
    int size=p.w*p.h;
    for(int y=ymin;y<=ymax;y+=3) for(int x=xmin;x<=xmax;x+=3){
      int hidden=coverage(x,y,p.w,p.h);
      if(hidden<size*.08 || hidden>size*.88 || visibleScore(p,pixels,x,y,false)<.59)continue;
      for(int dy=Math.max(ymin,y-2);dy<=Math.min(ymax,y+2);dy++){
        for(int dx=Math.max(xmin,x-2);dx<=Math.min(xmax,x+2);dx++){
          if(visibleScore(p,pixels,dx,dy,true)<.954)continue;
          Point hit=visibleTap(p,pixels,dx,dy);
          if(hit!=null && (rejected==null || Math.abs(hit.x-rejected.x)>=20 || Math.abs(hit.y-rejected.y)>=17))
            return hit;
        }
      }
    }
    return null;
  }

  private double visibleScore(Vision.Patch p,int[] pixels,int x,int y,boolean strict) {
    int n=0,observed=0,close=0,err=0;
    double s=0,t=0,ss=0,tt=0,st=0;
    for(int i=0;i<p.n;i++){
      int at=(y+p.y[i])*1280+x+p.x[i];
      if(blocked[at])continue;
      int z=pixels[at],r=z>>16&255,g=z>>8&255,b=z&255;
      observed++;
      int difference=Math.abs(r-p.r[i])+Math.abs(g-p.g[i])+Math.abs(b-p.b[i]);
      // Furniture edges can sway or shift slightly with perspective. Limit how much evidence
      // may be discarded and still require contrast among the remaining cat pixels.
      if(difference>98) {
        if(observed>=12 && n<observed*.42)return 0;
        continue;
      }
      n++;
      err+=difference;
      if(difference<46)close++;
      double a=p.lum[i],v=(r+2*g+b)*.25;
      s+=a;t+=v;ss+=a*a;tt+=v*v;st+=a*v;
    }
    if(n<Math.max(16,p.n/6) || observed>p.n*.94)return 0;
    if(strict ? (n<observed*.86 || close<observed*.76) : n<observed*.60)return 0;
    double v1=ss-s*s/n,v2=tt-t*t/n;
    if(v1<n*46 || v2<n*46)return 0;
    return .72*(st-s*t/n)/Math.sqrt(v1*v2)+.28*(1-err/(330.*n));
  }

  private Point visibleTap(Vision.Patch p,int[] pixels,int x,int y) {
    int best=Integer.MAX_VALUE,bx=-1,by=-1;
    for(int i=0;i<p.n;i++){
      int xx=x+p.x[i],yy=y+p.y[i],at=yy*1280+xx;
      if(blocked[at] || xx<1 || xx>=1279 || yy<1 || yy>=719 ||
          blocked[at-1] || blocked[at+1] || blocked[at-1280] || blocked[at+1280])continue;
      int z=pixels[at],r=z>>16&255,g=z>>8&255,b=z&255;
      if(r>147 || g>125 || b>140)continue;
      int color=Math.abs(r-p.r[i])+Math.abs(g-p.g[i])+Math.abs(b-p.b[i]);
      if(color>60)continue;
      int rank=color+Math.abs(p.x[i]-p.w/2)+Math.abs(p.y[i]-p.h/2);
      if(rank<best){best=rank;bx=xx;by=yy;}
    }
    return bx<0 ? null : new Point(bx,by);
  }

  boolean tapVisible(int[] pixels, Point p) {
    if (p == null || area == null || !area.contains(p.x,p.y)) return p != null;
    if(blocked[p.y*1280+p.x])return false;
    int z = pixels[p.y*1280+p.x], red = z>>16&255, green = z>>8&255, blue = z&255;
    // A predicted body center can fall on the silver housing or the blue ornament.
    return red < 160 && green < 137 && blue < 148 && red >= green-7 && blue <= red+12;
  }
}
