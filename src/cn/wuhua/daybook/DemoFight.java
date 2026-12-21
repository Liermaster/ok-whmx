package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;

/** Runs only after validating a free, locked character trial twice. Never touches the
 * normal activity squad, the energy dialog, the upgrade screen or the game's retry button. */
final class DemoFight {
  String storyTitle;
  final Runner r;
  final DemoSight s;
  final TrialScreen m,b;
  final Vision v;
  final String name;
  int selected,skillStep,foeIndex,manualMoves,noReach,repeats;
  String last="",waiting="";
  boolean checkArea,usedUlt,usedJob,deployed,active,settling,automatic;
  long lastMove;
  final int policy;
  DemoFight(Runner r,DemoSight s,String name,int policy){
    this.r=r;this.s=s;m=s.marks;b=s.battle;v=r.v;this.name=name;this.policy=policy;
  }
  int err(String k){return m.error(k,0,0);}
  boolean intro(){
    return err("panel")<24||err("caption")<16||new DemoField(v.pixels,v.unitX(),v.unitY()).instructions();
  }
  boolean dim(){return err("guidePause")<22&&err("guidePause")+4<err("freePause");}
  boolean playing(){
    int pause=err("freePause"),tutorial=err("guidePause");
    if(pause<24&&pause<tutorial)return true;
    // A light floor can show through the Pause control. In an active battle
    // require an independent, sharp control at the opposite edge of the HUD.
    return active&&pause<35&&pause+9<tutorial&&
        (err("stand")<11||err("aimButton")<10||err("confirm")<10&&aiming());
  }
  boolean confirm(){return err("confirm")<18;}
  boolean standby(){return err("stand")<19;}
  boolean aiming(){return err("aimButton")<17||err("choose")<14;}
  Point at(int x,int y){return b.edge(x,y,1280,720);}
  Point pos(DemoField.Spot p){return new Point(p.x,p.y);}
  void tap(Point p,String note,int delay)throws Exception{
    if(p.x<5||p.y<5||p.x>1275||p.y>715)throw new Exception("试用提示超出画面，已停止");
    String here=note+"/"+p.x/26+"/"+p.y/26;
    repeats=here.equals(last)?repeats+1:0;last=here;
    if(repeats>=5)throw new Exception(name+" · "+note+" 后画面未响应");
    r.progress(name+" · "+note);r.touch(p);lastMove=r.elapsed();r.sleep(delay);
  }
  void turn(){
    selected=skillStep=foeIndex=noReach=0;
    checkArea=usedUlt=usedJob=false;
  }
  // Re-read only the controls that can actually be used now. The board can pan during
  // an animation, so coordinates are never carried forward to the next move.
  DemoField.Spot guide(DemoField frame){
    DemoField.Spot arrow=frame.pointer();
    if(arrow!=null){
      if(arrow.x>1280-frame.dx(145)&&arrow.y>720-frame.dy(205)&&arrow.y<720-frame.dy(123))
        return new DemoField.Spot(arrow.x,720-frame.dy(125),0);
      return arrow;
    }
    DemoField.Spot words=frame.speech();
    DemoField.Spot target=frame.target();
    if(target!=null&&(words==null||Math.abs(target.y-words.y)>frame.dy(70)))return target;
    return words;
  }
  int[] portrait;
  // End-of-turn effects can return control without a normal attack. Detect a new
  // actor from the portrait itself, without depending on a name or an ability icon.
  void actor(DemoField f){
    int[] sample=new int[64];
    int diff=0;
    for(int i=0;i<sample.length;i++){
      int c=sample[i]=f.pixel(f.dx(11+i%8*10),f.dy(13+i/8*10));
      if(portrait==null)continue;
      int d=portrait[i];
      diff+=Math.abs(DemoField.red(c)-DemoField.red(d))+Math.abs(DemoField.green(c)-DemoField.green(d))+
          Math.abs(DemoField.blue(c)-DemoField.blue(d));
    }
    if(diff>64*3*24)turn();
    portrait=sample;
  }
  boolean details(){
    int back=err("detailBack");
    return back<15&&(err("detailLabel")<19||err("detailEmpty")<(back<8?27:17)||err("viewStats")<17);
  }
  boolean use(DemoField frame)throws Exception{
    if(confirm()){
      int casting=selected;
      if(casting==1&&checkArea&&skillStep==0&&aiming()&&frame.emptyArea()){
        checkArea=false;selected=0;
        tap(at(1002,625),"范围内没有目标，保留绝技",915);
        return true;
      }
      selected=skillStep=foeIndex=noReach=0;
      if(casting==0)turn();
      if(++manualMoves>280)throw new Exception(name+" · 超过回合操作上限");
      tap(at(1171,597),casting==0?"确认攻击":"确认技能",casting==1?2450:1480);
      return true;
    }
    if(aiming()){
      DemoField.Spot buff=frame.greenCell();
      List<DemoField.Spot> foes=frame.enemies();
      DemoField.Spot ground=frame.ground(foes);
      if(ground!=null)buff=ground;
      int skip=buff==null?0:1;
      if(skillStep==0&&buff!=null){
        skillStep++;tap(pos(buff),ground==null?"选择可支援的队友":"选择技能落点",860);
      }else if(skillStep-skip>=0&&skillStep-skip<Math.min(foes.size(),4)){
        DemoField.Spot foe=foes.get(skillStep++-skip);
        if(foe.y<668&&foe.x>85&&foe.x<1155)tap(pos(foe),"选择技能目标",890);
        else r.sleep(136);
      }else if(skillStep<4&&selected>0&&frame.highlight()!=null){
        skillStep=4;tap(pos(frame.highlight()),"选择技能范围",940);
      }else{
        tap(at(1002,625),"收回无可用目标的技能",780);
        selected=skillStep=0;
      }
      return true;
    }
    if(!standby())return false;
    actor(frame);
    if(selected!=0){selected=skillStep=0;}
    List<DemoField.Spot> targets=frame.enemies();
    // If nothing is in attack range, move into reach before spending a turn
    // opening target details. Never repeat the move until a new actor or action.
    if(noReach==0&&!targets.isEmpty()&&targets.get(0).score<0){
      DemoField.Spot target=targets.get(0);
      int distance=Math.abs(target.x-640)+Math.abs(target.y+frame.dy(38)-360);
      if(Math.abs(target.x-640)>frame.dx(250)||Math.abs(target.y+frame.dy(38)-360)>frame.dy(209)){
        DemoField.Spot cell=frame.approach(target);
        if(cell!=null&&Math.abs(cell.x-target.x)+Math.abs(cell.y-target.y-frame.dy(38))<distance-frame.dx(75)){
          noReach=2;foeIndex=0;
          tap(pos(cell),"移动到目标附近",1312);return true;
        }
      }
    }
    if(policy==2&&!usedJob&&frame.jobReady()){
      usedJob=true;selected=2;skillStep=0;
      tap(at(1095,535),"优先使用职业技能",941);return true;
    }
    if(!usedUlt&&frame.charged()){
      checkArea=targets.isEmpty();
      usedUlt=true;selected=1;skillStep=0;
      tap(at(1208,449),"使用已就绪的绝技",940);return true;
    }
    if(!usedJob&&frame.jobReady()&&(targets.isEmpty()||policy==0||foeIndex>0)){
      usedJob=true;selected=2;skillStep=0;
      tap(at(1095,535),"使用职业技能",920);return true;
    }
    if(policy==1&&targets.size()>1&&targets.get(0).score<0)Collections.reverse(targets);
    if(foeIndex<targets.size()){
      DemoField.Spot f=targets.get(foeIndex++);
      if(f.y>90&&f.y<662&&f.x<1147&&f.x>86){
        tap(pos(f),"选择攻击目标",836);return true;
      }
    }
    if(noReach==0){
      noReach++;
      DemoField.Spot tile=frame.highlight();
      if(tile!=null){tap(pos(tile),"选择可攻击格",860);return true;}
    }
    if(noReach<=1&&!targets.isEmpty()){
      noReach=2;
      DemoField.Spot move=frame.approach(targets.get(0));
      if(move!=null){foeIndex=0;tap(pos(move),"向目标移动",1160);return true;}
    }
    if(targets.isEmpty()&&noReach==1&&err("focus")<15){
      noReach=2;tap(b.edge(1234,356,1280,360),"重新定位当前器者",1060);return true;
    }
    if(++noReach<5){foeIndex=0;return false;}
    if(noReach>=5){
      turn();
      tap(at(1197,650),"本回合没有可用目标，待机",1420);
    }
    return true;
  }
  boolean run()throws Exception{
    long now=r.elapsed(),begin=now,seen=now;
    int autoOff=0,autoTries=0;
    boolean opened=false;
    while((now=r.elapsed())-begin<1200000L){
      r.watch();
      if(s.victory())return settle(true);
      if(s.defeat())return settle(false);
      if(s.imperfect()){
        if(!settling&&s.near("确认结算",640,317,221,74)!=null){
          settling=true;tap(b.pos(770,429),"查看实际结算",1880);continue;
        }
        r.sleep(820);continue;
      }
      if((active||deployed)&&details()){
        // An unavailable enemy can open the inspection panel instead of a strike.
        // When already repositioned, try another enemy or pass instead of reopening it.
        if(selected==0&&foeIndex>0&&noReach>=2)noReach=4;
        tap(b.edge(241,54,0,0),"返回战场，改选目标",971);seen=now;continue;
      }
      if(!active&&intro()){
        if(!opened||r.elapsed()-lastMove>2100){
          opened=true;tap(b.pos(640,656),"关闭试用说明",1020);seen=now;
        }else r.sleep(450);
        continue;
      }
      boolean guide=dim(),live=playing();
      if(!active&&err("deploy")<20&&(guide||live||b.deploy())){
        if(!opened&&!deployed&&now-begin<4300){r.sleep(515);continue;}
        deployed=true;seen=now;
        tap(at(1163,679),"开始试用战斗",1930);continue;
      }
      if((guide||live)&&(deployed||opened||active||live&&standby())){
        if(err("opponent")<19||(!standby()&&!confirm()&&!aiming()&&live&&now-seen>14000
            &&s.near("敌方单位行动",640,138,176,40)!=null)){
          seen=now;r.progress(name+" · 敌方行动中");r.sleep(930);continue;
        }
        active=true;
        DemoField frame=new DemoField(v.pixels,v.unitX(),v.unitY());
        if(guide){
          // A tutorial can arrive a frame after the HUD appears and intercept a tap.
          if(selected==1)usedUlt=false;
          if(selected==2)usedJob=false;
          selected=skillStep=0;
          DemoField.Spot p=guide(frame);
          if(p!=null){
            seen=now;
            tap(pos(p),"跟随教学",988);
            continue;
          }
        }else{
          // A normal battle can expose native auto. Require the visible text as well as
          // the glyph; the trial HUD often has a similar empty/dark area in its place.
          if(!standby()&&!confirm()&&!aiming()&&b.auto()!=TrialScreen.Auto.UNKNOWN&&
              s.near("自动",1211,181,79,64)!=null){
            if(b.auto()==TrialScreen.Auto.ON){automatic=true;seen=now;autoOff=0;r.sleep(1550);continue;}
            if(++autoOff>=2&&autoTries<2){
              autoOff=0;autoTries++;tap(b.edge(1237,159,1280,0),"开启托管",1560);continue;
            }
          }
          if(automatic&&standby()&&b.auto()!=TrialScreen.Auto.ON)automatic=false;
          if(!automatic&&use(frame)){seen=now;continue;}
        }
      }
      if(now-seen>55000)throw new Exception(name+" · 未确认下一步教学或战斗状态，保留现场");
      if(now-seen>4500)r.progress(name+" · 等待行动或结算 "+((now-seen)/1000)+" 秒");
      r.sleep(557);
    }
    throw new Exception(name+" · 战斗超时");
  }
  boolean settle(boolean victory)throws Exception{
    r.sleep(1040);r.watch();
    if(victory?!s.victory():!s.defeat())throw new Exception(name+" · 结算画面已改变");
    tap(b.pos(victory?975:857,victory?654:636),victory?"确认结算":"返回试用列表",1780);
    for(int i=0;i<27;i++){
      r.watch();
      if(storyTitle!=null){
        SeasonSight story=new SeasonSight(v);
        if(storyTitle.equals(story.title())||story.skip()!=null||r.rewardVisible())return victory;
      }else if(s.event()||s.page("焕彰")||s.prepared()||s.detail()||s.roster())return victory;
      if(i==3&&(victory?s.victory():s.defeat()))r.touch(b.pos(victory?975:857,victory?654:636));
      r.sleep(705);
    }
    throw new Exception(name+" · 结算后未确认返回，未重复开战");
  }
}
