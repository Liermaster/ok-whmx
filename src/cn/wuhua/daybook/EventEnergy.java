package cn.wuhua.daybook;

import android.graphics.*;

/** Only event battles opt in. Never submit a purchase or retry an uncertain item use. */
final class EventEnergy {
  private final Runner r;
  private final SweepEnergy read;
  private int balance=-1,cost=-1,previous=-1,used;
  EventEnergy(Runner r){
    this.r=r;
    read=new SweepEnergy(r,0);
  }

  int price(EventBoard.Prep p)throws Exception{
    Point chip=r.v.match("stageCostIcon",r.v.anchored(new Rect(947,610,1170,708),1280,720));
    int n=read.stageCost(chip);
    if(n<0)return p.cost;
    if(p.cost>=0&&n!=p.cost)return -1;
    return n;
  }

  void reset(){balance=cost=-1;}

  // Called on consecutive frames that also have the correct stage and six ordered names.
  boolean stable(EventBoard.Prep p)throws Exception{
    int n=price(p),b=n==0?0:read.balance(false);
    boolean ok=n>=0&&b>=0&&n==cost&&b==balance;
    cost=n;balance=b;
    return ok;
  }

  Point plus()throws Exception{
    Point icon=r.tpl("prepEnergyIcon");
    if(icon==null)return null;
    float sx=r.v.unitX(),sy=r.v.unitY();
    Point center=new Point(icon.x+Math.round(109*sx),icon.y);
    for(int y=-3;y<=3;y++)for(int x=-3;x<=3;x++){
      int hits=0;
      for(int d=-6;d<=6;d++){
        if(white(center.x+x+Math.round(d*sx),center.y+y))hits++;
        if(white(center.x+x,center.y+y+Math.round(d*sy)))hits++;
      }
      if(hits>=22)return center;
    }
    return null;
  }
  private boolean white(int x,int y){
    if(!Vision.ALL.contains(x,y))return false;
    int p=r.v.pixels[1280*y+x];
    return Color.red(p)>145&&Color.green(p)>145&&Color.blue(p)>145;
  }

  boolean refill(String stage)throws Exception{
    if(cost<0||balance<0)throw new Exception("未确认体力或单次消耗，已停止");
    if(cost==0)return false;
    if(previous>=0 && balance<=previous)throw new Exception("用药后体力未增加，未重复使用");
    if(balance>=cost)return false;
    String reason=stage+" 体力不足（当前 "+balance+"，需要 "+cost+"）";
    if(!r.scope.owns(r))throw new Exception(reason+"，当前游戏账号未核实，未使用体力药");
    if(!r.scope.mayUseMedicine(r))throw new Exception(reason+"，未开启使用体力药，已停止");
    if(used>=cost)throw new Exception("用药次数异常，已停止");
    Point open=plus();
    if(open==null)throw new Exception(reason+"，未确认体力补充入口，已停止");
    r.progress(reason+" · 检查体力药");
    r.navigate(open);
    new EventMedicine(r).useOne(stage,balance,cost);
    previous=balance;used++;
    reset();
    return true;
  }
}
