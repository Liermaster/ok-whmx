package cn.wuhua.daybook;

import android.graphics.*;
import java.util.List;

/** The teleport view can pan independently from the HUD and the original move grid. */
final class WinterBlink {
  private final WinterBattle b;
  private final WinterRun w;
  private final Runner r;
  private int pans;
  WinterBlink(WinterBattle battle){b=battle;w=b.w;r=w.r;}

  static boolean active(WinterRun w){
    if(!w.match("actor.A")||!"A".equals(w.identity.active())||w.match("wait")||w.match("confirm")
        ||!w.match("target")&&w.error("f27-button")>30)return false;
    int light=0;
    for(int y=118;y<=474;y+=10)for(int x=198;x<1030;x+=10)
      if(gold(w.s.color(x,y)))light++;
    return light>=64;
  }

  private static boolean gold(int c){
    return Color.red(c)>195&&Color.green(c)>151&&Color.red(c)-Color.blue(c)>97&&Color.green(c)-Color.blue(c)>53;
  }
  private boolean floor(int x,int y){
    int c=b.rgb(x,y),red=Color.red(c),green=Color.green(c),blue=Color.blue(c);
    return red>=113&&red<187&&green>=92&&green<164&&red>green&&red-blue>54&&blue<104;
  }
  private int quality(int x,int y){
    if(!floor(x,y))return 0;
    int dim=0;
    for(int v=-9;v<=9;v+=9)for(int u=-15;u<=15;u+=15)if(floor(x+u,y+v))dim++;
    if(dim<6)return 0;
    int score=0;
    for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
      int edge=0;
      for(int i=0;i<5;i++){
        int u=x+sx*(12+9*i),v=y+sy*(29-5*i);
        if(gold(b.rgb(u,v))||gold(b.rgb(u,v+sy*3))||gold(b.rgb(u,v-sy*3)))edge++;
      }
      if(edge<2)return 0;
      score+=edge;
    }
    return score>=14?score+dim:0;
  }

  Point destination(List<Point> foes){
    if(foes.isEmpty()||foes.size()>6)return null;
    b.axes();
    Point best=null;int max=Integer.MIN_VALUE;
    for(int y=122;y<=563;y+=4)for(int x=157;x<=1054;x+=4){
      if(WinterBattle.underTools(x,y))continue;
      int q=quality(x,y);
      if(q==0)continue;
      Point p=new Point(x,y);
      int covered=0,near=0,distance=0;
      for(Point foe:foes){
        int d=WinterBattle.dist(p,foe);
        if(d==0){covered=-1;break;}
        if(d<=4)covered++;
        if(d<=2)near++;
        distance+=d;
      }
      if(covered<=0)continue;
      int score=covered*600+near*90+q*5-distance*3;
      if(score>max){best=p;max=score;}
    }
    return best;
  }

  boolean select()throws Exception{
    if(!active(w))return false;
    List<Point> foes=b.enemies();
    Point p=destination(foes);
    if(p==null||foes.size()<3&&pans==0){
      if(pans>=2)return false;
      boolean towardEdge=pans==0;
      Point a=w.s.pos(towardEdge?675:410,towardEdge?223:459);
      Point c=w.s.pos(towardEdge?214:659,towardEdge?529:301);
      r.progress("传送 · 移动镜头核对敌方站位");
      r.listDrag(()->active(w),a.x,a.y,c.x,c.y,810);
      pans++;
      r.sleep(830);
      return true;
    }
    long layout=r.v.layoutVersion,epoch=r.svc.focusEpoch;
    r.sleep(240);r.shot();
    if(layout!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!active(w))return false;
    List<Point> after=b.enemies();
    if(foes.size()!=after.size())return false;
    for(Point enemy:foes){
      boolean found=false;
      for(Point other:after)if(ScreenGeometry.close(enemy,other,8)){found=true;break;}
      if(!found)return false;
    }
    b.axes();
    if(quality(p.x,p.y)==0)return false;
    r.log("冬谷 · 已核对传送格，四格内 "+b.density(p,after,4)+" 个可见目标");
    return b.send("A","选",p);
  }
}
