package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** Navigation and read-only discovery. Never presses Start, sweep, or a resource dialog. */
final class EventBoard {
  static final String EVENT="山河育灵", MAP="持正护法";
  static final String[] TABS={"兴波","起浪","镇海"};
  final Runner r;
  final Vision v;
  final GameReader reader;
  final Set<String> verifiedClears=new LinkedHashSet<>();

  // An unopened later stage must not erase the proof from an earlier one.
  // Call only after the scan transaction has closed. Never publish partial rows.
  void keepClears()throws Exception{
    if(verifiedClears.isEmpty()||!r.scope.owns(r))return;
    EventHistory history=new EventHistory(r.store,r.p,reader.editions.get(EVENT));
    for(String name:verifiedClears)history.remember(name);
    history.save();
  }
  EventBoard(GameReader g){r=g.r;v=r.v;reader=g;}

  static String name(int tab,int n){return TABS[tab]+"·"+String.format(Locale.ROOT,"%02d",n);}
  static int number(String label){
    try{return Integer.parseInt(label.substring(label.indexOf('·')+1));}
    catch(Exception ignored){return -1;}
  }
  static int tab(String name){
    for(int i=0;i<TABS.length;i++)if(name.startsWith(TABS[i]+"·"))return i;
    return -1;
  }
  static String label(String text){
    String raw=GameReader.Screen.stageName(text);
    if(raw.isEmpty())raw=EventLayout.clean(text).replaceAll("\\s+","")
        .replaceFirst("^.*?(兴波|起浪|镇海)[^0-9]*(\\d{1,2})$","$1·$2");
    int n=number(raw),t=tab(raw);
    return t>=0 && n>0 && n<100?name(t,n):"";
  }
  static final class MapPage {
    final TreeMap<Integer,Point> cards=new TreeMap<>();
    final Point[] tabs=new Point[3];
    int active=-1;
    void add(List<Ocr.Word> words){
      for(Ocr.Word w:words){
        int x=w.box.centerX(),y=w.box.centerY();
        if(y>=515 && y<700){
          String t=EventLayout.clean(w.text);
          for(int i=0;i<3;i++)if(t.equals(TABS[i]))tabs[i]=new Point(x,y);
        }
        if(y<75||y>510||x<=42||x>1240)continue;
        String n=label(w.text);
        if(n.isEmpty())continue;
        int t=tab(n);
        if(active==-1)active=t;
        if(active!=t){active=-2;continue;}
        cards.put(number(n),new Point(x,y));
      }
    }
    boolean valid(){return active>=0&&!cards.isEmpty()&&tabs[0]!=null&&tabs[1]!=null&&tabs[2]!=null
        &&tabs[0].x<tabs[1].x&&tabs[1].x<tabs[2].x;}
    boolean same(MapPage b){
      if(b==null || active!=b.active|| !cards.keySet().equals(b.cards.keySet()))return false;
      for(int n:cards.keySet())if(Math.abs(cards.get(n).x-b.cards.get(n).x)>14)return false;
      return true;
    }
  }
  MapPage map()throws Exception{
    MapPage p=new MapPage();
    p.add(v.words(Runner.ALL));
    if(!p.valid()){
      p.add(v.words(v.layoutArea(new Rect(232,561,1064,679))));
      if(p.tabs[0]!=null && p.tabs[1]!=null && p.tabs[2]!=null)
        p.add(v.words(v.layoutArea(new Rect(0,74,1280,421))));
    }
    if(!p.valid() && p.active>=0 && p.cards.size()>=2 &&
        v.words(Runner.ALL).stream().anyMatch(w->w.text.contains(MAP))) {
      for(int i=0;i<3;i++)if(p.tabs[i]==null)p.tabs[i]=v.anchored(420+219*i,618,640,720);
    }
    return p.valid()?p:null;
  }
  static final class Prep {
    String name="",team="";
    int cost=-1;
    Point start,quick,selector;
    boolean menu;
    boolean sweep(){return quick!=null;}
    void add(List<Ocr.Word> words){
      for(Ocr.Word w:words){
        int x=w.box.centerX(),y=w.box.centerY();
        if(x<520&&y>=65&&y<230&&!label(w.text).isEmpty())name=label(w.text);
        if(y<537)continue;
        String t=EventLayout.clean(w.text);
        if(t.equals("开始")&&x>895)start=new Point(x,y);
        if((t.equals("速通")||t.equals("扫荡"))&&x>835)quick=new Point(x,y);
        if(x<233&&y>575&&t.length()>0&&(w.text.contains("▲")||w.text.contains("▼"))){
          team=t;menu=w.text.contains("▼");selector=new Point(x,y);
        }
        if(x>920&&w.text.trim().matches("[-−][0-9]{1,3}"))cost=Integer.parseInt(w.text.trim().substring(1));
      }
    }
  }
  Prep prep()throws Exception{
    Prep p=new Prep();
    GameReader.Screen f=new GameReader.Screen(v.words(Runner.ALL));
    if(EventLayout.prepTitle(f).isEmpty()&&!f.has("胜利条件")&&!f.has("战斗"))return null;
    p.add(f.words);
    if(p.name.isEmpty())p.add(v.words(v.layoutArea(new Rect(121,81,481,153))));
    if(p.start==null||p.quick==null||p.cost<0)p.add(v.words(v.anchored(new Rect(941,605,1280,711),1280,720)));
    if(p.selector==null){
      List<Ocr.Word> words=v.words(v.anchored(new Rect(14,625,213,697),0,720));
      p.add(words);
      if(p.selector==null && words.size()==1){
        Ocr.Word w=words.get(0);p.team=EventLayout.clean(w.text);p.selector=GameReader.center(w);
      }
    }
    return p.name.isEmpty()||p.start==null?null:p;
  }
  void snapshot()throws Exception{
    r.shot();
  }
  void back()throws Exception{
    r.touch(r.pageBack());r.sleep(1120);
  }
  MapPage waitMap(int target)throws Exception{
    // A reconnect can swallow Back and restore the exact same preparation
    // page. Retry only on a positively identified stage, never on a loading frame.
    int retries=0;
    for(int i=0;i<13;i++){
      snapshot();MapPage p=map();
      if(p==null && i>=3+retries*3 && retries<3 && prep()!=null){
        retries++;back();continue;
      }
      if(p!=null && (target<0||p.active==target))return p;
      r.sleep(360);
    }
    throw new Exception("未确认"+(target<0?MAP:TABS[target])+"关卡地图");
  }
  boolean enter(boolean scan)throws Exception{
    TrialScreen dialog=new TrialScreen(r);
    boolean direct=new StartNavigation().reach(r,dialog,scan?"检查活动更新":"自动活动",()->{
      GameReader.Screen page=new GameReader.Screen(v.words(Runner.ALL));
      if(EVENT.equals(page.title())||page.words.stream().anyMatch(w->w.text.contains(MAP)&&w.box.centerY()<66))
        return true;
      if(map()!=null||prep()!=null)return true;
      return scan && !page.title().isEmpty() && reader.editions.containsKey(page.title())
          && EventLayout.overview(page);
    });
    if(!direct){
      if(!"开放中".equals(new GameData(r.store).eventStatus.get(EVENT))){
        if(scan)return false;
        throw new Exception(EVENT+" 当前未开放");
      }
      new Play(r).openEvent(new String[]{EVENT,MAP});
      waitMap(-1);return true;
    }
    if(map()!=null)return true;
    if(v.words(Runner.ALL).stream().anyMatch(w->w.text.contains(MAP)&&w.box.centerY()<66)){
      waitMap(-1);return true;
    }
    if(prep()!=null){back();waitMap(-1);return true;}
    GameReader.Screen screen=new GameReader.Screen(v.words(Runner.ALL));
    if(EVENT.equals(screen.title())){
      Point hit=r.tpl("branchShanheLabel");
      if(hit==null)for(Ocr.Word a:screen.words)
        if(a.text.contains(MAP)&&a.box.centerX()>795)hit=GameReader.center(a);
      if(hit==null)throw new Exception("未找到"+MAP+"入口");
      r.touch(hit);r.sleep(1230);waitMap(-1);return true;
    }
    if(!scan)throw new Exception("未确认活动地图，请检查当前活动是否开放");
    return false;
  }
  MapPage select(int t)throws Exception{
    MapPage p=waitMap(-1);
    if(p.active==t)return p;
    r.touch(p.tabs[t]);r.sleep(840);return waitMap(t);
  }
  MapPage move(int t,boolean forward,boolean small)throws Exception{
    int dx=small?158:298;
    if(!forward)dx=-dx;
    r.listDrag(()->{MapPage page=map();return page!=null&&page.valid()&&page.active==t;},640+dx,390,640-dx,390,small?610:535);
    r.sleep(1260);
    return waitMap(t);
  }
  // A list can reopen in the middle after a fight. Seek by actual card number
  // and re-read the card after every swipe or return from a detail screen.
  MapPage seek(int t,int n)throws Exception{
    MapPage p=select(t);
    boolean reversed=false,previous=true;
    int unchanged=0;
    for(int i=0;i<32;i++){
      if(p.cards.containsKey(n))return p;
      boolean forward=n>p.cards.firstKey();
      if(i>0 && forward!=previous)reversed=true;
      previous=forward;
      MapPage next=move(t,forward,reversed||unchanged>0);
      unchanged=p.same(next)?unchanged+1:0;
      if(unchanged>=2){
        if(forward && n==next.cards.lastKey()+1)return null;
        throw new Exception("关卡编号不连续，未确认 "+name(t,n));
      }
      p=next;
    }
    throw new Exception("未能定位 "+name(t,n));
  }
  Prep open(int t,int n)throws Exception{
    String wanted=name(t,n);
    MapPage p=seek(t,n);
    if(p==null)return null;
    for(int attempt=0;attempt<3;attempt++){
      Point at=p.cards.get(n);
      if(at==null||p.active!=t)break;
      int x=at.x-Math.round((attempt==0?92:attempt==1?0:54)*v.unitX());
      int y=at.y+Math.round((attempt==1?0:76)*v.unitY());
      if(x<34)x=at.x;
      long version=v.layoutVersion;
      r.sleep(195);snapshot();
      MapPage stable=map();
      if(stable==null||stable.active!=t)throw new Exception("活动地图变化，未打开关卡");
      if(v.layoutVersion!=version||!ScreenGeometry.close(at,stable.cards.get(n),6)){p=stable;continue;}
      r.checkedTouch(new Point(x,y));r.sleep(1120);
      for(int j=0;j<6;j++){
        snapshot();
        Prep detail=prep();
        if(detail!=null){
          if(!wanted.equals(detail.name))throw new Exception("打开了 "+detail.name+"，与 "+wanted+" 不符");
          return detail;
        }
        MapPage now=map();
        if(now!=null && j>=2){p=now;break;}
        r.sleep(360);
      }
      p=waitMap(t);
    }
    throw new Exception("未能进入 "+wanted+"，请核对开放和解锁状态");
  }

  // The floating control can cover the fixed-rewards caption. On the known
  // landscape layout require two complete icon rows and the exact stage.
  JSONObject rewards(String wanted,int cost)throws Exception{
    Prep open=prep();
    if(open==null || !wanted.equals(open.name) || !open.sweep() || open.selector!=null)return null;
    GameReader.Screen page=new Play(r).sweepPreparation();
    if(open.cost>=0 && cost>=0 && open.cost!=cost)return null;
    if(cost<0)cost=open.cost;
    if(cost<0){
      SweepEnergy energy=new SweepEnergy(r,0);
      cost=energy.stageCost(energy.costIcon());
    }
    if(cost<=0)return null;
    if(page.prep()){
      JSONObject direct=reader.readStage(page,v.pixels,wanted,cost);
      if(direct!=null)return direct;
    }
    if(v.unitX()<.995f||v.unitY()<.995f)return null;
    ShelfRewards icons=new ShelfRewards(r.store);
    icons.scope(EVENT+"/"+reader.editions.get(EVENT));
    JSONArray fixed=icons.row(v.pixels,371),random=icons.row(v.pixels,525);
    if(fixed==null||random==null||fixed.length()==0||random.length()==0)return null;
    return reader.stageIdentity(wanted).put("verified",true).put("cost",cost)
        .put("repeatable",true).put("fixed",fixed).put("random",random)
        .put("note","游戏内重复掉落，数量待核");
  }

  String inspect(EventUpdate update)throws Exception{
    reader.event=EVENT;reader.section=MAP;reader.startedAtEvent=EVENT;
    reader.requestedSection=MAP;reader.eventsOnly=true;
    String edition=reader.editions.get(EVENT);
    if(edition==null || !"开放中".equals(new GameData(r.store).eventStatus.get(EVENT)))
      throw new Exception("本期活动时间待确认，旧资料已保留");
    JSONArray rows=new JSONArray();
    int quick=0,passed=0;
    boolean owned=r.scope.owns(r);
    EventHistory history=new EventHistory(r.store,r.p,edition,owned);
    TrialScreen marks=new TrialScreen(r);
    for(int t=0;t<TABS.length;t++){
      reader.currentTab=TABS[t];
      for(int n=1;n<=99;n++){
        String wanted=name(t,n);
        r.stage("检查活动更新 · "+TABS[t],"查找 "+wanted);
        Prep p=open(t,n);
        if(p==null){
          if(n==1)throw new Exception("没有确认 "+wanted);
          r.log("活动 · "+TABS[t]+" 已核对 "+(n-1)+" 关");break;
        }
        boolean grade=EventHistory.clear(marks);
        r.sleep(280);snapshot();
        Prep confirmed=prep();
        if(confirmed==null||!confirmed.name.equals(wanted)||p.sweep()!=confirmed.sweep())
          throw new Exception(wanted+" 战前页未稳定，原资料已保留");
        String kind=p.sweep()?"战斗 · 可速通":"战斗";
        JSONObject row=reader.stageIdentity(wanted).put("battle",true).put("repeatable",p.sweep());
        if(confirmed.cost>=0)row.put("cost",confirmed.cost);
        if(grade && EventHistory.clear(marks)){
          history.remember(wanted);
          verifiedClears.add(wanted);
        }
        if(r.scope.owns(r)?history.passed(wanted):verifiedClears.contains(wanted))passed++;
        r.log("活动 · "+history.label(wanted)+" · "+kind);
        rows.put(row);
        if(p.sweep()){
          quick++;
          reader.requestedStage=wanted;
          reader.mapStages.clear();reader.mapStages.add(wanted);
          Point reward=reader.rewardTab(new GameReader.Screen(v.words(Runner.ALL)));
          if(reward!=null){
            r.touch(reward);r.sleep(660);
            String previous="";
            for(int k=0;k<3;k++){
              snapshot();
              JSONObject observed=rewards(wanted,confirmed.cost);
              if(observed!=null && previous.equals(observed.toString())){
                String key=reader.stageKey(wanted);
                Discovery.remember(r.store,"stages",key,observed);
                reader.checkedStages.add(key);
                break;
              }
              previous=observed==null?"":observed.toString();
              r.sleep(250);
            }
          }
          JSONObject drop=Discovery.group(update.staged,"stages").optJSONObject(reader.stageKey(wanted));
          if(reader.checkedStages.contains(reader.stageKey(wanted))&&drop!=null){
            row.put("drops","\n固定掉落　"+GameData.join(drop.optJSONArray("fixed"),"、")
              +"\n随机掉落　"+GameData.join(drop.optJSONArray("random"),"、"));
          }else row.put("drops","　掉落待核");
          reader.requestedStage="";
        }
        back();
      }
    }
    String result=MAP+" · "+rows.length()+" 个战斗关 · "+quick+" 个可速通 · "+passed+" 个已通过";
    String time=new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.getDefault()).format(new java.util.Date());
    history.board.put("rows",rows).put("scannedAt",time);
    if(owned&&!r.scope.owns(r))throw new Exception("窗口变化，未提交活动进度");
    if(owned)history.save();
    r.svc.check(r.token);
    update.publish(EVENT,result+"\n"+history.details());
    return result;
  }
}
