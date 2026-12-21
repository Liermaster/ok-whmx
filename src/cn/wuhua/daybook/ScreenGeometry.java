package cn.wuhua.daybook;

import android.graphics.*;

/** Insets are measured separately; a plain one-sided bar is not a centred letterbox. */
final class ScreenGeometry {
  private static int edge(Bitmap b,boolean vertical,boolean far){
    int extent=vertical?b.getHeight():b.getWidth();
    int step=Math.max(1,extent/360),depth=0;
    int dark=0;
    while(depth<extent*.42){
      int lit=Vision.litSamples(b,!vertical,far?1:0,depth);
      if(lit>1)break;
      if(lit==0)dark++;
      depth+=step;
    }
    if(depth<Math.max(4,extent/240)||depth>=extent*.42||dark*4*step<depth*3)return 0;
    while(depth>0&&Vision.litSamples(b,!vertical,far?1:0,depth-1)>1)depth--;
    int hits=0;
    for(int i=0;i<4;i++){
      if(Vision.litSamples(b,!vertical,far?1:0,depth+step*i)>=10)hits++;
    }
    return hits>=3?depth:0;
  }

  static Rect content(Bitmap b,Rect original){
    int w=b.getWidth(),h=b.getHeight();
    if(w<320||h<180)return original;
    int l=edge(b,false,false),r=edge(b,false,true);
    int t=edge(b,true,false),d=edge(b,true,true);
    if(l+r+t+d==0)return original;
    Rect fit=new Rect(l,t,w-r,h-d);
    if(fit.width()<fit.height()||fit.width()<320||fit.height()<180)return original;
    // Opposing seams and an independent edge pair support small floating windows.
    // Never force equal insets, even for differences smaller than a scan step.
    if(t>0&&d>0)return fit;
    if(w<h)return original;
    if(l>0&&r>0)return fit;
    if(fit.width()<w*.55||fit.height()<h*.55)return original;
    if((l+r)>0&&(t+d)>0)return fit;
    double ratio=(double)fit.width()/fit.height();
    for(double a:new double[]{16./9,16./10,4./3,18./9,19.5/9,20./9,21./9})
      if(Math.abs(ratio-a)<.009)return fit;
    // Arbitrary ratios with only one edge require a full-width, sharp transition.
    boolean columns=l+r>0;
    int far=r+d>0?1:0,depth=l+r+t+d;
    // With a single very large margin the other side may be offscreen (for
    // example a panned room). A sharp seam alone cannot prove a resize.
    if(depth*3>(columns?w:h))return original;
    if(Vision.litSamples(b,columns,far,depth-1)==0&&
        Vision.litSamples(b,columns,far,depth)>=19&&Vision.litSamples(b,columns,far,depth+2)>=19)return fit;
    return original;
  }

  // A patterned mat may be offset, and may frame a non-16:9 game.
  private static boolean mat(Bitmap b,boolean columns,int depth){
    int cross=columns?b.getHeight():b.getWidth(),dark=0;
    for(int i=1;i<=24;i++){
      if(i>=9&&i<=16)continue;
      int p=columns?b.getPixel(depth,i*cross/25):b.getPixel(i*cross/25,depth);
      int hi=Math.max(Color.red(p),Math.max(Color.green(p),Color.blue(p)));
      int lo=Math.min(Color.red(p),Math.min(Color.green(p),Color.blue(p)));
      if(hi<62&&hi-lo<=14)dark++;
    }
    return dark>=14;
  }
  private static int seam(Bitmap b,boolean columns,boolean far,int extra){
    int extent=columns?b.getWidth():b.getHeight(),step=Math.max(1,extent/360);
    int depth=0;
    while(depth<extra&&mat(b,columns,far?extent-1-depth:depth))depth+=step;
    if(depth<Math.max(5,step*2)||depth>=extra)return -1;
    while(depth>0&&!mat(b,columns,far?extent-depth:depth-1))depth--;
    // Reject a line or decoration crossing an otherwise dark scene.
    for(int i=1;i<=3;i++){
      int d=depth+i*step;
      if(d>=extent||mat(b,columns,far?extent-1-d:d))return -1;
    }
    // JPEG chroma may bleed into the last border pixel. Find the strongest
    // adjacent-line transition locally, independently for each edge.
    int best=depth,score=0;
    int cross=columns?b.getHeight():b.getWidth();
    for(int d=Math.max(2,depth-step);d<=Math.min(extent-2,depth+step);d++){
      int edge=far?extent-d:d,n=0;
      for(int j=1;j<=32;j++){
        int pos=j*cross/33;
        int a=columns?b.getPixel(edge-1,pos):b.getPixel(pos,edge-1);
        int bgr=columns?b.getPixel(edge,pos):b.getPixel(pos,edge);
        int contrast=Math.abs(Color.red(a)-Color.red(bgr))+Math.abs(Color.green(a)-Color.green(bgr))
            +Math.abs(Color.blue(a)-Color.blue(bgr));
        n+=Math.min(195,contrast);
      }
      if(n>score){score=n;best=d;}
    }
    return best;
  }
  static Rect patterned(Bitmap b,Rect original){
    int w=b.getWidth(),h=b.getHeight();
    if(w<h||h<300)return original;
    int l=seam(b,true,false,w*2/5),r=seam(b,true,true,w*2/5);
    int t=seam(b,false,false,h*2/5),d=seam(b,false,true,h*2/5);
    boolean sides=l>0&&r>0,ends=t>0&&d>0;
    if(!sides&&!ends)return original;
    // A nested video or a dim transition can have outer margins on all
    // sides, but a trustworthy seam on only one axis. Cropping one pair
    // alone would change the aspect and invalidate the other axis.
    if(sides&&!ends&&mat(b,false,1)&&mat(b,false,h-2))return original;
    if(ends&&!sides&&mat(b,true,1)&&mat(b,true,w-2))return original;
    Rect fit=new Rect(sides?l:0,ends?t:0,sides?w-r:w,ends?h-d:h);
    if(fit.width()<fit.height()||fit.width()<w*.5||fit.height()<h*.5)return original;
    // A fade to black or lone dark region in the scenery is insufficient.
    // Count strong transitions across the measured span of each paired edge.
    if(sides&&(!separated(b,fit,true,false)||!separated(b,fit,true,true)))return original;
    if(ends&&(!separated(b,fit,false,false)||!separated(b,fit,false,true)))return original;
    return fit;
  }
  private static boolean separated(Bitmap b,Rect fit,boolean columns,boolean far){
    int edge=columns?(far?fit.right:fit.left):(far?fit.bottom:fit.top);
    int start=columns?fit.top:fit.left,span=columns?fit.height():fit.width();
    int hits=0;
    for(int i=1;i<=32;i++){
      int at=start+span*i/33;
      int a=columns?b.getPixel(edge-2,at):b.getPixel(at,edge-2);
      int c=columns?b.getPixel(edge+1,at):b.getPixel(at,edge+1);
      if(Math.abs(Color.red(a)-Color.red(c))+Math.abs(Color.green(a)-Color.green(c))
          +Math.abs(Color.blue(a)-Color.blue(c))>=91)hits++;
    }
    return hits>=16;
  }
  static boolean close(Point a,Point b,int tolerance){
    return a!=null&&b!=null&&Math.abs(a.x-b.x)<=tolerance&&Math.abs(a.y-b.y)<=tolerance;
  }
  static Rect visible(Rect box){
    Rect area=new Rect(box);
    return area.intersect(Vision.ALL)?area:new Rect();
  }
  // Measured locations are already in frame space. Do not re-project them.
  static Point inside(Rect box){
    Rect area=visible(box);
    if(area.width()<5||area.height()<5||area.width()*area.height()<box.width()*box.height()*.90)return null;
    return new Point(area.centerX(),area.centerY());
  }
}