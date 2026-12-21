package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** Battle mode is separate from discovery and from daily sweeps. */
final class EventCombat {
  final Runner r;
  final EventBoard board;
  final TrialScreen battle;
  final BattleFavor gains;
  EventCombat(Runner runner)throws Exception{
    r=runner;board=new EventBoard(new GameReader(r));battle=new TrialScreen(r);gains=new BattleFavor(r);
  }
  static List<String> order(JSONObject p)throws Exception{
    List<String> result=new ArrayList<>();
    for(int t=0;t<EventBoard.TABS.length;t++){
      if(!p.optBoolean("eventTab"+t,t==0))continue;
      int a=p.optInt("eventFirst"+t,1),b=p.optInt("eventLast"+t,a);
      if(a<1||b<a||b>99)throw new Exception("请检查"+EventBoard.TABS[t]+"的起止关卡");
      if(team(p,t).isEmpty())throw new Exception("未指定"+EventBoard.TABS[t]+"的编队");
      EventSquad.validate(EventSquad.read(p,t));
      for(int n=a;n<=b;n++)result.add(EventBoard.name(t,n));
    }
    if(result.isEmpty())throw new Exception("请至少选择一栏活动关卡");
    return result;
  }
  static String team(JSONObject p,int t){return p.optString("eventTeam"+t,"水图").trim();}
  Point teamItem(String wanted)throws Exception{
    Rect area=r.v.anchored(new Rect(14,218,170,634),0,720);
    Point p=null;
    for(Ocr.Word a:r.v.words(area)){
      if(!wanted.equals(a.text.trim()))continue;
      if(p!=null)return null;
      p=GameReader.center(a);
    }
    return p;
  }
  EventBoard.Prep check(String wanted)throws Exception{
    board.snapshot();
    EventBoard.Prep p=board.prep();
    if(p==null||!p.name.equals(wanted))throw new Exception("未确认 "+wanted+" 战前准备，未开始");
    return p;
  }
  EventBoard.Prep choose(String stage,String preferred)throws Exception{
    EventFormation formation=new EventFormation(r,EventBoard.tab(stage));
    r.progress(stage+" · 按顺序核对 6 位器者");
    boolean preferredTried=false,arranged=false;
    EventEnergy energy=new EventEnergy(r);
    int same=0,misses=0;
    for(int i=0;i<16;i++){
      board.snapshot();
      EventBoard.Prep p=board.prep();
      if(p==null){same=0;energy.reset();r.sleep(480);continue;}
      if(!p.name.equals(stage))throw new Exception("当前关卡不是 "+stage+"，未开战");
      if(p.menu){
        energy.reset();
        Point other=preferredTried?null:teamItem(preferred);
        if(other==null && p.selector==null)throw new Exception("无法收起编队列表");
        r.navigate(other!=null?other:p.selector);
        preferredTried=true;same=misses=0;r.sleep(870);continue;
      }
      if(formation.matches()){
        same++;
        if(energy.stable(p) && same>=2){
          if(p.start==null||p.start.y<540||p.start.x<900||p.quick!=null&&p.start.x<=p.quick.x+40)
            throw new Exception("未确认战斗开始按钮");
          if(energy.refill(stage)){
            same=misses=0;
            i=-1;
            r.progress(stage+" · 用药后重新核对体力和编队");
            continue;
          }
          r.log("活动 · "+stage+" · 6 位器者和顺序已确认 · "+String.join("、",formation.team));
          return p;
        }
        if(same>=5)throw new Exception(stage+" 体力或关卡消耗未能确认，已停止");
        r.sleep(340);continue;
      }
      same=0;energy.reset();
      if(++misses<2){r.sleep(570);continue;}
      if(arranged){
        if(misses>=5)break;
        r.sleep(650);continue;
      }
      // A preset is a shortcut only. A different name with all six matching is fine.
      if(!preferredTried && p.selector!=null && !p.team.equals(preferred)){
        r.navigate(p.selector);r.sleep(760);
        EventBoard.Prep menu=check(stage);
        Point other=teamItem(preferred);
        if(other!=null||menu.menu){
          if(other==null&&menu.selector==null)throw new Exception("未能收起编队列表");
          r.navigate(other!=null?other:menu.selector);
          r.sleep(850);
        }
        preferredTried=true;misses=0;continue;
      }
      r.log("活动 · "+stage+" 人选或顺序不符，进入快速编队");
      formation.arrange();arranged=true;preferredTried=true;misses=0;
    }
    throw new Exception(stage+" 未能核实六人和顺序，未开战");
  }
  String run()throws Exception{
    List<String> todo=order(r.p);
    r.stage("自动活动","打开"+EventBoard.MAP);
    board.enter(false);
    EventHistory history=new EventHistory(r.store,r.p,board.reader.editions.get(EventBoard.EVENT),r.scope.owns(r));
    int completed=0;
    for(String stage:todo){
      int t=EventBoard.tab(stage);
      r.stage("自动活动 · "+(completed+1)+"/"+todo.size(),stage);
      if(board.open(t,EventBoard.number(stage))==null)throw new Exception(stage+" 已超出当前栏，停止执行");
      EventBoard.Prep p=choose(stage,team(r.p,t));
      r.progress(stage+" · 开始战斗");
      r.submit(p.start);
      gains.submitted();
      fight(stage);
      if(r.scope.owns(r)){history.remember(stage);history.save();}
      else r.log("未核对账号，通关结果只保留在本次执行记录");
      completed++;
      r.log("活动 · "+stage+" 已完成结算");
    }
    return "已完成 "+completed+" 关 · "+todo.get(0)+" 至 "+todo.get(completed-1);
  }
  boolean says(String... words)throws Exception{
    for(Ocr.Word w:r.v.words(Runner.ALL))for(String s:words)if(w.text.contains(s))return true;
    return false;
  }
  void fight(String stage)throws Exception{
    r.sleep(1900);
    long begin=r.elapsed(),seen=begin;
    int epoch=r.connection.recoveries;
    boolean deployed=false,started=false,automatic=false;
    int off=0,tries=0;
    while(r.elapsed()-begin<1800000L){
      r.shot();
      if((started || deployed || r.connection.recoveries!=epoch) && won()){settle(stage);return;}
      TrialScreen.Auto mode=battle.auto();
      if(battle.deploy()&&!deployed){
        r.progress(stage+" · 开始作战");
        r.checkedTouch(battle.edge(1162,679,1280,720));deployed=true;r.sleep(1500);continue;
      }
      if(!battle.deploy() && mode!=TrialScreen.Auto.UNKNOWN){
        seen=r.elapsed();started=true;
        if(mode==TrialScreen.Auto.ON){
          if(!automatic)r.log("活动 · "+stage+" · 自动战斗已开启");
          off=tries=0;automatic=true;
        }else if(++off>=2){
          if(battle.error("pause",0,0)>39||!says("自动","暂停","帮助","危险范围")){off=0;r.sleep(680);continue;}
          if(++tries>2)throw new Exception("未能开启自动战斗");
          r.touch(battle.edge(1237,159,1280,0));off=0;automatic=false;r.sleep(2200);continue;
        }
        r.progress(stage+" · 战斗中 "+(seen-begin)/1000+" 秒");
      }else{
        if(says("战斗失败","作战失败","挑战失败","战斗失利","行动失败"))throw new Exception(stage+" 战斗失败，未进入下一关");
        if(says("体力不足","活力不足","行动力不足","购买体力","补充体力","次数不足","补充活力"))throw new Exception(stage+" 资源不足，已停止");
        if(r.elapsed()-seen>90000)throw new Exception(stage+" 未确认战斗或结算，不重复开战");
      }
      r.sleep(automatic?1740:870);
    }
    throw new Exception(stage+" 战斗超时");
  }
  boolean won(){
    return battle.error("eventOK",0,0)<21 &&
        (battle.error("eventWin",0,0)<21||battle.error("eventLoot",0,0)<20);
  }
  void settle(String stage)throws Exception{
    r.progress(stage+" · 确认结算");
    if(r.scope.owns(r)&&!Store.accountKey(r.p).isEmpty()){
      r.sleep(1100);r.watch(); // Wait for the last portrait to finish sliding in.
      if(won())gains.collect(EventSquad.read(r.p,EventBoard.tab(stage)));
    }
    for(int i=0;i<12;i++){
      if(won() && i<4)r.touch(battle.pos(976,656));
      r.sleep(1400);board.snapshot();
      if(board.map()!=null)return;
      EventBoard.Prep p=board.prep();
      if(p!=null){board.back();board.waitMap(-1);return;}
    }
    throw new Exception(stage+" 结算后未确认返回地图");
  }
}
