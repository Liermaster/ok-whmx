package cn.wuhua.daybook;

import java.util.*;
import org.json.*;

final class Awakening {
  static String key(JSONObject p,String n){
    String phone=Phones.full(p.optString("phone")),channel=p.optString("pkg");
    return phone.isEmpty()||channel.isEmpty()?"":"awakenStage2/"+channel+"/"+phone+"/"+n;
  }
  static int level(Store store,JSONObject p,String n){
    String k=key(p,n);
    return k.isEmpty()?-1:store.prefs.getInt(k,-1);
  }
  private static String markKey(JSONObject p,String n){
    String s=key(p,n);return s.isEmpty()?"":s+"/badge";
  }
  static void mark(Runner r,String n,boolean enabled){
    String k=markKey(r.p,n);
    if(k.isEmpty())return;
    int prior=level(r.store,r.p,n);
    android.content.SharedPreferences.Editor edit=r.store.prefs.edit().putInt(k,enabled?1:0);
    if(prior>=0&&(prior>=3)!=enabled)edit.remove(key(r.p,n));
    edit.apply();
    GameData.prefs(r.store).edit().putBoolean("awaken."+n,true).apply();
  }
  // Roster badges do not determine an exact phase.
  static int classification(Store s,JSONObject p,String name){
    int known=level(s,p,name);
    if(known>=0)return known;
    String key=markKey(p,name);
    if(key.isEmpty())return -1;
    int badge=s.prefs.getInt(key,-1);
    return badge==1?7:badge==0?-2:-1;
  }
  static int group(int n){return n==-1?2:n<3?0:1;}
  static void save(Runner r,String n,int level){
    String k=key(r.p,n);
    if(k.isEmpty()||level<0||level>6)return;
    r.store.prefs.edit().putInt(k,level).putInt(markKey(r.p,n),level>=3?1:0).apply();
  }
  static String state(int stage){
    switch(stage){
      case -2:return "未焕彰 · 列表已核实";
      case 7:return "已焕彰 · 列表已核实";
      case 0:return "未焕彰 · 待进修至优异";
      case 1:return "未焕彰 · 待进修至特出";
      case 2:return "未焕彰 · 待开启感闻";
      case 3:return "已焕彰 · 已开启感闻";
      case 4:case 5:return "已焕彰 · 属性提升 "+(stage-3)+"/3";
      case 6:return "已焕彰 · 已满级";
      default:return "本号待核实";
    }
  }
  static String label(Store store,JSONObject p,String n){
    return n.isEmpty()?"请选择":n+" · "+state(classification(store,p,n));
  }
  static int order(int n){return n==-1?1:n<3?0:n==6?3:2;}
  static void pick(Main m,List<String> all,Map<String,String> ranks){
    Map<String,Integer> levels=new HashMap<>();
    int[] counts=new int[3];
    for(String n:all){
      int lv=classification(m.store,m.p,n);levels.put(n,lv);
      counts[group(lv)]++;
    }
    all.sort(Comparator.comparingInt(n->order(levels.get(n))));
    m.select("本号焕彰进度",Arrays.asList("全部 · "+all.size(),"未焕彰 · "+counts[0],"已焕彰 · "+counts[1],"待核实 · "+counts[2]),i->{
      List<String> names=new ArrayList<>(),labels=new ArrayList<>();
      for(String n:all){
        int lv=levels.get(n);
        if(i!=0&&i!=group(lv)+1)continue;
        names.add(n);labels.add(n+" · "+state(lv));
      }
      if(names.isEmpty()){m.toast("本分类暂无器者");return;}
      m.selectPerson("选择焕彰器者",labels,names,ranks,j->WeeklyProject.save(m,"growWho3",names.get(j)));
    });
  }
  // The roster filter only says this role supports the feature. Inspect the
  // actual phase on the current account; the read-only scan never submits.
  static int scan(Runner r,String n,JSONObject data)throws Exception{
    GrowthRun g=new GrowthRun(r,n,3,1,data);
    if(!g.a.guest(n)||!g.a.title("器者")||
       g.a.exact("焕彰",1064,535,50,26)==null&&g.a.exact("煥彰",1064,535,50,26)==null)return -1;
    if(!g.openAwakening(1080)){
      g.check(g.a.title("器者")&&g.a.guest(n),"未确认焕彰原页");
      return -1;
    }
    int stage=-1;
    try{
      if(g.a.text("点击任意")||g.a.text("通过以上")||g.a.text("器者可通过"))r.v.middle.click(g.a,1133,590,790);
      g.confirmedPhase();stage=g.level;
      r.sleep(250);r.shot();g.confirmedPhase();
      if(stage!=g.level)stage=-1;
    }catch(Exception e){r.svc.check(r.token);stage=-1;}
    if(g.a.title("焕彰")||g.a.title("煥彰"))new FavorBook(r).back();
    g.check(g.a.title("器者")&&g.a.guest(n),"未返回原器者，停止焕彰检查");
    if(stage>=0)save(r,n,stage);
    return stage;
  }
}
