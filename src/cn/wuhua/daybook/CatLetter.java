package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;

/** The letter slides vertically before settling. Its paper, cat-specific message
 * and red confirmation must agree. A reward on its own never counts as a catch. */
final class CatLetter {
  private static final Rect BODY=new Rect(603,126,1046,432);
  private static final Rect BUTTON=new Rect(686,396,960,597);

  private static boolean paper(Vision v){
    int rows=0;
    for(int y:new int[]{218,268,316,355,414}){
      int pale=0;
      for(int x=660;x<1000;x+=16){
        int c=v.pixels[v.middleY(y)*1280+v.middleX(x)];
        if(Math.min(Color.red(c),Math.min(Color.green(c),Color.blue(c)))>136)pale++;
      }
      if(pale>=14)rows++;
    }
    return rows>=3;
  }
  private static boolean red(Vision v,int x,int y){
    if(!Vision.ALL.contains(x,y))return false;
    int c=v.pixels[y*1280+x],r=Color.red(c);
    return r>=99&&r-Color.green(c)>39&&r-Color.blue(c)>39;
  }
  private static boolean band(Vision v,Point p){
    int d=Math.round(48*v.unitX());
    return p!=null&&v.controlArea(BUTTON).contains(p.x,p.y)
        &&red(v,p.x-d,p.y)&&red(v,p.x+d,p.y);
  }
  static boolean likely(Runner r)throws Exception{
    Vision v=r.v;
    if(!paper(v))return false;
    if(r.has("catLetter")||r.has("catLetterOk"))return true;
    for(int y=421;y<=561;y+=9)if(band(v,v.middle.at(824,y)))return true;
    return false;
  }
  static boolean message(Runner r)throws Exception{
    if(!paper(r.v))return false;
    if(r.has("catLetter"))return true;
    // Recover an animation offset or a non-standard aspect without relying on
    // the single small text template or a generic confirmation alone.
    return r.first(r.v.controlArea(BODY),"帮我找到了猫","谢谢你找到","感谢信")!=null;
  }
  static Point button(Runner r)throws Exception{
    Vision v=r.v;
    Rect area=v.controlArea(BUTTON);
    Point p=v.match("catLetterOk",area);
    if(p==null)p=r.first(area,"=确认","=领取","=确定","=收下");
    return band(v,p)?p:null;
  }
  static boolean collect(Runner r)throws Exception{
    if(!likely(r)||!message(r))return false;
    long epoch=r.svc.focusEpoch,deadline=r.elapsed()+15000,again=0;
    int attempts=0;
    Point prior=null;
    long layout=r.v.layoutVersion;
    r.progress("抓猫 · 核对感谢信和领取按钮");
    while(r.elapsed()<deadline){
      r.svc.check(r.token);
      if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
      boolean letter=message(r);
      if(!letter&&r.rewardVisible()){
        if(attempts==0)throw new Exception("感谢信尚未确认，未将其他奖励计为抓猫");
        r.dismissReward();
        if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
        return true;
      }
      Point hit=letter?button(r):null;
      if(attempts<2&&hit!=null&&layout==r.v.layoutVersion
          &&ScreenGeometry.close(prior,hit,5)&&r.elapsed()>=again){
        r.navigationDeferred=false;
        r.checkedNavigate(hit);
        if(!r.navigationDeferred){
          attempts++;
          again=r.elapsed()+1800;
          r.log("抓猫 · 已核对感谢信，等待奖励画面");
        }
        prior=null;
      }else prior=hit;
      layout=r.v.layoutVersion;
      r.sleep(160);r.watch();
    }
    throw new Exception("抓猫 · 已看到感谢信，未确认奖励到账，未重复搜猫");
  }
}
