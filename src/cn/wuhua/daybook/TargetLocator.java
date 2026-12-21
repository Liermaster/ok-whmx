package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Measure a template and its click in the same coordinate system.
 * A match which competes with a distant copy is an unknown result. */
final class TargetLocator {
  enum State { PRESENT, ABSENT, UNKNOWN }
  static final class Hit {
    final Point center;
    final double strength;
    Hit(Point p,double score){center=p;strength=score;}
  }
  static Hit find(Vision v, Vision.Patch patch,Point expected,int rx,int ry,double floor){
    int left=Math.max(0,expected.x-patch.w/2-rx),right=Math.min(1280-patch.w,expected.x-patch.w/2+rx);
    int top=Math.max(0,expected.y-patch.h/2-ry),bottom=Math.min(720-patch.h,expected.y-patch.h/2+ry);
    int x0=-1,y0=-1;
    double best=floor,second=-1;
    for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){
      double s=patch.score(v.pixels,x,y);
      if(s<floor-.045)continue;
      boolean separate=x0>=0&&(Math.abs(x-x0)>Math.max(8,patch.w/3)||Math.abs(y-y0)>Math.max(8,patch.h/3));
      if(s>best){
        if(separate)second=Math.max(second,best);
        x0=x;y0=y;best=s;
      }else if(separate)second=Math.max(s,second);
    }
    if(x0<0||best-second<.035)return null;
    return new Hit(new Point(x0+patch.w/2,y0+patch.h/2),best);
  }
  static final class Marks {
    private final TrialScreen screen;
    private Bitmap frame;
    private int margin;
    private final Map<String,Point> shifts=new HashMap<>();
    Marks(TrialScreen s){screen=s;}
    Point offset(String key,int tolerance){
      Vision v=screen.v;
      if(v.image!=frame||margin!=v.rightMargin()){shifts.clear();frame=v.image;margin=v.rightMargin();}
      String cache=key+"/"+tolerance;
      if(shifts.containsKey(cache))return shifts.get(cache);
      if(!screen.refs.containsKey(key))return null;
      int normal=screen.error(key,0,0),best=normal;
      Point hit=normal<=tolerance?new Point():null;
      // A broad solid button can overlap its old site after the caption moves.
      // Search for a better match even when the old position still passes.
      if(normal>5){
        for(int dy=-12;dy<=12;dy+=6)for(int dx=-18;dx<=18;dx+=6){
          int e=screen.error(key,dx,dy);
          if(e<=tolerance&&e<best){hit=new Point(dx,dy);best=e;}
        }
      }
      if(normal<=tolerance&&normal-best<4)hit=new Point();
      shifts.put(cache,hit);
      return hit;
    }
    Point at(String key,int x,int y,int px,int py,int tolerance){
      Point d=offset(key,tolerance);
      if(d==null)return null;
      if(screen.refs.containsKey("trialSection"))return screen.edge(x+d.x,y+d.y,px,py);
      return screen.v.anchored(x+d.x,y+d.y,px,py);
    }
  }
}