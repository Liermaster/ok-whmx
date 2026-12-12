package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import java.util.regex.*;
import java.time.*;
import org.json.JSONObject;

final class WeeklyBoard {
  final Runner r;
  final TaskRewards tasks;
  static final Pattern FRACTION=Pattern.compile("([0-9]{1,2})[/／]([0-9]{1,2})");
  WeeklyBoard(Runner r){this.r=r;tasks=new TaskRewards(r,true);}

  static String key(JSONObject p){return "weekly.progress."+Store.accountKey(p);}
  static String week(){
    LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
    return today.minusDays(today.getDayOfWeek().getValue()-1).toString();
  }
  static JSONObject cached(Store store,JSONObject p){
    try{
      JSONObject data=new JSONObject(store.prefs.getString(key(p),"{}"));
      if(week().equals(data.optString("week")))return data;
    }catch(Exception ignored){}
    return new JSONObject();
  }
  void save(JSONObject data)throws Exception{
    data.put("week",week()).put("at",new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.ROOT).format(new Date()));
    r.store.prefs.edit().putString(key(r.p),data.toString()).apply();
  }
  static int identify(String t){
    if(t.contains("同享")&&t.contains("感应物资"))return 0;
    if(t.contains("物质交换机")&&t.contains("合成"))return 1;
    if(t.contains("器者等级提升"))return 2;
    if(t.contains("装备等级提升"))return 3;
    if(t.contains("分解")&&t.contains("装备"))return 4;
    if(t.contains("基础训练")&&t.contains("关卡"))return 5;
    return -1;
  }
  static int count(String t,int goal){
    t=Vision.norm(t);
    if(t.equals("领取")||t.equals("已领取")||t.equals("已完成")||t.equals("可领取"))return goal;
    Matcher m=FRACTION.matcher(t);
    if(!m.matches()||Integer.parseInt(m.group(2))!=goal)return -1;
    int n=Integer.parseInt(m.group(1));
    return n>goal?-1:n;
  }
  static class Row{
    final int n,y;Row(int n,int y){this.n=n;this.y=y;}
  }
  Map<Integer,Row> rows()throws Exception{
    if(!tasks.selected())throw new Exception("未确认周常任务页");
    Map<Integer,Row> out=new LinkedHashMap<>();
    List<Ocr.Word> words=r.v.words(Runner.ALL);
    for(Ocr.Word w:words){
      int x=w.box.centerX(),y=w.box.centerY(),k=identify(w.text);
      if(x<290||x>960||y<264||y>697||k<0)continue;
      int goal=WeeklyProject.GOAL[k],got=-1;
      for(Ocr.Word a:words){
        if(a.box.centerX()<1062||Math.abs(a.box.centerY()-y)>19)continue;
        got=count(a.text,goal);
        if(got>=0)break;
      }
      if(got<0)got=count(RoleLabel.at(r.v,1124,y,98,41),goal);
      if(got>=0)out.put(k,new Row(got,y));
    }
    return out;
  }
  void scroll(boolean down)throws Exception{
    if(!tasks.selected())throw new Exception("周常页面已变化");
    r.drag(767,down?606:303,766,down?351:664,down?650:275);
    r.sleep(940);r.shot();
  }
  String signature()throws Exception{
    StringBuilder s=new StringBuilder();
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(w.box.centerX()>302&&w.box.centerX()<911&&w.box.centerY()>269&&w.text.length()>4)s.append(w.text);
    }
    return s.toString();
  }
  void top()throws Exception{
    tasks.openList();
    String prev=signature();
    for(int i=0;i<9;i++){
      scroll(false);
      String next=signature();
      if(!next.isEmpty()&&next.equals(prev))return;
      prev=next;
    }
    throw new Exception("未能定位周常列表顶部");
  }
  JSONObject scan()throws Exception{
    top();
    JSONObject data=new JSONObject();
    String prev="";
    for(int i=0;i<14;i++){
      Map<Integer,Row> found=rows();
      if(!found.isEmpty()){
        r.sleep(240);r.shot();
        Map<Integer,Row> again=rows();
        for(int k:found.keySet())if(again.containsKey(k)&&again.get(k).n==found.get(k).n)
          data.put(""+k,found.get(k).n);
      }
      r.progress("已核对 "+data.length()+" / 6 项");
      String here=signature();
      if(data.length()==6||!here.isEmpty()&&prev.equals(here))break;
      prev=here;scroll(true);
    }
    if(data.length()==0)throw new Exception("未读到本周进度，已保留原记录");
    save(data);return data;
  }

  // Never infer an unfinished task from a missing or partially visible row.
  int locate(int k,boolean enter)throws Exception{
    top();
    String prev="";
    for(int i=0;i<14;i++){
      Row first=rows().get(k);
      if(first!=null){
        r.sleep(320);r.shot();Row again=rows().get(k);
        if(again==null||again.n!=first.n||Math.abs(again.y-first.y)>5)throw new Exception("周常进度尚未稳定");
        JSONObject data=cached(r.store,r.p);save(data.put(""+k,again.n));
        int need=WeeklyProject.GOAL[k]-again.n;
        if(enter&&need>0){
          r.navigate(new Point(1180,again.y));r.sleep(1250);
        }
        return need;
      }
      String here=signature();
      if(!here.isEmpty()&&prev.equals(here))break;
      prev=here;scroll(true);
    }
    throw new Exception("未读到「"+WeeklyProject.TASKS[k]+"」进度");
  }
}
