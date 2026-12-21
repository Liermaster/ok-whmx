package cn.wuhua.daybook;

import android.graphics.*;
import java.io.InputStream;

/** Align the six-column stock grid using its home icon and selected category. */
final class StockViewport implements AutoCloseable {
  final Vision.Patch home;
  private final PanelSearch search=new PanelSearch();
  final int group;
  final Rect lastGame = new Rect(), panel = new Rect();
  final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
  Bitmap sample;
  int[] pixels;

  StockViewport(Runner r, int group) throws Exception {
    this.group = group;
    try (InputStream in = r.svc.getAssets().open("images/stockHome.png")) {
      Bitmap image = BitmapFactory.decodeStream(in);
      home = new Vision.Patch(image);
      image.recycle();
    }
  }

  Rect locate(Bitmap frame, Rect game) {
    // Keep the last placement only as a candidate; the panel can slide inside one window.
    if (!game.equals(lastGame)) { panel.setEmpty(); lastGame.set(game); }
    float unit = Math.min(game.width()/1280f, game.height()/720f);
    int w = Math.round(1280*unit), h = Math.round(720*unit);
    if (game.width()-w <= 3 && game.height()-h <= 3) return game;
    if (sample == null) {
      sample = Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);
      pixels = new int[1280*720];
    }
    Canvas canvas = new Canvas(sample);
    for(int alignment:new int[]{-1,1,0,2,3}){
      Rect area;
      if(alignment==-1){
        if(panel.isEmpty()||!game.contains(panel))continue;
        area=new Rect(panel);
      }else if(alignment==3){
        if(!search.prepare(frame,game,w,h))continue;
        int off=search.offset(home,219,12,.91);
        if(off<0)continue;
        area=search.candidate(game,w,h,off);
      }else{
        int x=game.left+(game.width()-w)*alignment/2,y=game.top+(game.height()-h)*alignment/2;
        area=new Rect(x,y,x+w,y+h);
      }
      canvas.drawBitmap(frame, area, Vision.ALL, filter);
      sample.getPixels(pixels,0,1280,0,0,1280,720);
      if (!StockShelf.selectedTab(pixels,group)) continue;
      for (int iy=9; iy<=15; iy++)
        for (int ix=216; ix<=222; ix++)
          if (home.score(pixels,ix,iy) >= .91) {
            panel.set(area);
            return panel;
          }
    }
    return game;
  }

  public void close() {
    search.close();
    if (sample != null) sample.recycle();
  }
}
