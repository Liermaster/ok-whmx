package cn.wuhua.daybook;

import android.graphics.*;

/** A local coordinate system for controls which move together. OCR results
 * and touches stay in viewport coordinates. Only layout measurements use this
 * class. Never project a detected point twice. */
final class GamePanel {
  final Vision v;
  final int px,py;
  GamePanel(Vision v,int x,int y){this.v=v;px=x;py=y;}
  Point at(int x,int y){return v.anchored(x,y,px,py);}
  int x(int value){return px==0?v.leftX(value):px==1280?v.rightX(value):v.middleX(value);}
  int y(int value){return Math.round(py+(value-py)*v.unitY());}
  int localX(int x){return Math.round((x-x(0))/v.unitX());}
  int localY(int y){return Math.round((y-y(0))/v.unitY());}
  // Measured coordinates already include display inset. Translate offsets only.
  int offsetX(int observed,int distance){return observed+Math.round(distance*v.unitX());}
  Rect strip(int measuredX,int left,int top,int right,int bottom){
    return new Rect(Math.max(0,offsetX(measuredX,left)),Math.max(0,y(top)),
        Math.min(1280,offsetX(measuredX,right)),Math.min(720,y(bottom)));
  }
  int pixel(int x,int y){return v.pixels[y(y)*1280+x(x)];}
  String line(int x,int y,int w,int h)throws Exception{
    return RoleLabel.at(v,x(x),y(y),w,h);
  }
  boolean near(Ocr.Word word,int x,int y,int dx,int dy){
    return Math.abs(word.box.centerX()-x(x))<=Math.ceil(dx*v.unitX())
        && Math.abs(word.box.centerY()-y(y))<=Math.ceil(dy*v.unitY());
  }
  // For legacy pixel classifiers normalise just this pane, never the entire
  // touch surface. Map the classified location back through the same pane.
  int[] sample(){
    if(v.unitX()==1f&&v.unitY()==1f)return v.pixels;
    int[] p=new int[1280*720],cols=new int[1280];
    for(int i=0;i<1280;i++)cols[i]=x(i);
    for(int j=0;j<720;j++){
      int line=y(j)*1280;
      for(int i=0;i<1280;i++)p[1280*j+i]=v.pixels[line+cols[i]];
    }
    return p;
  }
  void click(WeeklyActions a,int x,int y,int wait)throws Exception{
    Point p=at(x,y);a.click(p.x,p.y,wait);
  }
  String label(int x,int y,int dx,int dy)throws Exception{
    String name="";
    Point at=null;
    for(Ocr.Word w:v.words(Vision.ALL))if(near(w,x,y,dx,dy)){
      String read=RoleLabel.key(w.text);
      if(read.isEmpty())continue;
      Point p=ScreenGeometry.inside(w.box);
      if(p==null||at!=null&&(!name.equals(read)||!at.equals(p)))return "";
      at=p;name=read;
    }
    return name;
  }
  // Stabilise a one/two-pixel OCR box wobble only inside a verified control.
  static Point stable(Point observed,Point projected){
    return Math.abs(observed.x-projected.x)<=2&&Math.abs(observed.y-projected.y)<=2?projected:observed;
  }
  static Point exact(Vision v,String text,int x,int y,int dx,int dy)throws Exception{
    String wanted=RoleLabel.key(text);
    Point result=null;
    // Search only the interval swept out by centre and edge layouts. The
    // button's actual text supplies both coordinates, even on a taller tablet.
    Rect zone=v.layoutArea(new Rect(x-dx,y-dy,x+dx,y+dy));
    zone.union(x-dx,y-dy,x+dx,y+dy);
    for(Ocr.Word w:v.words(Vision.ALL)){
      int cx=w.box.centerX(),cy=w.box.centerY();
      if(cx<zone.left||cx>zone.right||cy<zone.top||cy>zone.bottom||
          !wanted.equals(RoleLabel.key(w.text).replace("強化","强化")))continue;
      Point hit=ScreenGeometry.inside(w.box);
      if(hit==null||result!=null&&!result.equals(hit))return null;
      result=hit;
    }
    return result;
  }
}
