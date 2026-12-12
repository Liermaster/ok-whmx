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
  static String stamp(Store s,JSONObject p){return s.prefs.getString(key(p),"首次使用时读取器者感应进度");}
  static boolean initialized(Runner r){return r.store.prefs.contains(key(r.p));}

  static final class Progress {
    final int level,current,limit;
    Progress(int lv,int n,int max){level=lv;current=n;limit=max;}
    String display(){return level+" 级 · "+(level==10?"已满":current+"/"+limit);}
    boolean capped(){return level==10||current>=limit;}
  }
  static boolean capped(String saved){
    if(saved.equals("已满")||saved.equals("10")||saved.equals("10 级 · 已满"))return true;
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
    // The strip moves with the relationship node. The last digit can be clipped
    // in the full-screen OCR when the background is dark.
    Progress best=null;
    for(Rect rect:new Rect[]{new Rect(40,501,986,691),Runner.ALL}){
      for(Ocr.Word w:r.v.words(rect)){
        if(w.box.centerX()>990||w.box.centerY()<491)continue;
        Progress value=parse(w.text);
        if(value==null)continue;
        if(best==null){best=value;continue;}
        if(value.level!=best.level||value.current!=best.current)return null;
        String old=""+best.limit,next=""+value.limit;
        if(next.startsWith(old))best=value;
        else if(!old.startsWith(next))return null;
      }
    }
    return best;
  }

  int badge()throws Exception{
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
  String detail()throws Exception{
    if(!a.title("器者"))return "";
    String name=new GameReader.Screen(r.v.words(Runner.ALL)).detailName();
    String key=RoleLabel.key(name);
    if(!names.containsKey(key)){
      Point point=r.v.anchored(335,622,0,720);
      String crop=RoleLabel.at(r.v,point.x,point.y,298,44);
      if(names.containsKey(crop)||name.isEmpty())key=crop;
    }
    return names.getOrDefault(key,PublicUpdates.name(name)?name:"");
  }
  void back()throws Exception{
    r.navigate(r.v.anchored(55,32,0,0));r.sleep(970);r.shot();
  }
  Progress readDetail(String name)throws Exception{
    a.require(!name.isEmpty()&&name.equals(detail()),"未确认当前器者");
    int level=badge();
    if(level==10){
      r.sleep(190);r.shot();
      return name.equals(detail())&&badge()==10?new Progress(10,0,0):null;
    }
    r.navigate(r.v.anchored(54,197,0,0));r.sleep(1000);r.shot();
    Progress value=null;
    for(int attempt=0;attempt<4;attempt++){
      if(a.sharePage()&&a.text("一键选择")&&!a.text("全部清空")){
        Progress observed=progress();
        if(observed!=null&&(level<1||observed.level==level)){
          if(value!=null&&value.display().equals(observed.display()))break;
          value=observed;
        }else value=null;
      }
      if(attempt==3){value=null;break;}
      r.sleep(340);r.shot();
    }
    a.require(a.sharePage(),"未能确认感应页");
    back();
    a.require(name.equals(detail()),"感应页返回后器者已变化");
    return value;
  }
  boolean roster()throws Exception{
    return new GameReader.Screen(r.v.words(Runner.ALL)).roster();
  }
  Point entry()throws Exception{
    if(!r.homeScreen())return null;
    Point fromLayout=HomeMenu.button(r.v,"readHomeRoster");
    return fromLayout!=null?fromLayout:r.first(new Rect(920,43,1102,251),"@readHomeRoster","=器者");
  }
  void open()throws Exception{
    r.shot();
    if(roster())return;
    r.home();
    r.openPage("器者列表",this::entry,
        ()->roster()?new Point():null,30000);
  }
  void first()throws Exception{
    String prev="";
    for(int i=0;i<32;i++){
      a.require(roster(),"未确认器者列表");
      StringBuilder labels=new StringBuilder();
      for(Ocr.Word w:new GameReader.Screen(r.v.words(Runner.ALL)).cards())labels.append(w.text);
      String here=labels.toString();
      if(!here.isEmpty()&&here.equals(prev)){
        a.click(74,193,1330);
        a.require(!detail().isEmpty(),"未确认首位器者");
        return;
      }
      prev=here;
      r.drag(276,437,1110,437,415);r.sleep(910);r.shot();
    }
    throw new Exception("未能回到器者列表开头");
  }
  String next(String previous)throws Exception{
    for(int i=0;i<2;i++){
      a.require(a.title("器者"),"器者详情已变化");
      r.drag(722,470,253,470,520);r.sleep(1040);r.shot();
      String next=detail();
      if(next.isEmpty()){r.sleep(560);r.shot();next=detail();}
      if(!next.isEmpty()&&!next.equals(previous))return next;
    }
    return "";
  }
  String read(Set<String> targets)throws Exception{
    if(Store.accountKey(r.p).isEmpty())throw new Exception("请选择账号后再检查好感");
    Set<String> found=new LinkedHashSet<>();
    if(targets!=null){
      for(String name:targets){
        open();a.actor(name);
        Progress value=readDetail(name);
        if(value==null)throw new Exception("未确认 "+name+" 的当前好感进度");
        r.store.setFavor(r.p,name,value.display());found.add(name);
        back();
      }
    }else{
      open();first();
      Set<String> visited=new LinkedHashSet<>();
      String name=detail();
      while(!name.isEmpty()&&visited.add(name)&&visited.size()<=Math.max(names.size()+15,200)){
        r.progress("器者好感 · "+visited.size()+" · "+name);
        Progress value=readDetail(name);
        if(value!=null){r.store.setFavor(r.p,name,value.display());found.add(name);}
        else r.log("好感待复核 · "+name+"，保留原记录");
        name=next(name);
      }
      if(found.isEmpty())throw new Exception("未读到器者好感");
      back();
      String time=new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.ROOT).format(new Date());
      r.store.prefs.edit().putString(key(r.p),time+" · 已读取 "+found.size()+" / "+visited.size()+" 位").apply();
    }
    r.home();
    String result=targets==null?"已记录 "+found.size()+" 位器者好感":String.join("、",found)+" · "+r.store.favor(r.p,found.iterator().next());
    r.log("好感度 · "+result);
    return result;
  }
  void refresh(String name)throws Exception{
    try{r.progress("复查好感 · "+name);read(Collections.singleton(name));}
    catch(Exception error){r.svc.guard(r.token);r.log("待复核 · "+name+" 好感度 · "+error.getMessage());r.home();}
  }
  String manual()throws Exception{return read(null);}
}
