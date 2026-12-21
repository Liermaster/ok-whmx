package cn.wuhua.daybook;

import android.graphics.Point;

/** A slow detector may request a new look, but an old position never authorizes
 * a touch on a new image. Only independently re-detected stationary poses can
 * use the longer capture budget. */
final class CatTrack {
  static final int MOVING=190, STILL=320;
  private final int[] patch=new int[81];
  private int hits,x,y;
  private long first,stamp,layout;

  void reset(){hits=0;}

  static int[] header(Vision v){
    int[] row=new int[24*7];
    for(int j=0;j<7;j++)for(int i=0;i<24;i++){
      int x=v.leftX(24+7*i),y=Math.round((14+j*6)*v.unitY());
      row[j*24+i]=v.pixels[y*1280+x];
    }
    return row;
  }
  int observe(Vision v,Point p,long time,boolean stationaryPose){
    if(p==null||!stationaryPose||time<=0||!Vision.ALL.contains(p.x,p.y)){
      reset();return MOVING;
    }
    boolean same=hits>0&&layout==v.layoutVersion&&time>stamp&&time-stamp<=650
        &&Math.abs(p.x-x)<=2&&Math.abs(p.y-y)<=2;
    int diff=0,changed=0,n=0,dark=255,bright=0;
    for(int dy=-4;dy<=4;dy++)for(int dx=-4;dx<=4;dx++){
      int px=p.x+Math.round(dx*4*v.unitX()),py=p.y+Math.round(dy*4*v.unitY());
      if(!Vision.ALL.contains(px,py)){reset();return MOVING;}
      int c=v.pixels[py*1280+px],old=patch[n];
      int l=(c>>8)&255;
      bright=Math.max(bright,l);dark=Math.min(dark,l);
      int d=Math.abs((c>>16&255)-(old>>16&255))+Math.abs(l-(old>>8&255))
          +Math.abs((c&255)-(old&255));
      if(d>66)changed++;
      diff+=d;patch[n++]=c;
    }
    if(bright-dark<35){reset();return MOVING;}
    if(!same||changed>6||diff>n*21){
      x=p.x;y=p.y;layout=v.layoutVersion;first=time;hits=1;
    }else hits++;
    stamp=time;
    return hits>=3&&stamp-first>=300?STILL:MOVING;
  }

  static boolean current(long age,int budget){
    return age>=0&&age<(budget==STILL?STILL:MOVING);
  }
}
