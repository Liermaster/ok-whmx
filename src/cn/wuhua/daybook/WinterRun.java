package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;
import org.json.*;

/** A winter match starts on the contest board. Never resets the week. */
final class WinterRun {
  final Runner r;
  final TrialScreen s;
  final JSONObject data;
  final int number;
  final JSONObject level;
  final boolean fight;
  WinterRun(Runner r)throws Exception{
    this.r=r;
    data=r.store.asset("winter/plans.json");
    s=new TrialScreen(r.v,r.store,"winter/markers.json");
    number=r.p.optInt("winterStage",1);
    level=data.getJSONArray("levels").getJSONObject(number-1);
    fight=r.p.optBoolean("winterFight");
  }
  static String laws(JSONObject l)throws Exception{
    String extra=GameData.join(l.getJSONArray("pick"),"、");
    return "固定律法　"+GameData.join(l.getJSONArray("fixed"),"、")+"\n扩充律法　"+(extra.isEmpty()?"不选":extra);
  }
  int error(String name){return s.refs.containsKey(name)?s.error(name,0,0):255;}
  boolean match(String name){return error(name)<=24;}
  boolean all(JSONArray names,int max)throws Exception{
    if(names==null||names.length()==0)return false;
    for(int i=0;i<names.length();i++)if(error(names.getString(i))>max)return false;
    return true;
  }
  void press(int x,int y,int px,int py)throws Exception{
    r.touch(r.v.anchored(x,y,px,py));r.sleep(790);
  }
  void tap(int x,int y)throws Exception{press(x,y,640,360);}
  interface Screen {boolean test()throws Exception;}
  void await(String what,int attempts,Screen ok)throws Exception{
    for(int i=0;i<attempts;i++){
      r.shot();
      if(ok.test())return;
      r.sleep(530);
    }
    throw new Exception("冬谷未确认"+what+"，请接管");
  }
  boolean onBoard(){return match("overview")&&match("book");}
  boolean lawsPage(){return match("law")&&match("enter");}
  boolean prep(){return match("quick")&&match("prepare");}
  boolean list(){return match("filter")&&match("tick");}

  // Match every fixed law and the complete selection panel, including the empty slot.
  boolean verified(int picked)throws Exception{
    JSONArray fixed=level.getJSONArray("fixed"),pick=level.getJSONArray("pick");
    int n=fixed.length()+picked;
    if(!lawsPage()||!match("count"+n)||!match("blank"+n))return false;
    for(int j=0;j<n;j++){
      String k=j<fixed.length()?fixed.getString(j):pick.getString(j-fixed.length());
      int dx=110*(j%2)+1020-s.refs.get("selected."+k).x[0]+3;
      int dy=110*(j/2)+108-s.refs.get("selected."+k).y[0]+4;
      if(s.error("selected."+k,dx,dy)>26)return false;
      if(j<fixed.length()){
        int shift=171+j*209-s.refs.get("law."+k).x[0]+5;
        if(s.error("law."+k,shift,0)>23||s.error("text."+k,shift,0)>30)return false;
      }
    }
    return true;
  }
  int findLaw(String k){
    TrialScreen.Marker ref=s.refs.get("law."+k);
    if(ref==null)return -1;
    int result=-1;
    for(int j=0;j<4;j++){
      int x=171+j*209;
      if(s.error("law."+k,x-ref.x[0]+5,0)<26){
        if(result!=-1)return -1;
        result=x+74;
      }
    }
    return result;
  }
  void configure()throws Exception{
    await("本周竞赛总览",8,this::onBoard);
    tap(195+numberOffset(number),408);
    await("律法或重复挑战提示",12,()->lawsPage()||match("repeat")&&match("yes"));
    if(!lawsPage())tap(769,429);
    await("固定律法",10,this::lawsPage);
    JSONArray picks=level.getJSONArray("pick");
    for(int i=0;i<=picks.length();i++){
      final int checked=i;
      await("固定律法和已选 "+i+" 条扩充律法",5,()->verified(checked));
      if(i<picks.length()){
        int x=findLaw(picks.getString(i));
        if(x<0)throw new Exception("没有唯一匹配的 "+picks.getString(i));
        tap(x,445);
      }
    }
    r.log("冬谷第 "+number+" 关已核对 · "+laws(level).replace('\n',' '));
    press(1156,655,1280,720);
    await("战前准备",18,this::prep);
  }
  static int numberOffset(int n){return (n-1)*295;}
  // Only immunity changes the map key. Other laws are checked above, independently.
  int immunity()throws Exception{
    JSONArray a=level.getJSONArray("fixed");
    for(int i=0;i<a.length();i++)if("当战启时".equals(a.getString(i)))return 3;
    return 0;
  }
  JSONObject layout()throws Exception{
    JSONArray layouts=data.getJSONArray("layouts");
    JSONObject found=null;
    for(int i=0;i<layouts.length();i++){
      JSONObject t=layouts.getJSONObject(i);
      if(t.getInt("immunity")==immunity()&&all(t.getJSONArray("preview"),23)){
        if(found!=null)throw new Exception("冬谷敌方资料匹配多个排布");
        found=t;
      }
    }
    if(found==null)throw new Exception("冬谷未知敌方排布，保留在战前页");
    return found;
  }
  List<JSONObject> candidates(JSONObject layout)throws Exception{
    List<JSONObject> choices=new ArrayList<>();
    JSONArray a=layout.getJSONArray("plans");
    for(int i=0;i<a.length();i++){
      JSONObject p=a.getJSONObject(i);
      if(!p.optBoolean("enabled"))continue;
      JSONArray team=p.getJSONArray("team");
      if(team.length()==0||team.length()>6||team.length()!=p.getJSONArray("positions").length()
        ||team.length()!=p.getJSONArray("ready").length()||!data.getJSONObject("routes").has(p.getString("route")))
        throw new Exception("冬谷阵容与站位资料不完整");
      choices.add(p);
    }
    choices.sort(Comparator.comparingInt(p->p.optInt("priority",99)));
    return choices;
  }
  boolean empty(int from){
    for(int j=from;j<6;j++)if(!match("empty"+j))return false;
    return true;
  }
  boolean ready(JSONObject plan)throws Exception{
    return prep()&&all(plan.getJSONArray("ready"),26)&&empty(plan.getJSONArray("team").length());
  }

  // Search both rows horizontally. The order varies with the weekly entry counts.
  Point locate(String hero){
    String key="card."+hero;
    TrialScreen.Marker m=s.refs.get(key);
    if(m==null)return null;
    int best=25,next=255,x0=0,y0=0;
    for(int y:new int[]{153,460})for(int x=513;x<=1220;x+=5){
      int e=s.error(key,x-(m.x[0]+50),y-(m.y[0]+65));
      if(e<best){
        if(Math.abs(x-x0)>60||y!=y0)next=Math.min(best,next);
        best=e;x0=x;y0=y;
      }else if(Math.abs(x-x0)>60||y!=y0)next=Math.min(e,next);
    }
    return best<25&&(next>=25||next>best+4)?s.pos(x0,y0):null;
  }
  boolean pick(String hero)throws Exception{
    for(int page=0;page<11;page++){
      await("器者列表",5,this::list);
      Point p=locate(hero);
      if(p!=null){
        r.touch(p);r.sleep(900);
        await("选中 "+hero,6,()->list()&&locate(hero)==null);
        return true;
      }
      if(page<10){
        Point from=s.pos(1150,310),to=s.pos(610,310);
        r.drag(from.x,from.y,to.x,to.y,740);r.sleep(1040);
      }
    }
    return false;
  }
  JSONObject form(JSONObject t)throws Exception{
    if(!prep())throw new Exception("请从冬谷战前页开始");
    for(JSONObject p:candidates(t)){
      if(ready(p))return p;
      if(!empty(0))throw new Exception("现有阵容与方案不同，保留原编队");
      JSONArray team=p.getJSONArray("team");
      r.log("尝试方案 "+p.getInt("priority")+" · "+GameData.join(team,"、"));
      press(864,654,640,720);
      boolean ok=true;
      for(int i=0;i<team.length();i++){
        String hero=team.getString(i);
        r.progress("选择 "+hero+" · "+(i+1)+"/"+team.length());
        if(!pick(hero)){ok=false;break;}
      }
      if(!list())throw new Exception("未确认器者选择页");
      if(!ok){
        press(1042,689,1280,720);
        await("取消本次编队",8,()->prep()&&empty(0));
        continue;
      }
      press(1188,689,1280,720);
      await("上阵顺序和人数",9,()->ready(p));
      return p;
    }
    throw new Exception("未找到可用阵容，未开始战斗");
  }
  boolean deployed(JSONObject t,JSONObject p)throws Exception{
    return match("begin")&&all(t.getJSONArray("anchors"),33)&&all(p.getJSONArray("slots"),33);
  }

  boolean won(){return match("won")&&match("result");}
  boolean accepts(JSONObject step)throws Exception{
    JSONArray frames=step.getJSONArray("frames");
    String action=step.getString("action");
    if(action.equals("确认")&&!match("confirm"))return false;
    if(action.equals("选")&&error("target")>36)return false;
    if(!action.equals("确认")&&!action.equals("选")&&!match("wait"))return false;
    for(int i=0;i<frames.length();i++){
      String f=frames.getString(i);
      if(error(f+"-actor")<31&&error(f+"-scene")<=38&&error(f+"-button")<=38&&
         (step.getJSONArray("point").length()==0||error(f+"-tile")<=48))return true;
    }
    return false;
  }
  void action(JSONObject step)throws Exception{
    switch(step.getString("action")){
      case "技":press(1097,530,1280,720);return;
      case "绝":press(1212,445,1280,720);return;
      case "待":press(1166,649,1280,720);return;
      case "确认":press(1169,596,1280,720);r.sleep(1450);return;
      case "选":case "走":case "普":
        JSONArray pt=step.getJSONArray("point");tap(pt.getInt(0),pt.getInt(1));
        r.sleep(570);return;
      default:throw new Exception("未知战术动作");
    }
  }
  String play(JSONObject p)throws Exception{
    JSONObject routes=data.getJSONObject("routes");
    JSONArray steps=routes.getJSONArray(p.getString("route"));
    int i=0,net=0;
    long last=r.elapsed();
    while(r.elapsed()-last<75000){
      r.shot();
      if(won()){
        tap(974,655);await("结算后返回总览",18,this::onBoard);
        return "第 "+number+" 关已结算";
      }
      if(match("network")&&match("offline")&&net++<3){tap(770,430);r.sleep(1350);continue;}
      JSONObject step=steps.optJSONObject(i);
      if(step!=null&&step.has("branch")){
        JSONArray branch=routes.getJSONArray(step.getString("branch"));
        if(accepts(branch.getJSONObject(0))){steps=branch;i=0;step=steps.getJSONObject(0);}
      }
      if(step!=null&&accepts(step)){
        r.progress("第 "+number+" 关 · 战术 "+(i+1)+"/"+steps.length()+" · "+step.getString("action"));
        action(step);i++;last=r.elapsed();
      }else r.sleep(510);
    }
    throw new Exception("冬谷第 "+number+" 关 · 第 "+(i+1)+" 步局面与样本不符，请接管");
  }
  String run()throws Exception{
    r.stage("冬谷竞赛 · 第 "+number+" 关","核对律法");
    configure();
    JSONObject t=layout();
    List<JSONObject> choices=candidates(t);
    if(choices.isEmpty())throw new Exception("待补充该排布的实战方案");
    String result=GameData.join(choices.get(0).getJSONArray("team"),"、");
    r.log("冬谷 · 敌方预览匹配 · "+result);
    if(!fight)return "律法已核对，建议上阵 "+result+"，未开战";
    JSONObject p=form(t);
    if(!layout().getString("id").equals(t.getString("id")))throw new Exception("对手已变化");
    r.log("冬谷 · "+p.getString("tactic"));
    press(1112,654,1280,720);
    await("出战提示或布阵",48,()->match("begin")||match("short")&&match("yes"));
    if(!match("begin"))tap(770,429);
    await("敌人排布、角色与站位",54,()->deployed(t,p));
    press(1163,678,1280,720);
    return play(p);
  }
}
