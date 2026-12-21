package cn.wuhua.daybook;

import android.graphics.*;

/** Read the visible destination again after every navigation. Never use a
 * blind Back, switch the account or press a general-purpose confirmation. */
final class WinterEntry {
  final WinterRun w;
  final Runner r;
  WinterEntry(WinterRun run){w=run;r=w.r;}
  boolean training(){return w.match("trainingSide")&&w.match("valleyText");}
  boolean season(){
    return w.match("seasonTitle")&&w.match("seasonReward")&&
        (w.match("seasonBook")||w.match("seasonAlt")||w.match("seasonStart"));
  }
  boolean rewardPanel(){return w.match("prizeHeading")&&w.match("prizeCorner");}
  boolean notified(){
    if(!w.onBoard()||!w.match("prizeGate"))return false;
    int count=0;
    for(int x=1015;x<1054;x+=2)for(int y=71;y<105;y+=2){
      Point p=r.v.anchored(x,y,1280,0);
      int c=r.v.pixels[p.y*1280+p.x],red=Color.red(c);
      if(red>155&&red-Color.green(c)>68&&red-Color.blue(c)>51)count++;
    }
    return count>=13;
  }
  boolean claimAll(){
    if(!rewardPanel()||w.error("claimText")>20)return false;
    int gold=0;
    for(int x=445;x<987;x+=30){
      int c=w.s.color(x,549);
      if(Color.red(c)>162&&Color.green(c)>98&&Color.red(c)>Color.green(c)+23&&Color.green(c)>Color.blue(c)+48)gold++;
    }
    return gold>=11;
  }
  String claim()throws Exception{
    if(!rewardPanel()){
      if(!notified())return "";
      r.sleep(330);r.shot();if(!notified())return "";
      r.progress("核对竞赛奖励");
      w.press(991,130,1280,0);
      w.await("竞赛奖励面板",15,this::rewardPanel);
    }
    r.sleep(450);r.shot();
    if(!rewardPanel())throw new Exception("奖励面板已变化，未领取");
    boolean sent=false,received=false,closed=false;
    if(claimAll()){
      r.sleep(320);r.shot();
      if(!claimAll())throw new Exception("全部领取按钮变化，未点击");
      r.progress("竞赛奖励 · 全部领取");
      r.submit(w.s.pos(721,549));
      sent=true;
    }
    int dismiss=0;
    for(int i=0;i<34;i++){
      r.sleep(410);r.shot();
      if(w.prize()&&dismiss<2){
        r.sleep(570);r.shot();
        if(w.prize()){
          received=true;dismiss++;
          w.press(1120,555,1280,720);
        }
        continue;
      }
      if(w.onBoard()){
        if(sent&&!received&&notified())throw new Exception("竞赛奖励仍有红点，未重复提交");
        String note=sent?(received?"已确认奖励到账":"竞赛奖励红点已清除"):"没有可领取奖励";
        if(notified())note+="，红点仍在，请复核";
        r.log("冬谷 · "+note);
        return " · "+note;
      }
      if(!closed&&rewardPanel()&&(!sent||received||(i>4&&!claimAll()))){
        r.sleep(200);r.shot();
        if(rewardPanel()){
          closed=true;
          w.tap(1162,364);
        }
      }
    }
    throw new Exception(sent?"已提交全部领取，未确认奖励页关闭，未重复提交":"未确认竞赛奖励状态");
  }

  private Point homeField()throws Exception{
    if(w.match("homeField")&&w.match("homeRecruit"))return r.v.anchored(979,292,1280,360);
    return r.homeScreen()?r.first(Runner.ALL,"@homeField","@yanxun","=演训"):null;
  }
  boolean ruleSheet()throws Exception{
    if(w.match("wait")||w.match("begin")||w.onBoard()||w.lawsPage())return false;
    int c=w.s.color(239,387);
    return Color.green(c)-Color.red(c)>18&&Color.green(c)<106
        &&r.txt("律法",new Rect(221,91,462,202))!=null
        &&r.txt("竞赛规则",new Rect(518,96,844,195))!=null;
  }
  boolean skillTarget(){
    return WinterBlink.active(w)||w.match("target")&&!w.match("wait")&&!w.match("confirm")&&
        (w.match("actor.C")&&"C".equals(w.identity.active())||w.match("actor.B")&&"B".equals(w.identity.active()));
  }
  boolean activeBattle(){
    return w.match("begin")||w.match("wait")||w.match("confirm")||skillTarget();
  }
  // The bottom handbooks and top heading distinguish the seasonal cover
  // from a challenge, a roster or a reset prompt.
  boolean startButton()throws Exception{
    if(!season())return false;
    if(w.match("seasonStart"))return true;
    Rect box=r.v.anchored(new Rect(1000,577,1279,699),1280,720);
    return r.first(box,"=开启","=继续挑战","=进入竞赛")!=null;
  }
  void navigate()throws Exception{
    long deadline=r.elapsed()+75000;
    String last="";Point prior=null;
    int repeat=0,moves=0,unknown=0,trainingVisits=0;
    while(r.elapsed()<deadline&&moves<14){
      if(w.onBoard()||rewardPanel()||w.winterList()||activeBattle())return;
      String dest="";Point button=null;
      if(ruleSheet()){
        dest="关闭战场律法说明";button=w.s.pos(648,678);
      }else if(training()){
        dest="冬谷竞赛";button=w.s.pos(1155,447);
      }else if(season()){
        dest="本周竞赛";if(startButton())button=r.v.anchored(1147,637,1280,720);
      }else if(w.match("seasonTitle")&&w.match("seasonReward")){
        dest="等待冬谷入口稳定";
      }else if(w.prep()&&w.match("backPrep")||w.lawsPage()&&w.match("backLaw")){
        dest=w.prep()?"冬谷律法":"冬谷总览";button=r.v.anchored(52,32,0,0);
      }else if(w.match("repeat")&&w.match("yes")||w.match("short")&&w.match("yes")){
        throw new Exception("请先处理当前确认弹窗，未点击");
      }else if(w.won()){
        dest="离开已结束的战斗";button=w.s.pos(974,655);
      }else if(w.prize()){
        dest="收起已获得的奖励";button=r.v.anchored(1120,555,1280,720);
      }else{
        Point notice=PosterNotice.closeButton(r.v);
        if(notice!=null){button=notice;dest="收起活动海报";}
        else if(r.signPanel()){dest="关闭签到日历";button=r.tpl("signX");}
        else if((button=homeField())!=null)dest="演训";
        else if(w.match("toHome")&&(w.match("actorMenu")||w.match("actorInfo")||w.match("wardrobeMenu"))){
          dest="回到主页";button=r.v.anchored(236,33,0,0);
        }else if(!r.loginBox()&&!r.loginTitle()){
          Point house=r.first(Runner.TOP,"@profileHome","@zhuye","@zhuye1","@zhuye2","@stockHome");
          Point arrow=r.tpl("readEventBack");
          if(house!=null&&house.x<410&&house.y<77){
            dest="回到主页";button=house;
          }else if(arrow!=null&&arrow.x<175&&arrow.y<86){
            dest="返回上一页";button=arrow;
          }
        }
      }
      if(button!=null){
        if(last.equals(dest)&&prior!=null&&Math.abs(prior.x-button.x)<8&&Math.abs(prior.y-button.y)<8){
          if(++repeat>3)throw new Exception("前往"+dest+"未响应，已停止");
          if("演训".equals(dest)&&++trainingVisits>2)throw new Exception("冬谷入口未稳定，已停止重复导航");
          r.progress("前往"+dest);
          r.log("冬谷导航 · "+dest);
          r.touch(button);moves++;unknown=0;prior=null;r.sleep(1060);
        }else{
          if(!last.equals(dest))repeat=0;
          last=dest;prior=button;r.sleep(245);
        }
      }else{
        prior=null;
        if(++unknown>20)break;
        r.sleep(460);
      }
      r.shot();
    }
    throw new Exception("无法安全前往冬谷，请检查弹窗或当前战斗");
  }
}
