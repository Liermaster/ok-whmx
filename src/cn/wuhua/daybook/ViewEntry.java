package cn.wuhua.daybook;

import android.graphics.Point;

/** Only for opening a non-consuming view. Never use for a toggle, quantity,
 * purchase, gift, promotion, battle, or an operation that can spend resources. */
final class ViewEntry {
  private ViewEntry(){}
  static boolean open(Runner r,String label,Point initial,int delay,
      Runner.ScreenButton source,Runner.PageProof destination,boolean settleFirst)throws Exception{
    return open(r,label,initial,delay,source,destination,settleFirst,6,220);
  }
  static boolean open(Runner r,String label,Point initial,int delay,
      Runner.ScreenButton source,Runner.PageProof destination,boolean settleFirst,
      int transitionFrames,int interval)throws Exception{
    if(initial==null||!Vision.ALL.contains(initial.x,initial.y))return false;
    long epoch=r.svc.focusEpoch,start=r.wallTime(),layout=r.v.layoutVersion;
    int window=r.svc.shotWindowId,display=r.svc.shotDisplay;
    Point previous=initial,ready=settleFirst?null:initial;
    int tries=0,misses=0,stable=0;
    long due=0;
    for(int frame=0;frame<13+transitionFrames&&r.wallTime()-start<26000;frame++){
      r.svc.check(r.token);
      if(ready!=null){
        if(epoch!=r.svc.focusEpoch||window!=r.svc.shotWindowId||display!=r.svc.shotDisplay)
          throw new DailyService.ScreenChanged();
        if(tries>=3)return false;
        tries++;
        r.navigationDeferred=false;
        r.navigationAcknowledged=false;
        r.progress((tries==1?"正在打开":"重新打开")+label);
        r.navigate(ready);
        due=r.elapsed()+(r.navigationDeferred?0:Math.max(1500,delay));
        r.sleep(r.navigationDeferred?210:delay);
        previous=null;ready=null;stable=0;
      }else r.sleep(interval);
      r.watch();
      if(epoch!=r.svc.focusEpoch||window!=r.svc.shotWindowId||display!=r.svc.shotDisplay)
        throw new DailyService.ScreenChanged();
      if(destination.present()){r.progress("已进入"+label);return true;}
      // On a partial transition wait without tapping, even if the old target
      // coordinates happen to contain another actionable control.
      Point fresh=r.successReward()?null:source.read();
      if(fresh==null||!Vision.ALL.contains(fresh.x,fresh.y)){
        previous=null;stable=0;
        if(++misses>=transitionFrames)return false;
        continue;
      }
      misses=0;
      stable=layout==r.v.layoutVersion&&ScreenGeometry.close(previous,fresh,5)?stable+1:0;
      // A gesture already delivered can still be in the transition queue.
      // Require three consecutive source observations before repeating it.
      int needed=tries>0&&!r.navigationDeferred?2:1;
      if(stable>=needed&&r.elapsed()>=due){
        if(tries>0){
          String reason=r.navigationDeferred?"手势未发出":r.navigationAcknowledged?
              "收到手势回执，仍在原页":"未收到手势回执，仍在原页";
          r.log("导航 · "+label+" 第 "+tries+" 次"+reason+
              (tries<3?"，重新定位到 "+fresh.x+","+fresh.y:"，停止重复点击"));
        }
        ready=fresh;
      }
      previous=fresh;layout=r.v.layoutVersion;
    }
    return false;
  }
}
