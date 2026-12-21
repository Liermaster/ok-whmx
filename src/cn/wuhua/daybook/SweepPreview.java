package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

/** Find the row from the controls themselves. A minimum-count toast can cover the
 * minus sign and the entire number without obscuring either right-hand button. */
final class SweepPreview {
  final Point minus,plus;
  final Rect counter,maximum,confirm,before,after;
  private final float sx,sy;

  private SweepPreview(Point minus,Point plus,float sx,float sy) {
    this.minus=minus;this.plus=plus;this.sx=sx;this.sy=sy;
    counter=area(-174,-23,-88,21);
    maximum=area(25,-29,87,26);
    confirm=area(-131,48,87,114);
    // Keep the arrow out of both OCR crops, even if line detection joined the numbers.
    before=area(-163,-134,-71,-87);
    after=area(-39,-134,49,-87);
  }

  private Rect area(int x1,int y1,int x2,int y2) {
    return new Rect(plus.x+Math.round(x1*sx),plus.y+Math.round(y1*sy),
        plus.x+Math.round(x2*sx),plus.y+Math.round(y2*sy));
  }

  private static SweepPreview row(Runner r,boolean allowCovered) throws Exception {
    Vision v=r.v;
    Point plus=v.match("sutong_plus",new Rect(642,235,1056,448));
    if(plus==null)return null;
    float x=v.unitX(), y=v.unitY();
    Rect left=new Rect(plus.x-309,plus.y-36,plus.x-Math.round(216*x),plus.y+36);
    Point minus=v.match("sutong_minus",left);
    if(minus!=null){
      float measured=(plus.x-minus.x)/261f;
      if(Math.abs(plus.y-minus.y)>7 || measured<x*.91f || measured>1.08f)return null;
      if(Math.abs(measured-1)<Math.abs(measured-x))y=1;
      x=measured;
    }else if(!allowCovered)return null;
    // Measure vertical scaling independently. Some tablets stretch the background
    // but keep the dialog at its original aspect; others also scale the dialog.
    Rect foot=new Rect(plus.x-132,plus.y+Math.round(32*y),plus.x+92,plus.y+120);
    Point tick=v.match("sutong_ok",foot);
    if(tick==null)tick=v.match("duigou1",foot);
    if(tick!=null){
      float measured=(tick.y-plus.y)/79f;
      if(measured>=y*.92f && measured<=1.08f)y=measured;
    }
    SweepPreview p=new SweepPreview(minus,plus,x,y);
    return Vision.ALL.contains(p.confirm)&&Vision.ALL.contains(p.before)?p:null;
  }

  static SweepPreview locate(Runner r) throws Exception {return row(r,false);}

  static Point largest(Runner r) throws Exception {
    SweepPreview p=row(r,true);
    if(p==null || p.ok(r)==null)return null;
    Point hit=r.v.text("最大",p.maximum,true);
    if(hit==null||Math.abs(hit.x-p.maximum.centerX())>11*p.sx||Math.abs(hit.y-p.plus.y)>10*p.sy)return null;
    return hit;
  }

  Point ok(Runner r)throws Exception{
    Point hit=r.v.match("sutong_ok",confirm);
    return hit!=null?hit:r.v.match("duigou1",confirm);
  }

  int digits(Vision v,Rect box)throws Exception{
    if(!Vision.ALL.contains(box))return -1;
    android.graphics.Bitmap crop=android.graphics.Bitmap.createBitmap(v.image,box.left,box.top,box.width(),box.height());
    try{
      String s=v.ocr.line(crop,.32f,sy/sx).trim();
      return s.matches("[0-9]{1,5}")?Integer.parseInt(s):-1;
    }finally{crop.recycle();v.recognized();}
  }
}
