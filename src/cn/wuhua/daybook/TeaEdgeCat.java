package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Color;

/** A tea-room cat can peek over the bottom edge before its eyes are visible. */
final class TeaEdgeCat {
  private static final float[] SCALES={1f,.95f,1.05f,.9f,1.1f,.85f,1.15f,.8f,1.2f,.75f,1.25f,.7f,1.35f,.65f,1.45f};
  private static boolean red(int c){
    int r=Color.red(c),g=Color.green(c),b=Color.blue(c);
    return r>73&&r-g>=35&&r-b>=26&&Math.abs(g-b)<28;
  }
  private static boolean nearRed(int[] p,int x,int y){
    for(int j=-1;j<=1;j++){
      int start=1280*(y+j)+x;
      for(int i=-2;i<=2;i++)if(red(p[start+i]))return true;
    }
    return false;
  }
  private static boolean edge(int[] p,int x,int y,float sx,float sy){
    // The outer ear leans out while the inner ear is upright.
    int tall=0,pair=0;
    for(int d=-21;d<=6;d+=3){
      int row=y+Math.round(d*sy);
      if(nearRed(p,x+Math.round(.29f*d*sx),row))tall++;
      if(nearRed(p,x+Math.round((49-.06f*d)*sx),row))pair++;
    }
    if(tall<8||pair<7)return false;
    int fur=0,dark=0,spines=0;
    for(int dy=14;dy<=26;dy+=4){
      int row=(y+Math.round(dy*sy))*1280;
      for(int dx=10;dx<=43;dx+=4){
        int c=p[row+x+Math.round(dx*sx)],r=Color.red(c),g=Color.green(c);
        if(r>49&&r<143&&r-g>=4&&r-g<=30&&Math.abs(g-Color.blue(c))<=14)fur++;
      }
    }
    if(fur<28)return false;
    // The dark tail runs down from the back of the head. Its red ridges
    // distinguish this silhouette from decorative trim and clothing.
    for(int dx=-45;dx<=-18;dx+=3){
      int col=x+Math.round(dx*sx),top=Math.round(15-dx*.27f);
      if(nearRed(p,col,y+Math.round(top*sy)))spines++;
      int c=p[(y+Math.round((top+7)*sy))*1280+col];
      if(Color.red(c)<82&&Color.green(c)<60&&Color.blue(c)<74&&Color.red(c)>Color.green(c)+6)dark++;
    }
    return dark>=6&&spines>=2;
  }
  static Point locate(int[] p,float ratio,Point reject){
    if(!Float.isFinite(ratio)||ratio<.5f||ratio>2f)return null;
    for(int y=594;y<706;y++){
      for(int x=3;x<1277;x++){
        int at=y*1280+x;
        if(!red(p[at])||!red(p[at+1])||!red(p[at-1])||!red(p[at-2560]))continue;
        for(float scale:SCALES){
          float sy=scale*ratio;
          if(y+Math.round(36*sy)>=720||y+Math.round(78*sy)<720||
              x<56*scale+4||x+56*scale+4>=1280)continue;
          for(int sign:new int[]{1,-1}){
            float sx=sign*scale;
            if(!red(p[at+Math.round(49*sx)])||!edge(p,x,y,sx,sy))continue;
            int tx=x+Math.round(26*sx),ty=y+Math.round(22*sy);
            if(reject!=null&&Math.abs(tx-reject.x)<30&&Math.abs(ty-reject.y)<24)continue;
            return new Point(tx,ty);
          }
        }
      }
    }
    return null;
  }
}
