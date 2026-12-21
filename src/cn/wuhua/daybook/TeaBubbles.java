package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.*;

// A guest's speech balloon animates between one, two and three dots.
// Detect its paper, border and heart together, not a single dark pixel.
final class TeaBubbles {
  static boolean paper(int c){
    int r=c>>16&255,g=c>>8&255,b=c&255;
    return r>184&&g>177&&b>164&&r-b>=-10&&r-b<46;
  }

  private static boolean dot(int c){
    int r=c>>16&255,g=c>>8&255,b=c&255;
    return r>50&&r<143&&g<130&&b<128&&r-g>=-6&&r-g<37&&r-b>=-5&&r-b<41;
  }

  private static int get(Vision v,int x,int y,int dx,int dy){
    int xx=x+Math.round(dx*v.unitX()),yy=y+Math.round(dy*v.unitY());
    if(!Vision.ALL.contains(xx,yy))return 0;
    return v.pixels[yy*1280+xx];
  }

  private static boolean bubble(Vision v,int x,int y){
    int hits=0,edge=0,heart=0;
    for(int sign:new int[]{-1,1}){
      for(int dx=-13;dx<=13;dx+=6)
        if(paper(get(v,x,y,dx,10*sign)))hits++;
      for(int dx=-6;dx<=6;dx+=3){
        int z=get(v,x,y,dx,20*sign);
        if((z>>16&255)-(z&255)>19)edge++;
      }
    }
    if(hits<9||edge<4)return false;
    for(int dy=-36;dy<=-14;dy+=3)for(int dx=-66;dx<=-30;dx+=3){
      int z=get(v,x,y,dx,dy),r=z>>16&255;
      if(r>128&&r-(z>>8&255)>62&&r-(z&255)>58)heart++;
    }
    return heart>=8;
  }

  static List<Point> find(Vision v,Rect floor)throws Exception{
    List<Point> hits=new ArrayList<>(v.find("tea_qipao",floor,14));
    if(!hits.isEmpty())return hits;
    for(int y=floor.top;y<floor.bottom;y+=2){
      for(int x=floor.left;x<floor.right;){
        if(!dot(v.pixels[1280*y+x])){x++;continue;}
        int start=x;
        while(x<floor.right && dot(v.pixels[1280*y+x]))x++;
        if(x-start<3||x-start>11)continue;
        int cx=(x+start-1)/2;
        if(!paper(get(v,cx,y,-6,0))||!paper(get(v,cx,y,0,7))||!paper(get(v,cx,y,0,-7)))continue;
        cx+=Math.round(12*v.unitX());
        if(!floor.contains(cx,y))continue;
        boolean duplicate=false;
        for(Point p:hits)if(Math.abs(p.x-cx)<26&&Math.abs(p.y-y)<21)duplicate=true;
        if(!duplicate&&bubble(v,cx,y))hits.add(new Point(cx,y));
        if(hits.size()==14)return hits;
      }
    }
    return hits;
  }
}
