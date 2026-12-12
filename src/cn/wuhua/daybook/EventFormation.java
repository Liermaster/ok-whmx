package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import java.util.regex.*;

/** Activity quick formation, using the names below the cards and selection rails. */
final class EventFormation {
  final Runner r;
  final Vision v;
  final String[] team;
  EventFormation(Runner runner,int tab)throws Exception{
    r=runner;v=r.v;team=EventSquad.read(r.p,tab);
    EventSquad.validate(team);
  }

  // Require one name in each of the six positions, not just the same set.
  boolean matches()throws Exception{
    Rect band=v.anchored(new Rect(9,476,951,526),640,360);
    List<Ocr.Word> labels=v.words(band);
    for(int i=0;i<6;i++){
      Point p=v.anchored(96+i*155,500,640,360);
      String expected=RoleLabel.key(team[i]);
      boolean ok=false;
      for(Ocr.Word a:labels)if(Math.abs(a.box.centerX()-p.x)<36*v.unitX()
          &&expected.equals(RoleLabel.key(a.text)))ok=true;
      if(!ok&&!expected.equals(RoleLabel.at(v,p.x,p.y,140,28)))return false;
    }
    return true;
  }

  private static final Pattern COUNTER=Pattern.compile("([0-6])/6");
  int count()throws Exception{
    Rect row=v.anchored(new Rect(570,670,635,709),640,720);
    Matcher m=COUNTER.matcher(RoleLabel.line(v,row));
    if(!m.find())return -1;
    int n=Integer.parseInt(m.group(1));
    // Both a red commit button and the six-person counter must belong to this page.
    Point p=v.anchored(1158,692,640,720);
    int c=v.pixels[p.y*1280+p.x];
    return Color.red(c)-Color.green(c)>40?n:-1;
  }

  int waitList()throws Exception{
    for(int i=0;i<9;i++){
      r.sleep(i==0?780:400);r.shot();
      int n=count();
      if(n>=0)return n;
    }
    throw new Exception("未确认活动快速编队页，未提交队伍");
  }

  boolean cyan(int x,int y){
    int c=v.pixels[y*1280+x];
    return Color.green(c)>149&&Color.blue(c)>150&&Color.green(c)-Color.red(c)>50;
  }

  boolean rail(int x,int top){
    int hits=0;
    for(int k=0;k<20;k++)if(cyan(x,top+Math.round(k*10*v.unitY())))hits++;
    return hits>=17;
  }

  List<Point> marked(){
    List<Point> out=new ArrayList<>();
    for(int y:new int[]{74,382}){
      Point start=v.anchored(477,y,640,360);
      int min=Math.round(119*v.unitX()),max=Math.round(137*v.unitX());
      for(int x=start.x;x+min<1280;x++){
        if(!rail(x,start.y))continue;
        for(int d=min;d<=max&&x+d<1280;d++){
          if(!rail(x+d,start.y))continue;
          out.add(new Point(x+d/2,start.y+Math.round(103*v.unitY())));
          x+=d+Math.round(8*v.unitX());break;
        }
      }
    }
    return out;
  }

  boolean selected(Point p){
    for(Point q:marked())if(Math.abs(q.x-p.x)<32*v.unitX() && Math.abs(q.y-p.y)<70*v.unitY())return true;
    return false;
  }

  Point locate(String name)throws Exception{
    String wanted=RoleLabel.key(name);
    for(int y:new int[]{333,641}){
      Rect area=v.anchored(new Rect(471,y-25,1280,y+24),640,360);
      area.right=1280;
      List<Ocr.Word> labels=v.words(area);
      for(Ocr.Word a:labels){
        int x=a.box.centerX();
        if(x<area.left+58*v.unitX()||x>1280-58*v.unitX())continue;
        if(!wanted.equals(RoleLabel.key(a.text))&&
            !wanted.equals(RoleLabel.at(v,x,area.centerY(),126,28)))continue;
        return new Point(x,area.centerY()-Math.round(149*v.unitY()));
      }
      // Name detection can miss short labels. Derive the horizontal phase
      // from adjacent complete cards and read the missing strips directly.
      float step=144*v.unitX();
      for(Ocr.Word a:labels){
        int x=a.box.centerX();
        if(x<area.left+65*v.unitX()||x>1280-65*v.unitX())continue;
        for(int k=-6;k<=6;k++){
          int cx=Math.round(x+step*k);
          if(cx<area.left+61*v.unitX()||cx>1280-61*v.unitX())continue;
          if(wanted.equals(RoleLabel.at(v,cx,area.centerY(),126,28)))
            return new Point(cx,area.centerY()-Math.round(149*v.unitY()));
        }
        break;
      }
    }
    return null;
  }

  void toggle(Point p,int before,boolean on)throws Exception{
    if(p==null||selected(p)==on||count()!=before)
      throw new Exception("活动选人状态已变，未提交");
    r.touch(p);
    for(int i=0;i<6;i++){
      r.sleep(i==0?510:335);r.shot();
      if(count()==before+(on?1:-1)&&selected(p)==on)return;
    }
    throw new Exception("未确认活动"+(on?"选中":"撤下")+"第 "+(on?before+1:before)+" 位，未提交");
  }

  int[] sample(){
    int[] a=new int[90];int i=0;
    for(int y=118;y<599;y+=101)for(int x=530;x<1240;x+=40){
      Point p=v.anchored(x,y,640,360);
      a[i++]=Color.green(v.pixels[p.y*1280+p.x]);
    }
    return a;
  }

  static boolean same(int[] a,int[] b){
    int delta=0;
    for(int i=0;i<a.length;i++)delta+=Math.abs(a[i]-b[i]);
    return delta<5*a.length;
  }

  boolean scroll(boolean forward,int n)throws Exception{
    int[] old=sample();
    Point a=v.anchored(1146,394,640,360),b=v.anchored(655,394,640,360);
    r.drag(forward?a.x:b.x,a.y,forward?b.x:a.x,b.y,925);
    r.sleep(960);r.shot();
    int[] previous=sample();
    for(int i=0;i<8;i++){
      r.sleep(310);r.shot();
      int[] next=sample();
      if(same(previous,next)&&count()==n)return !same(old,next);
      previous=next;
    }
    throw new Exception("活动选人列表尚未稳定，未提交");
  }

  void selectAll(int n)throws Exception{
    // Existing members normally occupy the first columns. Never clear by
    // guessed indices. The cyan outline and the counter must both change.
    while(n>0){
      List<Point> current=marked();
      if(current.isEmpty())throw new Exception("未找到原队伍的选中标记，未提交");
      current.sort(Comparator.comparingInt(p->p.x*1000+p.y));
      toggle(current.get(current.size()-1),n,false);n--;
    }
    boolean forward=true;
    for(String name:team){
      r.progress("主动编队 · 第 "+(n+1)+" 位 · "+name);
      Point p=locate(name);
      int ends=0;
      for(int moves=0;p==null&&moves<50;moves++){
        if(!scroll(forward,n)){
          if(++ends==2)break;
          forward=!forward;
        }
        p=locate(name);
      }
      if(p==null)throw new Exception("未找到器者「"+name+"」，未提交活动编队");
      toggle(p,n,true);n++;
    }
    if(count()!=6)throw new Exception("未确认选满 6 人，未提交");
  }

  Point entry()throws Exception{
    if(GameConnection.loading(r)||GameConnection.retry(r)!=null)return null;
    if(new TrialScreen(r).error("eventEdit",0,0)<17)return v.anchored(859,657,640,720);
    return r.first(v.anchored(new Rect(767,594,951,699),640,720),"=快速编队");
  }

  void arrange()throws Exception{
    Point entry=entry();
    if(entry==null)throw new Exception("未确认快速编队按钮，未开战");
    r.navigate(entry);
    selectAll(waitList());
    r.submit(v.anchored(1188,690,640,720));
    r.sleep(1050);
  }
}
