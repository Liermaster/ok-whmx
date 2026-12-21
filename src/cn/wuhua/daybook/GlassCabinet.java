package cn.wuhua.daybook;

import android.graphics.Point;

/** The top shelf is tinted glass. The cabinet edge is a scale anchor, not a tap target. */
final class GlassCabinet {
  private static final float[] SCALES={1f,.90f,1.1f,.8f,1.2f,.7f,1.32f,.61f};

  private static boolean grey(int p,int low,int high) {
    int r=p>>16&255,g=p>>8&255,b=p&255;
    return low<=g&&g<=high&&g-r>=7&&g-r<=35&&Math.abs(b-g)<=13;
  }

  private static int eye(int[] a,int i,int w,int h) {
    int peak=0;
    for(int dy=-h;dy<=h;dy++)for(int dx=-w;dx<=w;dx++){
      int c=a[i+1280*dy+dx];
      if(grey(c,140,201))peak=Math.max(peak,c>>8&255);
    }
    return peak;
  }

  // A blink dims both eyes. Only accept this weaker pair with the pink ear.
  private static boolean ear(int[] a,int i,int w,int h) {
    int n=0;
    for(int dy=0;dy<h;dy++)for(int dx=0;dx<w;dx++){
      int c=a[i+1280*dy+dx],r=c>>16&255,g=c>>8&255;
      if(r-g>12&&r-g<53&&g>=93&&g<=135&&Math.abs((c&255)-g)<10&&++n>=3)return true;
    }
    return false;
  }

  static Point locate(int[] a,Point ignore,float ratio) {
    // Find the dark top rail and its lower edge. Reject plain glass without
    // the chin, curled tail, light shelf below the face and a pair of eyes.
    for(int y=40;y<340;y++)for(int x=16;x<1264;x++){
      int top=1280*y+x;
      if((a[top-1280]>>8&255)>63||!grey(a[top+1280],100,155))continue;
      for(float sy:SCALES){
        float sx=sy/ratio;
        if(sx<.41f||sx>1.72f||x+Math.round(47*sx)>=1280||x<Math.round(16*sx))continue;
        int chin=top+Math.round(22*sy)*1280,base=top+Math.round(34*sy)*1280;
        if(!grey(a[chin],95,127)||!grey(a[chin+Math.round(17*sx)],95,127)
            ||!grey(a[base],144,179)||!grey(a[base+Math.round(12*sx)],144,179)
            ||!grey(a[base+Math.round(43*sx)],89,130))continue;
        int mid=top+Math.round(11*sy)*1280,d=Math.round(5*sx);
        if(!grey(a[mid],98,137)||!grey(a[mid+Math.round(14*sx)],99,144))continue;
        int radius=Math.max(1,Math.round(2*sx)),h=Math.round(3*sy);
        int l=eye(a,mid-d,radius,h),r=eye(a,mid+d,radius,h);
        if(Math.min(l,r)<140||Math.abs(l-r)>24)continue;
        if(Math.min(l,r)<156&&!ear(a,top+Math.round(20*sx),Math.round(17*sx),Math.round(9*sy)))continue;
        int cx=x+Math.round(7*sx),cy=y+Math.round(20*sy);
        if(ignore==null||Math.abs(cx-ignore.x)>=20||Math.abs(cy-ignore.y)>=17)return new Point(cx,cy);
      }
    }
    return null;
  }
}
