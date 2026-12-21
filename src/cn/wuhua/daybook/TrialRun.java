package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

final class TrialRun {
  final Runner r;
  final TrialScreen s;
  final TrialFaces faces;
  final TrialFormation formation;
  int side,level;
  boolean allClaimed;
  String label(){return side<0?"当前侧":side==0?"左侧":"右侧";}

  TrialRun(Runner r)throws Exception {
    this.r=r;
    TrialProject.validate(r.p);
    s=new TrialScreen(r);
    faces=new TrialFaces(r,s);
    formation=new TrialFormation(r,s,faces);
  }

  interface Check{boolean ok() throws Exception;}

  void await(Check check,int seconds,String why) throws Exception{
    long until=r.elapsed()+seconds*1000L;
    do{
      r.sleep(530);r.shot();
      if(check.ok())return;
    }while(r.elapsed()<until);
    throw new Exception(why+"，已保留现场");
  }

  boolean training()throws Exception{
    if(!s.has("trialSection"))return false;
    return s.has("training") || r.exact("演训",new Rect(37,5,240,63))!=null;
  }

  boolean inTrial(){
    return s.overview() || s.roster() || s.bench() || s.trialPicker();
  }

  void open() throws Exception{
    r.stage("自动试炼","定位试炼入口");
    boolean direct=new StartNavigation().reach(r,s,"自动试炼",()->inTrial()||training());
    if(!direct){
      r.openPage("演训",()->r.homeScreen()?r.first(Runner.ALL,"@homeField","@yanxun","=演训"):null,
          ()->training()||inTrial()?new Point():null,30000);
    }
    if(inTrial())return;
    r.openPage("试炼",()->training()?s.pos(774,275):null,
        ()->inTrial()?new Point():null,30000);
  }

  void select() throws Exception{
    r.stage("自动试炼 · "+label(),"选择"+label()+"试炼");
    r.touch(s.pos(side==0?432:886,side==0?390:293));
    r.sleep(1150);r.shot();
    if(!s.overview())throw new Exception("未能确认试炼左右选择页");
  }

  void enlist() throws Exception{
    if(s.overview()){
      if(!s.has("start"))throw new Exception(label()+"试炼未开放或已有进度");
      r.checkedTouch(s.button("start",1207,649,1280,720));r.sleep(1000);
      await(()->s.roster()||s.bench(),22,"未进入器者选择");
    }
    if(s.roster()&&!s.fullRoster()){
      r.touch(s.quick());r.sleep(650);
      await(()->s.picker(),12,"未进入快速上阵");
    }
    if(s.picker()){
      new TrialPicker(r,s,faces).choose();
      await(()->s.roster() && s.fullRoster() && s.has("start"),12,"未确认 12 人及等级条件");
    }
    if(s.roster()){
      if(!s.fullRoster() || !s.has("start"))throw new Exception("试炼上阵条件未满足");
      r.checkedTouch(s.button("start",1207,649,1280,720));r.sleep(1100);
      await(()->s.bench(),35,"未进入战前编队");
    }
  }

  void toggleAuto() throws Exception{
    TrialScreen.Auto before=s.auto();
    if(before==TrialScreen.Auto.UNKNOWN)return;
    r.sleep(160);r.shot();
    if(s.auto()!=before)return;
    Point hit=s.marks.at(before==TrialScreen.Auto.OFF?"manual":"auto",1237,159,1280,0,30);
    if(hit!=null)r.checkedTouch(hit);
  }

  // Only pause an active A on the spring clock. The requested pause takes
  // effect on the next friendly turn, sometimes after a long skill animation.
  void changeSeason() throws Exception{
    r.progress("避开青阳 · 等待可拨针的回合");
    if(s.auto()==TrialScreen.Auto.ON)toggleAuto();
    long until=r.elapsed()+50000;
    do{
      r.sleep(850);r.shot();
      if(s.stats())return;
      if(s.auto()==TrialScreen.Auto.ON && !s.spring())return;
      if(s.auto()==TrialScreen.Auto.OFF && s.has("wait")){
        if(s.canDial()){
          r.progress("拨针 · 青阳 → 朱明");
          r.touch(r.v.anchored(299,544,0,720));
          await(()->s.toSummer(),6,"未确认青阳切换到朱明，未点确认");
          r.checkedTouch(s.button("dialOK",977,438,640,360));
          await(()->!s.spring() && s.has("summer") && s.has("wait"),8,"拨针结果未确认");
          r.log("试炼 · 已拨针避开青阳，切换到朱明");
        }
        if(s.auto()==TrialScreen.Auto.OFF)toggleAuto();
        r.sleep(1100);
        return;
      }
      // A tap landing on the cut-in may have been ignored. Let the next
      // stable pair of frames decide instead of inverting a pending toggle.
      if(s.auto()==TrialScreen.Auto.ON && r.elapsed()>until-46000)return;
    }while(r.elapsed()<until);
    if(s.auto()==TrialScreen.Auto.OFF)toggleAuto();
  }

  void fight() throws Exception{
    r.progress("进入战斗准备");
    r.checkedTouch(s.button("start",1207,649,1280,720));
    r.sleep(2000);
    await(()->s.deploy()||s.stats()||s.has("duty"),90,"战斗加载超时");
    if(s.deploy()){
      r.progress("开始战斗");
      r.checkedTouch(s.button("deploy",1162,679,1280,720));
      r.sleep(1300);
    }
    long start=r.elapsed(),lastSeen=start,lastTap=0;
    int tries=0,offFrames=0,springFrames=0;
    long lastDial=0;
    boolean running=false;
    while(true){
      r.shot();
      if(s.stats()){
        r.progress("战斗结算，确认下一关");
        // The last reward card can still be animating when 确定 appears.
        for(int i=0;i<3 && s.stats();i++){
          r.checkedTouch(s.button("confirm",976,656,640,360));r.sleep(1800);r.shot();
        }
        if(s.stats())throw new Exception("结算界面未关闭，未重复开战");
        return;
      }
      long now=r.elapsed();
      if(now-start>1800000L)throw new Exception("单场战斗超过 30 分钟，未确认结算");
      TrialScreen.Auto mode=s.auto();
      if(mode!=TrialScreen.Auto.UNKNOWN)lastSeen=now;
      if(mode!=TrialScreen.Auto.UNKNOWN && s.spring() && !s.deploy()){
        if(++springFrames>=2 && now-lastDial>6000){
          changeSeason();
          lastDial=lastSeen=r.elapsed();
          running=false;springFrames=offFrames=0;
          continue;
        }
      }else springFrames=0;
      if(mode==TrialScreen.Auto.ON){
        if(!running)r.log("试炼 · "+label()+"第 "+level+" 关已开启自动");
        running=true;offFrames=0;tries=0;
        r.progress("自动战斗中 · 等待结算 "+((now-start)/1000)+" 秒");
      }else if(mode==TrialScreen.Auto.OFF && !s.deploy()){
        // A slash is transient during animations. Never toggle the lit A or duty banner.
        if(++offFrames>=2 && now-lastTap>3200){
          if(tries>=2)throw new Exception("未确认自动战斗开启");
          r.progress("开启自动战斗");
          toggleAuto();
          lastTap=now;tries++;running=false;offFrames=0;
        }
      }else{
        offFrames=0;
        if(now-lastSeen>9500){
          Rect mid=new Rect(220,110,1070,650);
          if(r.first(mid,"战斗失败","作战失败","试炼失败","挑战失败")!=null)
            throw new Exception(label()+"第 "+level+" 关战斗失败，未计为通关");
          if(tries>0 && r.first(mid,"自动战斗","自动作战","开启托管")!=null){
            Point ok=r.first(mid,"=确认","=确定");
            if(ok!=null){r.touch(ok);lastSeen=now;}
          }
          if(now-lastSeen>90000)throw new Exception("未识别到战斗或结算，未增加关卡数");
        }
      }
      r.sleep(mode==TrialScreen.Auto.OFF?720:1850);
    }
  }

  void route() throws Exception{
    enlist();
    if(!s.bench()&&!s.field())throw new Exception("未识别战前编队");
    int field=TrialProject.field(r.p,side);
    formation.field(field);
    level=s.stage();
    if(level<1||level>5)throw new Exception("未识别当前试炼关卡");
    int limit=TrialSchedule.limit(r.p,side);
    for(;level<=limit;level++){
      r.stage("自动试炼 · "+label()+" "+level+"/"+limit,TrialSchedule.TEAMS[TrialSchedule.team(r.p,side,level)]+" · 核对场域和阵容顺序");
      if(level>1 && field==2 && !s.has("third"))formation.field(field);
      formation.deploy(level,side);
      fight();
      if(level<5){
        await(()->s.bench()&&s.stage()==level+1,35,"未确认进入第 "+(level+1)+" 关");
      }else{
        await(()->s.overview()||s.bench()&&s.stage()==6,35,"未确认本侧第五关通过");
        if(s.bench()){
          r.touch(r.pageBack());
          await(()->s.overview(),20,"未返回左右选择页");
        }
      }
      r.log("试炼 · "+label()+"第 "+level+" 关已结算");
    }
    if(limit==4 && s.bench() && s.stage()==5){
      r.progress("已完成第四关，返回左右选择页");
      r.navigate(r.pageBack());
      await(()->s.overview(),20,"未确认退出第四关，已保留第五关");
    }
  }

  void openRewards()throws Exception{
    if(!s.overview())throw new Exception("未返回试炼页，无法核对奖励");
    r.touch(s.edge(1224,531,1280,720));
    await(()->s.rewards(),15,"未找到关卡奖励");
  }

  void scrollRewards(int from,int to,int duration)throws Exception{
    Point a=s.pos(620,from),b=s.pos(620,to);
    r.listDrag(s::rewards,a.x,a.y,b.x,b.y,duration);
    r.sleep(1680);r.shot();
    if(!s.rewards())throw new Exception("奖励列表发生变化");
  }

  // Re-read the moving controls after each scroll, without inspecting the
  // seasonal name, the reward item or the selected painting.
  void readRewardPage(TrialRewards progress)throws Exception{
    for(int attempt=0;attempt<4;attempt++){
      int top=progress.scrollTop();
      r.sleep(280);r.shot();
      if(top>=0 && Math.abs(top-progress.scrollTop())<=2 && progress.read())return;
    }
    throw new Exception("未确认试炼奖励列表位置，未重复挑战");
  }

  TrialRewards scanRewards()throws Exception{
    TrialRewards progress=new TrialRewards(s);
    scrollRewards(204,485,430);
    readRewardPage(progress);
    scrollRewards(436,279,850);
    readRewardPage(progress);
    scrollRewards(502,161,400);
    readRewardPage(progress);
    // A short swipe or a retained scroll position can leave a gap.
    for(int pass=0;pass<5 && progress.missing()>=0;pass++){
      int top=progress.scrollTop();
      if(top<0)break;
      int y=TrialRewards.center(progress.missing(),top);
      if(y<158)scrollRewards(240,395,940);
      else if(y>517)scrollRewards(395,240,940);
      else scrollRewards(350,top>250?415:285,620);
      readRewardPage(progress);
    }
    if(progress.missing()>=0)throw new Exception("未确认全部 10 行奖励状态，已保留现场");
    return progress;
  }

  boolean[] completed()throws Exception{
    openRewards();
    TrialRewards progress=scanRewards();
    boolean[] done={progress.cleared(0,TrialSchedule.limit(r.p,0)),progress.cleared(1,TrialSchedule.limit(r.p,1))};
    allClaimed=progress.claimed(r.p);
    r.touch(s.pos(1081,106));
    await(()->s.overview(),12,"未能退出关卡奖励");
    return done;
  }

  String rewards() throws Exception{
    r.stage("自动试炼","两侧完成，领取关卡奖励");
    openRewards();
    if(!s.has("all"))throw new Exception("未找到全部领取按钮");
    r.touch(s.pos(949,580));r.sleep(1300);
    await(()->s.has("loot") && s.has("blank") || s.rewards() ||
        r.first(Runner.ALL,"获得物资","获得奖励","领取成功","已全部领取")!=null,12,"未确认领取结果");
    if(!s.rewards() || s.has("loot") && s.has("blank")){
      r.sleep(1200);
      r.touch(s.pos(1180,360));r.sleep(800);
      await(()->s.rewards(),10,"未能返回领取列表");
    }
    if(!scanRewards().claimed(r.p))throw new Exception("未确认目标关卡奖励已领取");
    return "已完成 "+(TrialSchedule.limit(r.p,0)+TrialSchedule.limit(r.p,1))+" 关，奖励已领取";
  }

  // A pre-opened roster can contain a partial manual selection and does not
  // identify the side. Recover the overview before committing a new roster.
  void resumeEntry() throws Exception {
    if(s.trialPicker()){
      r.navigate(s.grid().button(false));
      await(()->s.roster()||s.overview(),10,"未退出快速上阵");
    }
    if(s.bench() && s.stage()!=6 && TrialSchedule.sidePlan(r.p,0).equals(TrialSchedule.sidePlan(r.p,1)) && TrialProject.field(r.p,0)==TrialProject.field(r.p,1)){
      // The active side need not be the left one. Finish it using the shared
      // field, then read both fifth-stage rewards before attempting either side.
      side=-1;
      route();
      return;
    }
    if(s.roster() || s.bench()){
      r.navigate(r.pageBack());
      await(()->s.overview(),15,"未能确认试炼左右选择页");
    }
  }

  String run() throws Exception {
    open();
    resumeEntry();
    boolean[] done=completed();
    if(side<0 && !done[0] && !done[1])throw new Exception("未能确认刚完成的一侧，已停止重复挑战");
    if(allClaimed)return "两侧目标关卡及奖励均已完成，跳过重复挑战和领取";
    for(side=0;side<2;side++){
      if(done[side]){
        r.log("试炼 · "+label()+"已达目标关卡，跳过重复挑战");
        continue;
      }
      if(s.overview())select();
      route();
    }
    return rewards();
  }
}
