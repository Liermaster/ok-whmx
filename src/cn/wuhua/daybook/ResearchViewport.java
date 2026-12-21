package cn.wuhua.daybook;

import android.graphics.*;

/** Locate a fixed-layout research panel inside a full-bleed game window. */
final class ResearchViewport {
  private static final String[][] LANDMARKS = {
    {"map","mapExit"}, {"draft","cardOK"}, {"award","awardConfirm"},
    {"swapPage","swapPlus","swapDone","swapLeave"}, {"swapPick","listName0","listName1","listName2","listName3","listName4","listName5"},
    {"eventAction","rest","repair","import","enemy","elite","finalEvent","exchange"},
    {"join","joinPlus","joinOK"}, {"bossList","bossNeighbor","bossListPortrait"},
    // The selected difficulty changes the tab artwork. Locate the panel first,
    // even if the game has preselected Easy and all four slots are still empty.
    {"bossPortrait","bossSlots","bossAction","bossPanel","bossName"},
    {"bossPanel","bossDifficulty"}, {"direction","pojunDir","directionWheel"},
    {"rosterMark","roster","rosterFilters","counter"}, {"prep","prepareStart","quick"}, {"battleHud","onDuty","standBy"},
    {"stats","statsOK"}, {"success","rollEnd"}, {"hub","hubStart"}, {"theme","enterTheme"}
  };
  private final ResearchScreen refs;
  private final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
  private Bitmap sample;
  private int[] pixels;
  private int previous = 1;
  private final PanelSearch search=new PanelSearch();

  ResearchViewport(ResearchScreen refs) { this.refs = refs; }

  Rect locate(Bitmap frame, Rect game) throws Exception {
    refs.splitMap = false;
    float unit = Math.min(game.width() / 1280f, game.height() / 720f);
    int w = Math.round(1280 * unit), h = Math.round(720 * unit);
    if (game.width() - w <= 3 && game.height() - h <= 3) return game;
    if (sample == null) {
      sample = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
      pixels = new int[1280 * 720];
    }
    Canvas canvas = new Canvas(sample);
    boolean mapHeader = false, mapExit = false;
    for (int i = 0; i < 3; i++) {
      int alignment = (previous + i) % 3;
      int x = game.left + (game.width()-w) * alignment / 2;
      int y = game.top + (game.height()-h) * alignment / 2;
      Rect area = new Rect(x, y, x+w, y+h);
      canvas.drawBitmap(frame, area, Vision.ALL, filter);
      sample.getPixels(pixels, 0, 1280, 0, 0, 1280, 720);
      mapHeader |= atReference("map") && ResearchScreen.mapLit(pixels);
      mapExit |= atReference("mapExit");
      for (String[] group : LANDMARKS) {
        if (!atReference(group[0])) continue;
        for (int j = 1; j < group.length; j++) {
          // Two neighboring labels can both follow one edge of an otherwise
          // expanded page. Require separation along the dimension being cropped.
          Rect a = refs.bounds(group[0]), b = refs.bounds(group[j]);
          int spread = w < game.width() ? Math.abs(a.centerX() - b.centerX())
              : Math.abs(a.centerY() - b.centerY());
          if (spread >= (w < game.width() ? 150 : 95) && atReference(group[j])) {
            previous = alignment;
            return area;
          }
        }
      }
    }
    if(search.prepare(frame,game,w,h)){
      for(String[] group:LANDMARKS){
        Rect a=refs.bounds(group[0]);
        int where=search.offset(refs.patch(group[0]),a.left,a.top,.82);
        if(where<0)continue;
        Rect area=search.candidate(game,w,h,where);
        canvas.drawBitmap(frame,area,Vision.ALL,filter);
        sample.getPixels(pixels,0,1280,0,0,1280,720);
        if(!atReference(group[0]))continue;
        for(int j=1;j<group.length;j++){
          Rect b=refs.bounds(group[j]);
          int delta=w<game.width()?Math.abs(a.centerX()-b.centerX()):Math.abs(a.centerY()-b.centerY());
          if(delta>=(w<game.width()?150:95)&&atReference(group[j]))return area;
        }
      }
    }
    // An expanded board has independently anchored controls. The existing
    // route reader searches horizontally and can pan from this central view.
    if (mapHeader && mapExit) {
      refs.splitMap = true;
      int x = game.left + (game.width()-w)/2, y = game.top + (game.height()-h)/2;
      return new Rect(x,y,x+w,y+h);
    }
    return game;
  }

  private boolean atReference(String key) throws Exception {
    Rect box = refs.bounds(key);
    Vision.Patch patch = refs.patch(key);
    for (int y = Math.max(0, box.top-3); y <= Math.min(720-patch.h, box.top+3); y++)
      for (int x = Math.max(0, box.left-3); x <= Math.min(1280-patch.w, box.left+3); x++)
        if (patch.score(pixels, x, y) >= .82) return true;
    return false;
  }

  void close() {
    search.close();
    if (sample != null) sample.recycle();
  }
}
