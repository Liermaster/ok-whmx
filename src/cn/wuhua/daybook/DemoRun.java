package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;
import org.json.*;
import static cn.wuhua.daybook.DemoProject.*;

/** Discover on every run. A previous report, red dot or list position cannot start a battle. */
final class DemoRun {
  final Runner r;
  final DemoSight s;
  final int k,limit;
  final boolean scan;
  final String title;
  final Map<String,Integer> results=new LinkedHashMap<>();
  final Set<String> visited=new LinkedHashSet<>();
  final Set<String> review=new LinkedHashSet<>();
  final Map<String,String> why=new HashMap<>();
  boolean complete,recheck;
  void restorePending()throws Exception{
    JSONObject report=new JSONObject(GameData.prefs(r.store).getString(key(r.p,k),"{}"));
    JSONArray rows=report.optJSONArray("rows");
    if(rows!=null)for(int i=0;i<rows.length();i++){
      JSONArray row=rows.getJSONArray(i);
      String n=row.getString(0);int state=row.getInt(1);
      results.put(n,state);
      if(state==UNKNOWN){review.add(DemoSight.key(n));why.put(n,"等待重新定位");}
    }
    require(!review.isEmpty(),"没有待核对项目");
  }
  void unresolved(String guest,String reason){
    why.put(guest,reason);
    note(guest,UNKNOWN);
  }
  int missing;
  DemoRun(Runner runner,String action)throws Exception{
    r=runner;s=new DemoSight(r);k=type(action);scan=action.endsWith("Scan");
    title=NAMES[k];limit=scan?0:limit(r.p,k);
    recheck=scan&&k==1&&r.p.optBoolean("reviewTrials");
  }
  int count(int value){return Collections.frequency(results.values(),value);}
  boolean enough(){return !scan&&limit>0&&count(WON)>=limit;}
  String summary(){
    int left=count(READY)+count(FAILED),unknown=count(UNKNOWN);
    if(results.isEmpty()&&unknown==0)return complete?"没有发现开放的试用":"正在检查试用";
    return (scan?"已完成 ":"新通关 "+count(WON)+" · 原已完成 ")+count(DONE)+" · 未完成 "+left+
        (unknown==0?"":" · 待核对 "+unknown)+(missing==0?"":" · 未读清入口 "+missing+" 处");
  }
  void save(String scope){
    JSONObject report=new JSONObject();JSONArray rows=new JSONArray();
    for(int state:new int[]{FAILED,READY,UNKNOWN,WON,DONE})for(Map.Entry<String,Integer> e:results.entrySet()){
      if(e.getValue()==state)rows.put(new JSONArray().put(e.getKey()).put(state).put(why.getOrDefault(e.getKey(),"")));
    }
    Store.put(report,"rows",rows);Store.put(report,"time",TradeBook.stamp(System.currentTimeMillis()));
    Store.put(report,"scope",scope);Store.put(report,"summary",summary());
    GameData.prefs(r.store).edit().putString(key(r.p,k),report.toString()).apply();
  }
  void note(String guest,int state){
    Integer before=results.get(guest);
    if(before!=null&&(before==WON||before==FAILED&&state==UNKNOWN))return;
    if(state!=UNKNOWN)why.remove(guest);
    results.put(guest,state);
    r.log(title+" · "+guest+" · "+STATES[state]+(why.containsKey(guest)?" · "+why.get(guest):""));save("本次已检查 "+results.size()+" 位");
  }
  void require(boolean ok,String why)throws Exception{if(!ok)throw new Exception(title+" · "+why);}
  void waitFrame(int ms)throws Exception{r.sleep(ms);r.watch();}
  void tap(Point p,int ms)throws Exception{require(p!=null,"入口已变化");r.navigate(p);waitFrame(ms);}
  void back()throws Exception{tap(r.pageBack(),1130);}
  void stage(String guest){
    String progress=scan?" · 已查 "+results.size():limit==0?" · 新通关 "+count(WON):" · "+count(WON)+"/"+limit;
    r.stage(title+progress,guest);
  }
  DemoSight.Prep read()throws Exception{
    DemoSight.Prep last=null;
    for(int i=0;i<5;i++){
      if(i>0)waitFrame(413);
      DemoSight.Prep p=s.prep(k);
      if(p!=null&&last!=null&&DemoSight.same(last.guest,p.guest)&&p.state==last.state
          &&(p.state==DONE||p.state==READY&&p.start!=null&&last.start!=null))return p;
      last=p;
    }
    return null;
  }
  interface EntryPoint {Point find()throws Exception;}
  // Each attempt must come from an identified trial button and a newly read cost and title.
  void inspect(String expected,EntryPoint opener)throws Exception{
    if(enough()||visited.contains(DemoSight.key(expected)))return;
    stage(expected+" · 核对首通奖励");
    for(int attempt=0;attempt<(scan?1:3);attempt++){
      Point enter=opener.find();
      if(enter==null){
        if(k==1&&s.page("焕彰")){
          for(int retry=0;retry<3&&enter==null;retry++){
            waitFrame(385);
            if(!s.page("焕彰"))break;
            if(s.awarded()){note(expected,DONE);return;}
            enter=opener.find();
          }
        }
        if(enter==null){unresolved(expected,"未找到试用入口");return;}
      }
      if(!ViewEntry.open(r,"试用战前 · "+expected,enter,1300,
          ()->s.event()||s.page("焕彰")?opener.find():null,s::prepared,false)){
        require(s.event()||s.page("焕彰"),expected+" · 未确认试用战前准备");
        unresolved(expected,"点击试用后未进入战前页");return;
      }
      DemoSight.Prep p=read();
      if(!s.prepared()){
        require(s.event()||s.page("焕彰"),expected+" · 未确认试用战前准备");
        unresolved(expected,"战前页尚未稳定");return;
      }
      if(attempt==0&&p!=null&&visited.contains(DemoSight.key(p.guest))){back();return;}
      if(p==null||!DemoSight.same(p.guest,expected)){
        DemoSight.Prep last=s.prep(k);
        unresolved(expected,p!=null?"战前页为 "+p.guest:last==null?"未确认关卡标题或指定阵容":
            last.state==UNKNOWN?"首通标记与评级未读清":"战前状态不稳定，未开战");
        back();return;
      }
      String guest=p.guest;
      if(attempt==0&&!visited.add(DemoSight.key(guest))){back();return;}
      if(p.state==DONE){note(guest,DONE);back();return;}
      if(scan||p.state!=READY||p.start==null){note(guest,p.state);back();return;}
      stage(guest+(attempt==0?" · 首次奖励可得":" · 切换作战策略"));
      note(guest,READY);
      r.log(title+" · "+guest+" · 指定阵容及消耗 0 已确认");
      r.submit(p.start);r.sleep(1950);
      boolean won=new DemoFight(r,s,guest,attempt).run();
      if(s.prepared())back();
      if(won){note(guest,WON);return;}
      note(guest,FAILED);
      if(attempt<2){
        waitFrame(716);
        // A failed run can reset an activity to its first card. Locate the same
        // guest again before looking for the trial button.
        if(s.event()){
          if(k==0){
            if(!pick(expected,s.entries(0)))return;
          }else if(!s.promo()||!pick(expected,s.promoCards()))return;
        }else if(k!=1||!s.page("焕彰"))return;
      }
    }
  }
  boolean pick(String label,List<DemoSight.Entry> menu)throws Exception{
    for(DemoSight.Entry e:menu)if(DemoSight.same(e.name,label)){tap(e.pt,912);return true;}
    return false;
  }
  void events()throws Exception{
    r.home();
    r.openPage("运营活动",()->r.homeScreen()?r.v.anchored(38,420,0,360):null,()->s.event()?new Point():null,19000);
    String previous="";int repeated=0,scroll=0;
    Set<String> opened=new LinkedHashSet<>();
    for(int i=0;i<180&&!enough();i++){
      require(s.event(),"未能返回运营活动");
      List<DemoSight.Entry> rows=s.entries(k);
      DemoSight.Entry target=null;
      for(DemoSight.Entry e:rows)if(!opened.contains(DemoSight.key(e.name))){target=e;break;}
      if(target!=null){
        opened.add(DemoSight.key(target.name));previous="";repeated=0;
        String name=target.name;stage("查找 "+name);
        tap(target.pt,944);
        if(k==0){
          if(s.go()==null)waitFrame(622);
          inspect(name,s::go);
        }else{
          if(!s.promo())waitFrame(633);
          if(!s.promo()){missing++;break;}
          featured();
          return;
        }
        continue;
      }
      String label=s.rail();
      if(label.equals(previous)&&!label.isEmpty())repeated++;else repeated=0;
      if(repeated>=2)return;
      previous=label;
      require(++scroll<35,"活动列表未能确认到底");
      int x=r.v.leftX(144);
      r.listDrag(s::event,x,548,x,311,634);waitFrame(998);
    }
  }
  void featured()throws Exception{
    Set<String> checked=new HashSet<>();
    for(int j=0;j<65&&!enough();j++){
      if(!s.promo())waitFrame(514);
      if(!s.promo())return;
      DemoSight.Entry row=null;
      for(DemoSight.Entry e:s.promoCards())if(!checked.contains(DemoSight.key(e.name))){row=e;break;}
      if(row==null){if(checked.isEmpty())missing++;return;}
      String name=row.name;checked.add(DemoSight.key(name));
      tap(row.pt,794);
      inspect(name,()->s.promo()?s.trialButton(true):null);
    }
  }
  boolean hub()throws Exception{return s.roster()&&s.filter()!=null;}
  void dismissToList()throws Exception{
    for(int i=0;i<5;i++){
      if(hub())return;
      if(s.prepared()||s.page("焕彰")||s.detail())back();
      else waitFrame(565);
    }
    require(hub(),"尚未回到器者列表");
  }
  static final class Paging {
    String previous="";
    int stalled;
    void opened(){previous="";stalled=0;}
    boolean atEnd(String rows,int right,int edge)throws Exception{
      if(rows.equals(previous))stalled++;else stalled=0;
      previous=rows;
      if(stalled<2)return false;
      if(right<0||right>=edge)return true;
      if(stalled>=4)throw new Exception("焕彰列表还没到底，翻页未生效");
      return false;
    }
  }
  void roster()throws Exception{
    stage("查找历期焕彰试用");
    new FavorBook(r).open();
    require(hub(),"没有找到器者列表中的焕彰筛选");
    boolean restore=!s.filtered();
    if(restore)tap(s.filter(),1050);
    require(hub()&&s.filtered(),"未确认焕彰筛选");
    Set<String> opened=new HashSet<>();
    try{
      // The game remembers the previous scroll position. Return to the first column,
      // then scan overlapping groups, re-reading every card after each return.
      String prior="";
      for(int i=0;i<34;i++){
        String here=s.rosterCards().toString();
        if(here.equals(prior))break;
        prior=here;r.listDrag(()->hub()&&s.filtered(),295,429,1087,429,553);waitFrame(1010);
        require(hub()&&s.filtered(),"焕彰筛选已变化");
      }
      Paging paging=new Paging();
      for(int i=0;i<512&&!enough();i++){
        require(hub()&&s.filtered(),"未确认当前焕彰筛选");
        List<DemoSight.Entry> cards=s.rosterCards();
        DemoSight.Entry next=null;
        for(DemoSight.Entry e:cards){
          String id=DemoSight.key(e.name);
          if(recheck&&!review.contains(id))continue;
          if(!visited.contains(id)&&opened.add(id)){next=e;break;}
        }
        if(next==null){
          if(cards.isEmpty()){missing++;return;}
          DemoField frame=new DemoField(r.v.pixels,r.v.unitX(),r.v.unitY());
          if(paging.atEnd(cards.toString(),frame.scrollEnd(),1280-frame.dx(80)))return;
          stage("向右翻页 · 已检查 "+results.size()+" 位");
          int y=paging.stalled>=2?239:426;
          r.listDrag(()->hub()&&s.filtered(),938,y,457,y,613);waitFrame(990);continue;
        }
        paging.opened();
        String label=next.name;
        stage(label+" · 检查历期入口");
        String wanted=label;
        if(!ViewEntry.open(r,"焕彰器者 · "+wanted,next.pt,939,()->{
          if(!hub()||!s.filtered())return null;
          Point hit=null;
          for(DemoSight.Entry card:s.rosterCards())if(wanted.equals(card.name)){
            if(hit!=null)return null;
            hit=card.pt;
          }
          return hit;
        },s::detail,true)){
          require(hub()&&s.filtered(),"未能确认焕彰器者详情");unresolved(label,"未打开器者详情");continue;
        }
        if(s.detailName().isEmpty())waitFrame(684);
        if(s.detail()&&s.openAwake()==null)waitFrame(539);
        if(!s.detail()||s.openAwake()==null){
          unresolved(label,s.detail()?"器者详情未找到焕彰按钮":"器者详情未稳定");dismissToList();continue;
        }
        String readName=s.detailName();
        if(visited.contains(DemoSight.key(readName))){
          dismissToList();continue;
        }
        if(readName.length()>=label.length()&&!DemoSight.same(label,readName)){
          // Alternate OCR readings are cross-checked again against the full preparation title.
          label=readName;
        }
        if(!ViewEntry.open(r,"焕彰 · "+label,s.openAwake(),942,
            ()->s.detail()&&!readName.isEmpty()&&readName.equals(s.detailName())?s.openAwake():null,
            ()->s.page("焕彰"),false)){
          unresolved(label,"焕彰页未打开，检查解锁条件或引导");dismissToList();continue;
        }
        if(s.awarded()){
          if(recheck){
            waitFrame(275);
            if(!s.awarded()){unresolved(label,"首通标记未稳定");dismissToList();continue;}
            r.log("焕彰试用 · "+label+" · 已核实首通勾选");
          }
          visited.add(DemoSight.key(label));note(label,DONE);
        }else inspect(label,()->s.page("焕彰")?s.trialButton(false):null);
        dismissToList();
      }
      if(!enough())missing++;
    }finally{
      if(restore&&hub()&&s.filtered()){
        tap(s.filter(),984);
        require(hub()&&!s.filtered(),"未能恢复原焕彰筛选");
      }
    }
  }
  String run()throws Exception{
    require(!Store.accountKey(r.p).isEmpty(),"请先选择账号");
    if(recheck)restorePending();
    stage(recheck?"仅复核上次未确认的试用":"读取运营活动");
    try{
      if(!recheck)events();
      if(k==1&&!enough())roster();
      complete=true;
      r.home();
      return summary();
    }finally{
      save(!complete?"中途停止，已检查 "+results.size()+" 位":enough()?"已达到本次通关数量":
          missing>0||count(UNKNOWN)>0?"部分入口待核对":"已检查 "+results.size()+" 位");
    }
  }
}
