package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.Arrays;

final class SweepRegion {
  private static final String[] CHAPTERS={"来古","汴都","申海","粤州","常安","塞北"};
  private final Runner r;
  private final Vision v;

  SweepRegion(Runner runner) { r=runner; v=r.v; }

  static Rect panel(Vision v) {
    Rect edge=v.anchored(new Rect(912,79,1280,697),1280,360);
    return new Rect(Math.min(912,edge.left),Math.min(79,edge.top),1280,Math.max(697,edge.bottom));
  }

  static Point label(Vision v,String name,Rect area) throws Exception {
    String target=SweepTarget.clean(name);
    for (Ocr.Word w:v.words(area)) {
      String read=SweepTarget.clean(w.text);
      if (read.equals(target) || read.equals("战斗"+target)) return GameReader.center(w);
    }
    return null;
  }

  Point chapterChoice(String name) throws Exception {
    int i=Arrays.asList(CHAPTERS).indexOf(name);
    if (i<0) throw new Exception("关卡章节资料缺失");
    return v.match("sweepChapter"+(i+1),null);
  }

  boolean inChapter(String name) throws Exception {
    return label(v,name,v.layoutArea(new Rect(8,65,383,160)))!=null;
  }

  Point resource() throws Exception {
    Rect map=new Rect(78,0,1280,720);
    Point sign=v.match("sweepResource",null);
    if (sign==null) sign=v.match("sweepResourceNear",null);
    return sign!=null ? sign : label(v,"资源",map);
  }

  void open(String chapter,String name) throws Exception {
    Runner.ScreenButton world=()->r.first(Runner.ALL,"@daditu","大地图");
    r.openPage("执行",()->r.homeScreen()?r.first(Runner.ALL,"@homeExec","@zhixing","=执行"):null,
        world,30000);
    if (!inChapter(chapter)) {
      r.openPage("章节列表",world,()->chapterChoice(chapter),22000);
      r.openPage("进入"+chapter,()->chapterChoice(chapter),
          ()->inChapter(chapter) && chapterChoice(chapter)==null ? new Point() : null,22000);
    }
    // Resource buildings are on different parts of each freely pannable map.
    // Start in the current view. If necessary sweep horizontal strips from a corner.
    long until=r.elapsed()+100000;
    int pans=0, taps=0;
    long nextTap=0;
    while (r.elapsed()<until) {
      r.watch();
      if (label(v,name,panel(v))!=null) return;
      if (!inChapter(chapter)) continue;
      if (r.elapsed()<nextTap) continue;
      Point at=resource();
      if (at!=null) {
        if (++taps>3) break;
        r.navigate(at);
        nextTap=r.elapsed()+1600;
        continue;
      }
      if (pans>=35) break;
      if (pans<3) r.listSwipe(()->inChapter(chapter)&&resource()==null,310,225,1030,595);
      else {
        int n=pans-3;
        if (n%8==7) r.listSwipe(()->inChapter(chapter)&&resource()==null,644,545,644,239);
        else if ((n/8)%2==0) r.listSwipe(()->inChapter(chapter)&&resource()==null,1060,402,295,402);
        else r.listSwipe(()->inChapter(chapter)&&resource()==null,295,402,1060,402);
      }
      pans++;
      r.sleep(360);
    }
    throw new Exception(chapter+"的资源列表未显示「"+name+"」");
  }
}
