package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Coordinates in scene units. The right end of the list follows the buttons,
 * the left end follows the name panel. Neither the column count nor the origin
 * can be derived from the width alone. Re-measure after every scroll. */
final class TrialGrid {
  final TrialScreen s;
  final List<Integer> columns=new ArrayList<>(), rows=new ArrayList<>();
  int ok,cancel,scrollbar,first;
  TrialGrid(TrialScreen s){this.s=s;}
  int light(int x,int y){
    int c=s.color(x,y);
    return Color.red(c)+Color.green(c)+Color.blue(c);
  }
  // A pair of bright marks on contrasting buttons, below the scrolling region.
  // Locate both independently so a glint or a disabled tick cannot submit.
  int find(String key,int lo,int hi){
    int best=255,at=Integer.MIN_VALUE,firstHit=Integer.MIN_VALUE;
    for(int dx=lo;dx<=hi;dx+=3){
      int error=s.error(key,dx,0);
      if(error<=24){
        if(firstHit!=Integer.MIN_VALUE&&dx-firstHit>18)return Integer.MIN_VALUE;
        if(firstHit==Integer.MIN_VALUE)firstHit=dx;
      }
      if(error<best){best=error;at=dx;}
    }
    return best<=24?at:Integer.MIN_VALUE;
  }
  boolean locate(){
    if(!s.refs.containsKey("tick"))return false;
    int extra=Math.round(640/s.v.unitX()-640);
    int lo=-extra-22,hi=extra+40;
    int tick=find("tick",lo,hi);
    if(tick==Integer.MIN_VALUE)return false;
    int cross=find("rosterCancel",tick-10,tick+11);
    if(cross==Integer.MIN_VALUE)return false;
    ok=789+tick;cancel=607+cross;
    if(!s.has("rules")&&!s.has("title")&&find("filter",lo,hi)==Integer.MIN_VALUE)return false;
    // The repeated dark gutters are much more stable than any particular face.
    List<Integer> peaks=new ArrayList<>();
    int from=415-extra,to=Math.min(1260+extra,ok+123);
    int start=-1,last=-1;
    for(int x=from;x<=to;x++){
      int count=0;
      for(int y=137;y<580;y+=4)if(light(x,y)>104)count++;
      if(count>=31){if(start<0)start=x;last=x;}
      if(start>=0&&(x-last>=4||x==to)){
        if(last-start>=67&&last-start<=100)peaks.add((start+last+1)/2);
        start=-1;
      }
    }
    // Fit the measured pitch from right to left. Ignore artwork to the left
    // of the first uninterrupted sequence. Never infer missing cells.
    for(int i=peaks.size()-1;i>=0;i--){
      int x=peaks.get(i);
      if(columns.isEmpty()){
        if(Math.abs(x-ok-50)>65)continue;
      }else if(Math.abs(columns.get(0)-x-110)>8)break;
      columns.add(0,x);
    }
    if(columns.size()<2)return false;
    first=columns.get(0);
    scrollbar=columns.get(columns.size()-1)+60;
    if(scrollbar>=1275+extra)return false;
    start=-1;
    for(int y=123;y<=613;y++){
      int filled=0;
      for(int x:columns){
        int bright=0;
        for(int i=-32;i<=32;i+=8)if(light(x+i,y)>84)bright++;
        if(bright>=5)filled++;
      }
      if(y<613&&filled>=1){if(start<0)start=y;last=y;}
      else if(start>=0&&(y-last>=3||y==613)){
        if(last-start>=76&&last-start<=98&&last<611)rows.add((start+last+1)/2);
        start=-1;
      }
    }
    return !rows.isEmpty()&&ok>columns.get(0)&&ok<scrollbar;
  }
  Point button(boolean confirm){return s.pos(confirm?ok:cancel,660);}
}
