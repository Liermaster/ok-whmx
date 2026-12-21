package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.*;
import java.io.InputStream;

/** Short-lived poses on the high platform. Panning moves the exhibit horizontally.
 * Compare features in the same frame, never tap the display label or an empty shelf. */
final class HallCat {
  private final Vision.Patch eyes, sleeping, ledge;
  private static final float[] SIZES={1.92f,2.15f,1.71f,2.42f,1.53f,1.35f,1.17f,1f,.85f,2.72f,3f};

  HallCat(Context c)throws Exception {
    try(InputStream in=c.getAssets().open("cat-sites/scene-25.png")){
      Bitmap base=BitmapFactory.decodeStream(in);
      Bitmap face=Bitmap.createBitmap(base,44,57,17,13);
      eyes=new Vision.Patch(face);
      face.recycle();
      base.recycle();
    }
    sleeping=load(c,"20.png");
    ledge=load(c,"scene-20.png");
  }

  private static Vision.Patch load(Context c,String name)throws Exception{
    try(InputStream in=c.getAssets().open("cat-sites/"+name)){
      Bitmap b=BitmapFactory.decodeStream(in);
      Vision.Patch p=new Vision.Patch(b);
      b.recycle();
      return p;
    }
  }

  private static int light(int z) {
    return ((z>>16&255)+2*(z>>8&255)+(z&255))/4;
  }

  private static double score(Vision.Patch p,int[] frame,int x,int y,float sx,float sy){
    int w=Math.round(p.w/2*Math.abs(sx)),h=Math.round(p.h/2*sy);
    if(x<w||x+w>=1280||y<h||y+h>=720)return -1;
    float s=0,sq=0,dot=0;
    int delta=0;
    for(int i=0;i<p.n;i++){
      int xx=x+Math.round((p.x[i]-p.w/2)*sx);
      int yy=y+Math.round((p.y[i]-p.h/2)*sy);
      int z=frame[yy*1280+xx],l=light(z);
      s+=l;sq+=l*l;dot+=l*(p.lum[i]-p.mean);
      delta+=Math.abs((z>>16&255)-p.r[i])+Math.abs((z>>8&255)-p.g[i])+Math.abs((z&255)-p.b[i]);
    }
    double energy=p.variance*(sq-s*s/p.n);
    return energy<=1?-1:.76*dot/Math.sqrt(energy)+.24*(1-delta/(p.n*330.));
  }

  private static boolean rejected(Point reject,int x,int y) {
    return reject!=null && Math.abs(x-reject.x)<28 && Math.abs(y-reject.y)<21;
  }

  // A running cat has two small bright crescents against a much darker muzzle.
  // Verify the pupil pattern and cheek on the same side before predicting the body.
  private static final float[] HEIGHTS={1f,1.25f,1.45f,.82f,1.65f};
  private static int minLight(int[] p,int at,int radius){
    int low=255;
    for(int j=-radius;j<=radius;j++)
      low=Math.min(low,light(p[at+j]));
    return low;
  }

  private Point peeking(int[] f,int x,int y,int gap,float ratio,Point reject){
    int cx=x+gap/2;
    for(int dir=-1;dir<=1;dir+=2){
      int body=cx+dir*gap*2;
      if(body<8||body>=1272||rejected(reject,body,y))continue;
      int c=f[y*1280+body];
      if(light(c)<68||light(c)>167||Math.abs((c>>16&255)-(c&255))>48)continue;
      for(int ds=-1;ds<=1;ds++){
        float sx=(gap+ds)/8f;
        if(sx<.75f||cx<15*sx||cx>=1280-15*sx)continue;
        // At the turn, the far eye is a thin, nearly horizontal reflection.
        // Check the dark pupils, the curved outer highlight, the nose edge
        // and the long shadow under the cheek, independently of eyelid tilt.
        int near=cx-dir*gap/2, far=cx+dir*gap/2;
        if(gap>=9 && gap<=21 && light(f[y*1280+near])>173 &&
            light(f[y*1280+far])>173 && light(f[y*1280+cx-dir*gap])<68 &&
            light(f[y*1280+cx+dir*gap])>=90 && light(f[y*1280+cx])<106){
          for(float height:HEIGHTS){
            float h=sx*height*ratio;
            int eye=(y+Math.round(2.6f*h))*1280;
            int chin=(y+Math.round(8*h))*1280;
            int rim=far+dir*Math.round(2*sx);
            int brow=(y-Math.round(3*h))*1280;
            if(minLight(f,eye+near,2)<52 && minLight(f,eye+far,2)<89 &&
                light(f[eye+rim])>144 && light(f[eye+near-dir*gap/2])<65 &&
                light(f[chin+near])<61 && light(f[chin+far])<72 &&
                light(f[chin+body])<76 && light(f[brow+far])>=87 &&
                light(f[brow+far])<160 && light(f[brow+near])<116 &&
                light(f[brow+body])>=82 && light(f[brow+body])<164)
              return new Point(cx+dir*gap,y);
          }
        }
        for(float height:HEIGHTS){
          float sy=sx*ratio*height;
          int cy=y+Math.round(2*sy);
          int under=(cy+Math.round(6*sy))*1280+cx;
          if(light(f[under])>100 || light(f[under-dir*gap/2])>100)continue;
          int eyeRow=cy*1280;
          // Turning at the end of the ledge can hide the lower eyelids.
          // A pair of dark pupils, two highlights and the edge of the
          // muzzle must then all be present. A bright label alone fails.
          boolean pupils=minLight(f,eyeRow+x,3)<75 && minLight(f,eyeRow+x+gap,3)<95 &&
              light(f[eyeRow+cx-dir*gap])<88 && light(f[eyeRow+cx+dir*gap])>80 &&
              light(f[under])<61 && light(f[under-dir*gap/2])<61;
          for(int dy=-2;dy<=2;dy++)for(int dx=-1;dx<=1;dx++){
            double match=score(eyes,f,cx+dx,cy+dy,dir*sx,sy);
            if(match>=.835||pupils&&match>=.775)
              return new Point(body,cy+dy);
          }
        }
      }
    }
    return null;
  }

  // With eyes closed, a dark silhouette alone is ambiguous. Require its
  // lighter back, dark underside AND the adjacent shelf at the same scale.
  private static final float[] BACK_HEIGHTS={1f,1.25f};
  private Point asleep(int[] f,int x,int y,float ratio,Point reject) {
    if(rejected(reject,x,y))return null;
    for(float sx:SIZES)for(float stretch:BACK_HEIGHTS){
      float sy=sx*ratio*stretch;
      if(x<Math.round(40*sx)||x+Math.round(40*sx)>=1280)continue;
      if(light(f[(y-Math.round(7*sy))*1280+x])<93 ||
          light(f[(y+Math.round(4*sy))*1280+x])>62 ||
          light(f[y*1280+x-Math.round(14*sx)])<56 ||
          light(f[(y-Math.round(4*sy))*1280+x+Math.round(21*sx)])<118)continue;
      if(score(sleeping,f,x,y,sx,sy)<.72)continue;
      for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++)
        if(score(sleeping,f,x+dx,y+dy,sx,sy)>=.89 &&
           score(ledge,f,x+dx,y+dy,sx,sy)>=.80)
          return new Point(x+dx,y+dy);
    }
    return null;
  }

  Point locate(int[] f,float ratio,Point reject){
    // Only walk across bright runs in the platform band. Use the measured
    // spacing of the two eye whites to choose the face scale.
    if(!Float.isFinite(ratio)||ratio<.55f||ratio>2f)ratio=1f;
    for(int y=152;y<425;y++){
      int prev=-100,width=0;
      int row=1280*y;
      for(int x=1;x<1279;){
        while(x<1279&&light(f[row+x])<156)x++;
        int left=x;
        while(x<1279&&light(f[row+x])>=156)x++;
        int len=x-left;
        if(len>=2&&len<=16&&width>=2&&width<=16&&left-prev>=2){
          int first=prev-(width+1)/2,gap=(left+x-1)/2-first;
          if(gap>=6 && gap<=24 && light(f[row+first+gap/2])<120 &&
              light(f[row+first-1280*4])<159 && light(f[row+first+gap-1280*4])<159){
            Point p=peeking(f,first,y,gap,ratio,reject);
            if(p!=null)return p;
          }
        }
        prev=x;width=len;
      }
    }
    for(int y=152;y<425;y+=2)for(int x=2;x<1278;x+=2){
      int at=y*1280+x,l=light(f[at]);
      if(l<30||l>72||light(f[at-1280*5])<l+22)continue;
      Point p=asleep(f,x,y,ratio,reject);
      if(p!=null)return p;
    }
    return null;
  }
}
