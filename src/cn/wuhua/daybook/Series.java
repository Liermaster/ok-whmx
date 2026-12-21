package cn.wuhua.daybook;

import java.util.*;
import org.json.*;

/** One ordered, single-profile selection. The list is configuration, never a launch flag. */
final class Series {
  static final String SAVED="seriesItems", RUN="seriesRun";
  static final String[] GROUPS={"日常队列","周常","自动战斗","培养"};
  static final Map<String,String> names=new LinkedHashMap<>();
  static final Map<String,Integer> groups=new LinkedHashMap<>();
  static void add(int group,String id,String label){names.put(id,label);groups.put(id,group);}
  static {
    add(0,"sign","每日签到");
    for(String id:Store.IDS)add(0,id,Store.label(id));
    for(int i=0;i<6;i++)add(1,"w"+i,WeeklyProject.TASKS[i]);
    add(1,"research","博物研学");add(1,"winter","冬谷竞赛 · 连打未完成关卡");
    add(2,"trial","自动试炼");add(2,"event","自动活动");add(2,"story","活动剧情");
    add(2,"showcase","奇技初试");add(2,"awakeningTrial","焕彰试用");
    for(int i=0;i<GrowthProject.MODES.length;i++)add(3,"g"+i,GrowthProject.MODES[i]);
    add(3,"awaken","同步本号焕彰进度");
  }
  static List<String> selected(JSONObject p){
    JSONArray a=p.optJSONArray(SAVED);
    List<String> list=new ArrayList<>();
    if(a!=null)for(int i=0;i<a.length();i++){
      String id=a.optString(i);
      if(names.containsKey(id)&&!list.contains(id))list.add(id);
    }
    return list;
  }
  static boolean week(String id){return id.matches("w[0-5]");}
  static boolean grow(String id){return id.matches("g[0-4]");}
  static List<String> order(List<String> choices){
    List<String> steps=new ArrayList<>();
    boolean weekly=false;
    for(String id:choices){
      if(week(id)){if(!weekly)steps.add("work");weekly=true;}
      else if(!TaskRewards.isRewardTask(id))steps.add(id);
    }
    if(choices.contains("daily"))steps.add("daily");
    if(weekly||choices.contains("weekly"))steps.add("weekly");
    return steps;
  }
  static JSONObject settings(JSONObject profile,String id,List<String> choices)throws Exception{
    JSONObject p=OverlayActions.clean(profile);
    if(grow(id))p.put("growMode",id.charAt(1)-'0');
    if(id.equals("work"))for(int i=0;i<6;i++)p.put("weekOn"+i,choices.contains("w"+i));
    return p;
  }
  static String title(JSONObject p,String id){
    if(id.equals("work"))return "周常任务";
    if(grow(id))return names.get(id)+" · "+GrowthProject.summary(p);
    if(week(id)){
      int n=id.charAt(1)-'0';
      String target=n==4?"":p.optString(WeeklyProject.TARGET[n]);
      if(!target.isEmpty())return names.get(id)+" · "+target;
    }
    return names.get(id);
  }
  static void validate(Store store,JSONObject profile,List<String> choices)throws Exception{
    if(Store.accountKey(profile).isEmpty())throw new Exception("请先选择账号");
    if(choices.isEmpty())throw new Exception("请至少选择一个项目");
    for(String key:choices)if(!names.containsKey(key))throw new Exception("清单含未知项目，请重新勾选");
    for(String key:order(choices)){
      JSONObject p=settings(profile,key,choices);
      String reason=null;
      if(key.equals("work"))reason=WeeklyProject.invalid(p);
      if(key.equals("trial"))TrialProject.validate(p);
      if(key.equals("event")){
        if(new SeasonBook(store,p).differentBoard())throw new Exception("请先检查当前活动");
        EventCombat.order(p);
      }
      if(grow(key))reason=GrowthProject.invalid(p,store.asset("growth.json"));
      if(reason!=null)throw new Exception(title(p,key)+" · "+reason);
    }
  }
  private static String execute(Runner r,PhoneGate gate,String id)throws Exception{
    if(id.equals("sign"))return r.checkSign(gate);
    if(id.equals("research"))return new ResearchRun(r).run();
    if(id.equals("trial"))return new TrialRun(r).run();
    if(id.equals("winter")){r.p.put("winterAction","winterAuto");return new WinterRun(r).run();}
    if(id.equals("event")){
      if(new SeasonBook(r.store,r.p).differentBoard())throw new Exception("本期活动已变化，未开战");
      return new EventCombat(r).run();
    }
    if(id.equals("story"))return new SeasonRun(r).run("seasonStory");
    if(id.equals("showcase")||id.equals("awakeningTrial"))return new DemoRun(r,id).run();
    if(id.equals("awaken"))return new WardrobeScan(r).run("awaken");
    if(grow(id))return id.equals("g4")?new FavorPromotion(r).run(false,null):new GrowthRun(r).run(false);
    if(!TaskRewards.isRewardTask(id)&&!Arrays.asList(Store.IDS).contains(id))throw new Exception("未识别执行项目");
    r.task=id;
    return r.runTask(id,false);
  }
  static void run(Runner root,PhoneGate gate)throws Exception{
    List<String> choices=selected(root.p);
    validate(root.store,root.p,choices);
    if(choices.contains("g2")&&!root.p.optBoolean("seriesWashApproved"))throw new Exception("请先确认武器洗练消耗");
    List<String> steps=order(choices);
    int index=0,review=0;
    boolean pay=true;
    long epoch=root.svc.focusEpoch;
    for(String key:steps){
      root.svc.check(root.token);
      if(!root.scope.owns(root)||epoch!=root.svc.focusEpoch)throw new DailyService.ScreenChanged();
      JSONObject p=settings(root.p,key,choices);
      Runner r=new Runner(root.svc,p,root.token);
      r.v=root.v;r.nextRead=root.nextRead;
      r.scope.verifiedProfile(r);
      String name=title(p,key);
      r.stepPrefix=(++index)+"/"+steps.size()+" · ";
      r.stage(name,"定位当前页面");
      r.log("多项执行 · "+r.stepPrefix+name);
      try{
        String result;
        if(key.equals("work")){
          WeeklyRun week=new WeeklyRun(r);
          result=week.run(false);
          pay=week.settled;
          if(!pay)review++;
        }else if(key.equals("weekly")&&!pay){
          result="跳过 · 周常未全部完成，保留奖励";
        }else{
          if(index>1&&!TaskRewards.isRewardTask(key)&&!key.equals("sign"))r.home();
          result=execute(r,gate,key);
          if(DailyQueue.classify(result)==DailyQueue.Outcome.REVIEW)review++;
        }
        r.log("多项执行 · "+name+" · "+result);
        root.gainedFavor.addAll(r.gainedFavor);
        root.nextRead=r.nextRead;
      }catch(TouchCheck.Failure e){throw e;}
      catch(Exception e){
        root.svc.check(root.token);
        throw new Exception("第 "+index+" 项 "+name+" · "+e.getMessage(),e);
      }
    }
    root.endTitle=review==0?"多项执行结束":"多项执行待复核";
    root.endDetail="已处理 "+index+" 项"+(review==0?"":" · 待复核 "+review+" 项");
    root.log(root.endTitle+" · "+root.endDetail);
  }
}
