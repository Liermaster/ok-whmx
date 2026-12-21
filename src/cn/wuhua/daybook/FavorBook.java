package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** The heart is the CURRENT level. The experience strip describes the NEXT level. */
final class FavorBook {
  final Runner r;
  final WeeklyActions a;
  final Map<String,String> names=new LinkedHashMap<>();
  final Set<String> refreshed=new LinkedHashSet<>();

  static final class Unconfirmed extends Exception {
    Unconfirmed(String message){super("好感度 · "+message);}
  }
  FavorBook(Runner r)throws Exception{
    this.r=r;
    a=new WeeklyActions(r);
    JSONArray people=new GameData(r.store).people;
    for(int i=0;i<people.length();i++){
      String name=people.getJSONObject(i).optString("name");
      if(!name.isEmpty())names.put(RoleLabel.key(name),name);
    }
  }
  static String key(JSONObject p){return "favorDetails."+Store.accountKey(p);}
  static String stamp(Store s,JSONObject p){
    String last=s.prefs.getString(key(p),null);
    if(last!=null)return last;
    return s.hasFavor(p)?"已有好感度记录 · 点击刷新全员":"首次使用时读取器者感应进度";
  }
  static boolean initialized(Runner r){
    return initialized(r.store,r.p);
  }
  static boolean initialized(Store store,JSONObject p){
    return store.prefs.contains(key(p))||store.hasFavor(p);
  }
  static final Progress MAX=new Progress(10,0,0);

  static final class Progress {
    final int level,current,limit;
    Progress(int lv,int n,int max){level=lv;current=n;limit=max;}
    String display(){return level+" 级 · "+(level==10?"已满":current+"/"+limit);}
    boolean capped(){return level==10||current>=limit;}
  }
  static boolean maxed(String saved){
    return saved.equals("已满")||saved.equals("10")||saved.equals(MAX.display());
  }
  static boolean capped(String saved){
    if(maxed(saved))return true;
    Matcher m=Pattern.compile("([0-9]{1,7})/([0-9]{1,7})$").matcher(saved);
    return m.find()&&Integer.parseInt(m.group(1))>=Integer.parseInt(m.group(2));
  }
  static final Pattern EXP=Pattern.compile("lv\\.?([2-9]|10)[:：]([0-9]{1,7})[/／]([0-9]{1,7})(?![0-9])");
  static Progress parse(String s){
    Matcher m=EXP.matcher(s.toLowerCase(Locale.ROOT).replace(" ",""));
    if(!m.find())return null;
    int limit=Integer.parseInt(m.group(3));
    if(limit<=0)return null;
    return new Progress(Integer.parseInt(m.group(1))-1,Integer.parseInt(m.group(2)),limit);
  }
  Progress progress()throws Exception{return progress(a);}
  static Progress progress(WeeklyActions a)throws Exception{
    Runner r=a.r;
    if(!a.sharePage())return null;
    // The strip moves with the node. One crop can clip the last digit of the
    // cost, another can include a background stroke as an extra digit. Prefer
    // a verified cost, but never resolve disagreement about the level or XP.
    Progress seen=null,verified=null;
    Rect lastNode=r.v.anchored(new Rect(680,580,993,685),640,720);
    for(Rect rect:new Rect[]{new Rect(40,501,986,691),Runner.ALL,lastNode}){
      if(rect==lastNode&&seen!=null&&seen.level!=9)continue;
      for(Ocr.Word w:r.v.words(rect)){
        if(w.box.centerX()>990||w.box.centerY()<491)continue;
        Progress value=parse(w.text);
        if(value==null)continue;
        if(seen!=null&&(value.level!=seen.level||value.current!=seen.current))return null;
        seen=value;
        Progress valid=FavorGain.confirmed(value);
        if(valid!=null)verified=valid;
      }
    }
    // Preserve the distinction between an unreadable cost and a missing strip
    // when checking the final promotion. Action callers still require confirmed().
    return verified!=null?verified:seen;
  }

  int badge()throws Exception{return badge(a);}
  static int badge(WeeklyActions actions)throws Exception{
    Runner r=actions.r;
    Point center=r.v.anchored(54,197,0,0);
    int pulse=0,red=0;
    for(int dx=-13;dx<=13;dx++){
      boolean white=false;
      for(int dy=-4;dy<=4;dy++){
        int x=center.x+Math.round(dx*r.v.unitX()),y=center.y+Math.round(dy*r.v.unitY());
        int c=r.v.pixels[y*1280+x];
        if(Color.green(c)>156&&Color.red(c)>190&&Color.blue(c)>138)white=true;
        if(Color.red(c)>120&&Color.red(c)-Color.green(c)>60)red++;
      }
      if(white)pulse++;
    }
    if(red<45)return -1;
    if(pulse>=21)return 10;
    for(int size:new int[]{18,22,29}){
      int n=WeeklyActions.integer(RoleLabel.at(r.v,center.x,center.y,size,size+4));
      if(n>0&&n<=9)return n;
    }
    return -1;
  }
  // Character artwork can obscure the small heading for a frame. Require the
  // detail controls as well, never identify a character from the artwork or level.
  static boolean detailPage(WeeklyActions a)throws Exception{
    boolean archive=a.text("器者档案");
    boolean training=a.text("深造")&&a.text("考核");
    return a.title("器者")&&(archive||training||a.text("换装"))
        ||archive&&training&&(a.text("致知")||a.text("换装"));
  }
  String detail()throws Exception{
    if(!detailPage(a))return "";
    String name=new GameReader.Screen(r.v.words(Runner.ALL)).detailName();
    String key=RoleLabel.key(name);
    if(names.containsKey(key))return names.get(key);
    Point point=r.v.anchored(335,622,0,720);
    String crop=RoleLabel.at(r.v,point.x,point.y,298,44);
    if(names.containsKey(crop))return names.get(crop);
    if(!key.isEmpty()){
      for(String full:names.keySet())if(full.length()>key.length()&&full.startsWith(key)){
        // A clipped last character is not another person. Trust only a
        // complete, independent crop or a second full nameplate on this page.
        String match="";
        for(Ocr.Word w:r.v.words(Runner.ALL)){
          if(!r.v.west.near(w,335,657,84,18))continue;
          String alt=RoleLabel.key(w.text);
          if(!alt.startsWith(key)||!names.containsKey(alt))continue;
          if(!match.isEmpty()&&!match.equals(alt))return "";
          match=alt;
        }
        for(int width:new int[]{198,238}){
          String alt=RoleLabel.at(r.v,point.x,point.y,width,36);
          if(!alt.startsWith(key)||!names.containsKey(alt))continue;
          if(!match.isEmpty()&&!match.equals(alt))return "";
          match=alt;
        }
        return match.isEmpty()?"":names.get(match);
      }
    }
    return PublicUpdates.name(name)&&key.equals(crop)?name:"";
  }
  void requireDetail(String expected)throws Exception{
    for(int i=0;i<5;i++){
      if(i>0){r.sleep(320);r.shot();}
      String name=detail();
      if(!name.isEmpty()&&(expected.isEmpty()||name.equals(expected)))return;
    }
    throw new Unconfirmed(expected.isEmpty()?"未确认首位器者":"未确认 "+expected+" 的器者详情");
  }
  // Both home() and company() can be entered from a tea preflight. Unwind one
  // verified page at a time. Do not press a gift or confirmation button.
  static boolean awakeningPage(Runner r)throws Exception{
    WeeklyActions a=new WeeklyActions(r);
    return (a.title("焕彰")||a.title("煥彰"))&&(a.text("焕彰试用")||a.text("焕彰详情")||
        a.text("进修为")||a.text("焕彰·感闻")||a.text("属性提升")||a.text("已提升至最高"));
  }
  static Point returnButton(Runner r)throws Exception{
    WeeklyActions a=new WeeklyActions(r);
    FavorOrder order=new FavorOrder(a);
    if(order.dialog())return order.cancel();
    if(roster(a)||detailPage(a)||awakeningPage(r)||a.sharePage()&&a.text("一键选择")&&!a.text("全部清空"))
      return r.pageBack();
    return null;
  }
  void back()throws Exception{
    r.navigate(r.pageBack());r.sleep(970);r.shot();
  }
  Progress readDetail(String name)throws Exception{
    Progress value=openProgress(name);
    if(value==MAX||value==null&&name.equals(detail()))return value;
    back();
    requireDetail(name);
    return value;
  }
  // Return on the progress page for callers which need the actual next node.
  // A confirmed max heart stays on the character detail page.
  Progress openProgress(String name)throws Exception{
    if(name.isEmpty())throw new Unconfirmed("未确认当前器者");
    requireDetail(name);
    int level=badge();
    if(level==10){
      for(int i=0;i<4;i++){
        r.sleep(i==0?190:320);r.shot();
        if(name.equals(detail())&&badge()==10)return MAX;
      }
      requireDetail(name);
      return null;
    }
    if(!ViewEntry.open(r,"感应 · "+name,r.v.anchored(54,197,0,0),1000,
        ()->name.equals(detail())&&badge()!=10?r.v.anchored(54,197,0,0):null,
        a::sharePage,false)){
      if(name.equals(detail()))return null;
      throw new Unconfirmed("未确认 "+name+" 的感应页");
    }
    Progress value=null;
    // A sparkle crosses the digits periodically. Wait for two clean frames,
    // never fill in an obscured digit or turn a partial reading into a cap.
    final int attempts=6;
    for(int attempt=0;attempt<attempts;attempt++){
      if(a.sharePage()&&a.text("一键选择")&&!a.text("全部清空")){
        Progress observed=FavorGain.confirmed(progress());
        if(observed!=null&&(level<1||observed.level==level)){
          if(value!=null&&value.display().equals(observed.display()))break;
          value=observed;
        }else value=null;
      }
      if(attempt==attempts-1){value=null;break;}
      r.sleep(340);r.shot();
    }
    if(name.equals(detail()))return null; // No page transition. Do not go back twice.
    if(!a.sharePage()||!a.text("一键选择")||a.text("全部清空"))
      throw new Unconfirmed("未能确认 "+name+" 的感应页");
    return value;
  }
  static boolean roster(WeeklyActions a)throws Exception{
    return new GameReader.Screen(a.r.v.words(Runner.ALL)).roster();
  }
  boolean roster()throws Exception{return roster(a);}
  Point entry()throws Exception{
    if(!r.homeScreen())return null;
    Point fromLayout=HomeMenu.button(r.v,"readHomeRoster");
    return fromLayout!=null?fromLayout:r.first(new Rect(920,43,1102,251),"@readHomeRoster","=器者");
  }
  void open()throws Exception{
    r.shot();
    if(roster()||new FavorOrder(a).dialog())return;
    r.home();
    r.openPage("器者列表",this::entry,
        ()->roster()?new Point():null,30000);
  }
  void first()throws Exception{
    String prev="";
    for(int i=0;i<32;i++){
      if(!roster())throw new Unconfirmed("未确认器者列表");
      StringBuilder labels=new StringBuilder();
      for(Ocr.Word w:new GameReader.Screen(r.v.words(Runner.ALL)).cards())labels.append(w.text);
      String here=labels.toString();
      if(!here.isEmpty()&&here.equals(prev)){
        boolean entered=ViewEntry.open(r,"首位器者",r.v.anchored(74,193,0,0),1330,()->{
          if(!roster()||new FavorOrder(a).dialog())return null;
          StringBuilder now=new StringBuilder();
          for(Ocr.Word w:new GameReader.Screen(r.v.words(Runner.ALL)).cards())now.append(w.text);
          return here.equals(now.toString())?r.v.anchored(74,193,0,0):null;
        },()->!detail().isEmpty(),true);
        if(!entered)throw new Unconfirmed("未确认首位器者");
        return;
      }
      prev=here;
      r.listDrag(this::roster,276,437,1110,437,415);r.sleep(910);r.shot();
    }
    throw new Exception("未能回到器者列表开头");
  }
  String next(String previous)throws Exception{
    for(int i=0;i<2;i++){
      requireDetail(previous);
      r.listDrag(()->previous.equals(detail()),722,470,253,470,520);r.sleep(1040);r.shot();
      String here="";
      for(int frame=0;frame<5;frame++){
        if(frame>0){r.sleep(310);r.shot();}
        here=detail();
        if(!here.isEmpty()&&!here.equals(previous))return here;
        if(previous.equals(here)&&frame>=2)break;
      }
      if(!previous.equals(here))throw new Unconfirmed(previous+" 后未能确认下一位器者");
    }
    return "";
  }
  String read(Set<String> targets)throws Exception{
    if(Store.accountKey(r.p).isEmpty())throw new Exception("请选择账号后再检查好感");
    Set<String> found=new LinkedHashSet<>();
    if(targets!=null){
      for(String name:targets){
        open();a.actor(name,this);
        Progress value=readDetail(name);
        if(value==null)throw new Exception("未确认 "+name+" 的当前好感进度");
        r.store.setFavor(r.p,name,value.display());found.add(name);
        back();
      }
    }else{
      open();
      FavorOrder order=new FavorOrder(a);
      order.apply();
      first();
      Set<String> visited=new LinkedHashSet<>();
      boolean returned=false;
      String name=detail();
      while(!name.isEmpty()&&visited.add(name)&&visited.size()<=Math.max(names.size()+15,200)){
        r.progress("器者好感 · "+visited.size()+" · "+name);
        Progress value=readDetail(name);
        if(value!=null){r.store.setFavor(r.p,name,value.display());found.add(name);}
        else r.log("好感待复核 · "+name+"，保留原记录");
        // An experience strip can be capped below Lv.10. Only a twice-confirmed
        // max-level badge makes the remainder of this ascending roster certain.
        if(value!=null&&value.level==10){
          r.log("好感度 · "+name+" 是首位满级器者，后续只读名单");
          back();
          returned=true;
          Set<String> rest=new FavorTail(this,order).read(name,visited);
          r.svc.check(r.token);
          r.store.setFullFavor(r.p,rest);
          found.addAll(rest);
          visited.addAll(rest);
          r.log("好感度 · 已将后续 "+rest.size()+" 位器者记为满级");
          break;
        }
        name=next(name);
      }
      if(found.isEmpty())throw new Unconfirmed("未读到器者好感");
      if(!returned&&!name.isEmpty()&&!name.equals(visited.iterator().next()))
        throw new Unconfirmed("列表顺序未确认，已保留本次读取的 "+found.size()+" 位");
      if(!returned)back();
      String time=new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.ROOT).format(new Date());
      r.store.prefs.edit().putString(key(r.p),time+" · 已读取 "+found.size()+" / "+visited.size()+" 位").apply();
    }
    r.home();
    refreshed.addAll(found);
    String result=targets==null?"已记录 "+found.size()+" 位器者好感":String.join("、",found)+" · "+r.store.favor(r.p,found.iterator().next());
    r.log("好感度 · "+result);
    return result;
  }
  void beforeTea()throws Exception{
    if(initialized(r))return;
    try{manual();}
    catch(Unconfirmed e){
      r.svc.check(r.token);
      r.log("好感度全量检查待复核 · "+e.getMessage()+"，品茗结算后仅更新本次器者");
      r.home();
    }
  }
  String manual()throws Exception{return read(null);}
}
