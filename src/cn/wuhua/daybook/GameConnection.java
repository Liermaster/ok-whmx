package cn.wuhua.daybook;

import android.graphics.*;
import android.os.SystemClock;

/** Owns the network overlay for an entire run, before any task sees the frame. */
final class GameConnection {
  private long since=-1, paused, nextRetry;
  private int retries,clear;
  int recoveries;

  long elapsed(){
    return (since<0?SystemClock.elapsedRealtime():since)-paused;
  }

  // The hourglass and its caption sit on a dark strip anchored to the bottom.
  // Reject ordinary frames cheaply, especially in the high-rate cat feed.
  static boolean strip(Vision v){
    Rect area=v.anchored(new Rect(464,635,815,684),640,720);
    int dark=0,bright=0,n=0;
    for(int y=area.top;y<area.bottom;y+=2)for(int x=area.left;x<area.right;x+=3){
      int c=v.pixels[y*1280+x];n++;
      if(Color.red(c)<52 && Color.green(c)<84 && Color.blue(c)<90)dark++;
      if(Color.green(c)>160 && Color.red(c)>145)bright++;
    }
    return dark*2>n && bright*140>n;
  }

  static boolean dialog(Vision v){
    Rect area=v.anchored(new Rect(504,374,918,501),640,360);
    int hits=0;
    for(int y=area.top;y<area.bottom;y+=5)for(int x=area.left;x<area.right;x+=6){
      int c=v.pixels[y*1280+x],red=Color.red(c);
      if(red>91 && red-Color.green(c)>47 && red-Color.blue(c)>39 && ++hits>=36)return true;
    }
    return false;
  }

  static boolean loading(Runner r)throws Exception{
    if(!strip(r.v))return false;
    Rect area=r.v.anchored(new Rect(451,623,831,702),640,720);
    StringBuilder words=new StringBuilder();
    for(Ocr.Word w:r.v.words(area))words.append(Vision.norm(w.text));
    String t=words.toString();
    return t.contains("建立通讯") || t.contains("建立通信") || t.contains("正在连接")
        || t.contains("重新连接") || t.contains("正在重连") || t.contains("载入基金会")
        || t.contains("正在重新载入") || t.contains("连接服务器") || t.contains("通讯连接");
  }

  // Never press login, ordinary confirmations or the previous task's button.
  static Point retry(Runner r)throws Exception{
    if(!dialog(r.v))return null;
    Rect buttons=r.v.anchored(new Rect(315,374,965,551),640,360);
    Point p=r.first(buttons,"=重试","=重新连接","=重连");
    if(p==null)return null;
    Rect prompt=r.v.anchored(new Rect(298,179,990,391),640,360);
    return r.first(prompt,"网络连接不佳","网络连接失败","网络连接中断","连接服务器失败",
        "网络异常","网络不稳定","连接超时","通讯失败","与服务器断开","网络连接已断开",
        "服务器连接断开","网络错误","网络环境后再试")!=null?p:null;
  }

  boolean hold(Runner r)throws Exception{
    Point retry=retry(r);
    if(retry==null && !loading(r)){
      if(since<0)return false;
      if(++clear<2){r.sleep(420);return true;}
      paused+=SystemClock.elapsedRealtime()-since;
      since=-1;nextRetry=0;recoveries++;
      r.log("网络已恢复 · 重新核对当前页面");
      return false;
    }
    long now=SystemClock.elapsedRealtime();
    if(since<0){
      since=now;retries=0;
      r.log("网络波动 · "+r.stageTitle+"，暂停操作等待恢复");
    }
    clear=0;
    if(retry!=null && now>=nextRetry){
      if(SweepResult.tapNavigation(r,retry))retries++;
      nextRetry=now+Math.min(12000,2500+retries*1000);
    }
    r.progress(retry==null?"正在建立通讯连接 · 等待恢复":"网络重连中 · 已重试 "+retries+" 次");
    r.sleep(now-since<12000?660:1800);
    return true;
  }
}
