package cn.wuhua.daybook;

import android.content.SharedPreferences;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Account-scoped checkpoints for daily queues only. Store IDs and outcomes,
 * never credentials, screen contents or an unmasked account number. */
final class DailyProgress {
  final SharedPreferences db;
  final String key;
  final long day;
  private final JSONObject state;
  private String revision;
  private String active;
  static long day(long now){return Math.floorDiv(now+4L*3600000L,86400000L);}
  static String key(JSONObject profile){
    String id=Store.accountKey(profile);
    return id.isEmpty()?"":"daily-progress/"+UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
  }
  DailyProgress(Store store,JSONObject profile)throws Exception{
    this(store,profile,System.currentTimeMillis());
  }
  DailyProgress(Store store,JSONObject profile,long now)throws Exception{
    db=store.prefs;key=key(profile);day=day(now);
    revision=key.isEmpty()?"":db.getString(key,"");
    JSONObject prior=revision.isEmpty()?new JSONObject():new JSONObject(revision);
    if(!revision.isEmpty()&&!prior.has("day"))throw new IOException("日常续跑记录异常，请先核对");
    state=prior.optLong("day",-1)==day?prior:new JSONObject().put("day",day);
  }
  static List<String> jobs(JSONObject p){
    JSONArray all=Store.flatten(Store.order(p,false),Store.order(p,true));
    List<String> list=new ArrayList<>();
    for(int i=0;i<all.length();i++){
      String id=all.optString(i);
      if(!id.equals("sign")&&Store.enabled(p,id)&&!list.contains(id))list.add(id);
    }
    return list;
  }
  private void save()throws Exception{
    if(key.isEmpty())return;
    synchronized(DailyProgress.class){
      if(!revision.equals(db.getString(key,"")))throw new IOException("日常进度已变化，请重新核对");
      String next=state.toString();
      if(!db.edit().putString(key,next).commit())throw new IOException("未能保存日常进度，未继续操作");
      revision=next;
    }
  }
  boolean done(String id){return "done".equals(state.optString(id));}
  boolean pending(String id){return "pending".equals(state.optString(id));}
  boolean finished(JSONObject profile){
    if(!state.optBoolean("complete")||!done("sign"))return false;
    for(String id:jobs(profile))if(!done(id))return false;
    return true;
  }
  void enter(String id)throws Exception{
    if(day!=day(System.currentTimeMillis()))throw new TouchCheck.Failure("日常已跨过刷新时间，请重新核对");
    if(done(id)||pending(id))throw new IllegalStateException("任务已完成或需人工核对");
    active=id;
  }
  // A resumed tea visit can only continue an invitation. Never clear the brewing receipt.
  void resumeTea()throws Exception{
    if(active!=null||!pending("tea"))throw new IllegalStateException("没有待核对的品茗记录");
    if(day!=day(System.currentTimeMillis()))throw new TouchCheck.Failure("品茗记录已跨天，未续邀");
    active="tea";
  }
  boolean beforeCommit()throws Exception{
    if(active==null||key.isEmpty())return false;
    if(day!=day(System.currentTimeMillis()))throw new TouchCheck.Failure("日常已跨过刷新时间，未提交");
    if(!pending(active)){
      state.put(active,"pending").remove("complete");
      try{save();}catch(Exception e){throw new TouchCheck.Failure("未能记录日常提交，已停止操作");}
      return true;
    }
    return false;
  }
  void cancelled(boolean created)throws Exception{
    if(!created||active==null||!pending(active))return;
    state.remove(active);
    try{save();}catch(Exception e){throw new TouchCheck.Failure("未能撤销本次未发出的日常标记，请核对进度");}
  }
  void reconcileCollection()throws Exception{
    if(active!=null||!pending("collect"))throw new IllegalStateException("没有待核对的收取征集记录");
    if(day!=day(System.currentTimeMillis()))throw new TouchCheck.Failure("日常已跨过刷新时间，未更新征集记录");
    state.put("collect","done");
    try{save();}catch(Exception ex){
      state.put("collect","pending");throw new TouchCheck.Failure("征集记录更新失败，未重复领取");
    }
  }
  void settled(String id)throws Exception{
    if(id.equals(active)&&pending(id))completed(id);
  }
  void completed(String id)throws Exception{
    if(done(id))return;
    if(!id.equals(active))throw new IllegalStateException("日常任务已变化");
    state.put(id,"done");save();active=null;
  }
  void leave(){active=null;}
  void closeAccount()throws Exception{state.put("complete",true);save();}
  void clear()throws Exception{
    if(key.isEmpty())return;
    synchronized(DailyProgress.class){
      if(!revision.equals(db.getString(key,"")))throw new IOException("日常进度已变化，请重新打开页面");
      if(!db.edit().remove(key).commit())throw new IOException("未能清除日常续跑记录");
      revision="";
    }
  }
  static void finishBatch(Store store,List<JSONObject> profiles)throws Exception{
    synchronized(DailyProgress.class){
      SharedPreferences.Editor e=store.prefs.edit();
      for(JSONObject p:profiles){
        DailyProgress record=new DailyProgress(store,p);
        if(record.finished(p))e.remove(record.key);
      }
      if(!e.commit())throw new IOException("日常队列已完成，续跑记录清理失败");
    }
  }
  String summary(){
    int done=0;List<String> held=new ArrayList<>();
    List<String> ids=new ArrayList<>(Arrays.asList(Store.IDS));ids.add("sign");
    for(String id:ids){
      if(done(id))done++;
      if(pending(id))held.add(id.equals("sign")?"每日签到":Store.label(id));
    }
    if(done==0&&held.isEmpty())return "";
    return "完成 "+done+" 项"+(held.isEmpty()?"":" · 待核对 "+String.join("、",held));
  }
}
