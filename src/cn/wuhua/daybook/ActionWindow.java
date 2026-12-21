package cn.wuhua.daybook;

import android.graphics.Point;

/** An active-time budget for one transition. Never replays a submitted order. */
final class ActionWindow {
  private final Runner runner;
  private final long duration;
  private long started, epoch;
  private int repeat,restarts;
  private Point previous;
  ActionWindow(Runner r,long ms){
    runner=r;duration=ms;started=r.elapsed();epoch=r.svc.focusEpoch;
  }
  void check(String label)throws Exception{
    runner.svc.check(runner.token);
    long now=runner.elapsed();
    if(epoch!=runner.svc.focusEpoch){
      if(++restarts>3)throw new Runner.PageTimeout(label+"窗口变化过多");
      epoch=runner.svc.focusEpoch;started=now;previous=null;repeat=0;
    }
    if(now-started>=duration)throw new Runner.PageTimeout(label);
  }
  void navigation(Point at,String label,int max)throws Exception{
    check(label);
    if(previous==null||Math.abs(previous.x-at.x)>12||Math.abs(previous.y-at.y)>12)repeat=0;
    previous=new Point(at.x,at.y);
    if(++repeat>max)throw new Exception(label+"连续 "+max+" 次无变化，已停止重复操作");
  }
  static int quantity(Runner r,int wanted,int limit,Runner.ScreenButton panel,android.graphics.Rect counter,
                      Point plus,Point minus)throws Exception{
    return quantity(r,wanted,limit,panel,counter,plus,minus,null);
  }
  static int tea(Runner r,int wanted,TeaShelf shelf)throws Exception{
    return quantity(r,wanted,99,shelf::selected,null,null,null,shelf);
  }
  private static int quantity(Runner r,int wanted,int limit,Runner.ScreenButton panel,android.graphics.Rect counter,
                              Point plus,Point minus,TeaShelf shelf)throws Exception{
    if(wanted<1||wanted>limit)throw new Exception("份数超出范围");
    ActionWindow budget=new ActionWindow(r,25000);
    int previous=-1,stable=0,lastSent=-1,noChange=0,adjustments=0;
    long settle=0,layout=r.v.layoutVersion,epoch=r.svc.focusEpoch;
    Point lastCard=null;
    while(true){
      r.watch();budget.check("已选份数");
      Point card=panel.read();
      if(layout!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!ScreenGeometry.close(card,lastCard,5)){
        if(shelf==null&&layout!=r.v.layoutVersion)throw new Exception("数量面板重排，请重新核对");
        previous=-1;stable=0;layout=r.v.layoutVersion;epoch=r.svc.focusEpoch;
      }
      lastCard=card;
      if(card!=null&&shelf!=null){
        counter=shelf.counter(card.x);
        plus=shelf.adjust(card.x,1);minus=shelf.adjust(card.x,-1);
      }
      if(card==null||Math.abs(card.x-counter.centerX())>7||r.elapsed()<settle){stable=0;continue;}
      int n=shelf==null?r.number(counter):shelf.quantity(card.x);
      if(n<1||n>limit){stable=0;continue;}
      stable=n==previous?stable+1:1;previous=n;
      if(stable<2)continue;
      if(n==wanted)return n;
      noChange=n==lastSent?noChange+1:0;
      if(noChange>=2||++adjustments>Math.min(limit+2,12))
        throw new Exception("份数停在 "+n+"，未达到 "+wanted+"，未提交");
      lastSent=n;
      r.navigate(n<wanted?plus:minus);
      settle=r.elapsed()+1100;stable=0;
    }
  }
}