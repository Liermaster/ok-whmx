package cn.wuhua.daybook;

import android.graphics.Point;

/** The board hides the face. Use the two red inner ears, the pattern of
 * stones and the exposed striped tail, in coordinates relative to the ear. */
final class TeaBoardCat {
  private static final int[] DARK={-71,9,-60,10,-82,18,-48,21,-38,22,-26,23,
      -71,29,-60,40,-48,41,-26,43,-15,44,-48,51};
  private static final int[] LIGHT={-71,-1,-60,0,-71,19,-60,20,-15,24,-82,28,
      -48,31,-38,32,-26,33,-15,34,-71,39,-38,42};
  private static final float[] SCALES={1f,.95f,1.05f,.9f,1.1f,.85f,1.15f,.8f,1.2f,
      .75f,1.25f,.7f,1.3f,.65f,1.35f,.6f,1.4f};

  private static boolean red(int c) {
    int r=c>>16&255,g=c>>8&255,b=c&255;
    return r>87 && r-g>=38 && r-b>=31 && Math.abs(g-b)<23;
  }

  private static boolean stones(int[] p,int x,int y,float sx,float sy,int[] marks,boolean white) {
    int n=0;
    for(int i=0;i<marks.length;i+=2){
      int c=p[(y+Math.round(marks[i+1]*sy))*1280+x+Math.round(marks[i]*sx)];
      int g=c>>8&255;
      if(white ? g>175 && (c&255)>146 : g<102 && (c>>16&255)<127)n++;
    }
    return n>=9;
  }

  private static boolean body(int[] p,int x,int y,float sx,float sy) {
    int ear=0,fur=0,tip=0;
    for(int d=-3;d<=3;d++){
      int a=x+Math.round((-26+d)*sx),b=y+Math.round((-10-d)*sy);
      if(red(p[b*1280+a])||red(p[(b+1)*1280+a])||red(p[(b-1)*1280+a]))ear++;
    }
    if(ear<3)return false;
    for(int dy=27;dy<=41;dy+=3)for(int dx=-4;dx<=12;dx+=4){
      int c=p[(y+Math.round(dy*sy))*1280+x+Math.round(dx*sx)];
      int r=c>>16&255,g=c>>8&255;
      if(r>=26&&r<99&&r-g>=8&&g<67&&Math.abs(g-(c&255))<18)fur++;
    }
    if(fur<21)return false;
    for(int dy=37;dy<=50;dy++)for(int dx=-7;dx<=19;dx++){
      if(red(p[(y+Math.round(dy*sy))*1280+x+Math.round(dx*sx)])&&++tip>=3)return true;
    }
    return false;
  }

  static Point locate(int[] p,float ratio,Point reject) {
    if(!Float.isFinite(ratio)||ratio<.5f||ratio>2f)return null;
    for(int y=90;y<640;y++)for(int x=2;x<1278;x++){
      int i=y*1280+x;
      if(!red(p[i]) || !red(p[i-1]) || !red(p[i+1]) || red(p[i-2560]))continue;
      for(float sx:SCALES){
        float sy=sx*ratio;
        if(x<84*sx || x+21*sx>=1280 || y+53*sy>=720)continue;
        if(!body(p,x,y,sx,sy) || !stones(p,x,y,sx,sy,DARK,false)
            || !stones(p,x,y,sx,sy,LIGHT,true))continue;
        int tx=x+Math.round(4*sx),ty=y+Math.round(33*sy);
        if(reject==null||Math.abs(tx-reject.x)>22||Math.abs(ty-reject.y)>18)
          return new Point(tx,ty);
      }
    }
    return null;
  }
}
