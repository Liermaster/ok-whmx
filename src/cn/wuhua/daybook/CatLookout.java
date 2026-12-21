package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;

/** Prepare a clear camera view before starting the room's long observation. */
final class CatLookout {
  final String landmark;
  final int targetX;
  final boolean hall;
  private long nextCheck, nextHeart, verifyAt;
  private int adjustments, missing, heartTaps, scanPass, offCenter;
  private Point lastBubble;
  private long avoidUntil;
  private boolean ready, gaveUp;

  CatLookout(int room) {
    hall = room == 2;
    landmark = hall ? "catHallPlanter" : "catOfficeView";
    targetX = hall ? 223 : 413;
  }

  // The tassel stays on the planter when the cat disappears. Require the face as well.
  static Point planterCat(Vision v) throws Exception {
    Point tassel = v.match("catHallPlanter", null);
    if (tassel == null) return null;
    int x = tassel.x - Math.round(85*v.unitX());
    return v.match("catHallSleepingFace", new Rect(x-39, tassel.y-34, x+39, tassel.y+34));
  }

  static boolean applies(int room) { return room == 0 || room == 2; }

  private static boolean red(int c) {
    int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
    return r >= 175 && r - g > 47 && r - b > 22;
  }

  private static boolean cream(int c) {
    int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
    return r > 193 && g > 174 && b > 145 && r-g >= -2 && r-g < 28 && g-b >= 0 && g-b < 48;
  }

  private static boolean gold(int c) {
    int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
    return r > 145 && g > 122 && r-g > 4 && r-g < 40 && g-b > 15 && g-b < 66;
  }

  private static final int[][] PAPER = {{-20,-23},{20,-21},{-31,-4},{30,0},{-27,9},{25,12},{-20,19},{2,22},{15,20}};
  private static final int[][] BORDER = {{-13,-29},{0,-29},{12,-29},{-36,0},{35,-4},{9,28}};
  private static final int[][] HEART = {{-13,-6},{-8,0},{0,-9},{0,3},{10,3},{10,10},{-14,6}};
  private static final int[][][] OFFSETS = offsets();

  private static int[][][] offsets() {
    int[][][] result = new int[3][3][];
    float[] scales = {1f, .86f, 1.13f};
    int[][][] samples = {PAPER, BORDER, HEART};
    for (int s=0; s<scales.length; s++) for (int k=0; k<samples.length; k++) {
      result[s][k] = new int[samples[k].length];
      for (int j=0; j<samples[k].length; j++) {
        int[] p = samples[k][j];
        result[s][k][j] = 1280*Math.round(p[1]*scales[s]) + Math.round(p[0]*scales[s]);
      }
    }
    return result;
  }

  static Point heart(int[] pixels) {
    return heart(pixels, null);
  }

  private static Point heart(int[] pixels, Point avoid) {
    for (int y=82; y<681; y+=3) for (int x=42; x<1238; x+=3) {
      int at = y*1280+x;
      if (!red(pixels[at])) continue;
      if (avoid != null && Math.abs(x-avoid.x)<32 && Math.abs(y-avoid.y)<26) continue;
      for (int[][] samples : OFFSETS) {
        int paper=0, border=0, hearts=0;
        if (!cream(pixels[at+samples[0][7]])) continue;
        for (int d : samples[0]) if (cream(pixels[at+d])) paper++;
        if (paper < 7) continue;
        for (int d : samples[1]) if (gold(pixels[at+d])) border++;
        if (border < 3) continue;
        for (int d : samples[2]) if (red(pixels[at+d])) hearts++;
        if (hearts >= 5) return new Point(x,y);
      }
    }
    return null;
  }

  // Called only after the cat and reward detectors had a chance to handle this frame.
  // A drag invalidates all furniture positions and motion history.
  boolean prepare(Runner r, CatFinder finder, boolean align) throws Exception {
    long now = SystemClock.uptimeMillis();
    if (now < nextCheck) return !ready;
    if (now >= nextHeart && heartTaps < 16) {
      Point bubble = heart(r.v.pixels, now < avoidUntil ? lastBubble : null);
      nextHeart = now + (bubble == null ? 850 : 330);
      if (bubble != null) {
        r.v.recognized();
        r.progress("清理挡住猫位的好感气泡");
        r.navigate(bubble);
        if(r.navigationDeferred){nextCheck=now+200;return true;}
        lastBubble = bubble;
        avoidUntil = now + 1100;
        heartTaps++;
        nextCheck = nextHeart;
        return true;
      }
    }
    if (!align || gaveUp || (ready && now < verifyAt)) return false;
    Point mark = r.tpl(landmark);
    int hallGoal = Math.round(targetX * r.v.unitX());
    boolean planterVisible = hall && mark != null && mark.x >= hallGoal-12;
    if (ready) {
      verifyAt = now + 1500;
      boolean moved = hall ? !planterVisible : mark != null && Math.abs(targetX-mark.x) > 32;
      offCenter = moved ? offCenter+1 : 0;
      if (offCenter < 2) return false;
      ready = false;
      offCenter = 0;
      adjustments = 0;
    }
    // Quickly expose the neighbouring floor on both sides before parking at the reference.
    // Furniture or the end of the room may limit one of these short sweeps.
    if (hall || mark == null) scanPass = 2;
    int goal = targetX + (scanPass == 0 ? 125 : scanPass == 1 ? -125 : 0);
    if (scanPass < 2 && mark != null && (adjustments >= 2 || Math.abs(goal-mark.x) <= 18)) {
      scanPass++;
      adjustments = 0;
      nextCheck = now + 150;
      return true;
    }
    if (hall ? planterVisible : scanPass == 2 && mark != null && Math.abs(targetX-mark.x) <= 18) {
      ready = true;
      verifyAt = now + 1500;
      r.progress("已对准指定视角，守候猫出现");
      return false;
    }
    if (adjustments >= 9) {
      gaveUp = true;
      r.log("抓猫 · 指定视角未能对准，短扫当前视野后重新定位");
      return false;
    }
    // If a landmark is off screen, search to either side before concluding it is absent.
    int delta;
    if (hall) delta = mark == null ? 250 : Math.max(38, hallGoal-mark.x);
    else delta = mark == null ? (++missing <= 2 ? 260 : missing <= 6 ? -260 : 260)
        : Math.max(-320, Math.min(320, goal-mark.x));
    int track = adjustments++ % 2 == 0 ? 138 : 160;
    r.progress("扫过房间并对准守候视角");
    try{
      r.drag(645,track,645+delta,track,390);
    }catch(FrameGuard.SlideBusy|FrameGuard.NotSent busy){
      if(busy instanceof FrameGuard.NotSent){
        r.watch();
        if(CompanyDoors.title(r,hall?2:0)==null)throw busy;
      }
      nextCheck=SystemClock.uptimeMillis()+300;
      return true;
    }
    finder.resetView();
    nextHeart = 0;
    avoidUntil = 0;
    nextCheck = SystemClock.uptimeMillis()+320;
    return true;
  }

  boolean aligned() { return ready; }
  boolean unavailable() { return gaveUp; }
}
