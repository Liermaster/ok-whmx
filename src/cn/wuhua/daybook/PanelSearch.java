package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Search the free axis of a fixed-layout panel inside a wider/taller scene.
 * A proposed offset is accepted only after a second, separated anchor matches. */
final class PanelSearch implements AutoCloseable {
  private Bitmap extended;
  private int[] pixels;
  private int width,height;
  private boolean wide;
  private final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);
  boolean prepare(Bitmap frame,Rect game,int w,int h){
    if(w<=0||h<=0)return false;
    wide=game.width()-w>game.height()-h;
    width=wide?Math.round(game.width()*1280f/w):1280;
    height=wide?720:Math.round(game.height()*720f/h);
    if(width<1280||height<720||width>3200||height>1440)return false;
    if(extended==null||extended.getWidth()!=width||extended.getHeight()!=height){
      close();extended=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
      pixels=new int[width*height];
    }
    new Canvas(extended).drawBitmap(frame,game,new Rect(0,0,width,height),filter);
    extended.getPixels(pixels,0,width,0,0,width,height);
    return true;
  }
  int offset(Vision.Patch ref,int x,int y,double floor){
    int max=wide?width-1280:height-720;
    double best=floor,other=0;int found=-1;
    for(int d=0;d<=max;d++)for(int drift=-2;drift<=2;drift++){
      int l=x+(wide?d:drift),t=y+(wide?drift:d);
      if(l<0||t<0||l+ref.w>width||t+ref.h>height)continue;
      double score=ref.score(pixels,l,t,width);
      if(score>best){if(found>=0&&Math.abs(found-d)>9)other=Math.max(other,best);best=score;found=d;}
      else if(found>=0&&Math.abs(found-d)>9)other=Math.max(other,score);
    }
    return best-other>.035?found:-1;
  }
  Rect candidate(Rect game,int w,int h,int offset){
    int x=game.left+(wide?Math.round(offset*w/1280f):0);
    int y=game.top+(wide?0:Math.round(offset*h/720f));
    x=Math.min(x,game.right-w);y=Math.min(y,game.bottom-h);
    return new Rect(x,y,x+w,y+h);
  }
  public void close(){if(extended!=null)extended.recycle();extended=null;pixels=null;}
}