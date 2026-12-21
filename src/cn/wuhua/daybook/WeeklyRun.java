package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** The game task list is the only source of truth for the remaining quantity. */
final class WeeklyRun {
  final Runner r;
  final WeeklyBoard board;
  final WeeklyActions actions;
  WeeklyRun(Runner r){
    this.r=r;board=new WeeklyBoard(r);actions=new WeeklyActions(r);
  }
  boolean rewardsChecked,rewardsReceived,rewardsPending;
  boolean settled;
  String deferred="";
  void rewards()throws Exception{
    if(r.p.optBoolean("weeklyScan")||rewardsChecked)return;
    r.stage("周常 · 收尾","返回任务列表");
    board.top();
    r.stage("周常 · 领取奖励","检查本周可领取项目");
    String status=board.tasks.collect(true);
    rewardsChecked=true;
    rewardsReceived|=status.startsWith("奖励已领取")||status.startsWith("已确认领奖");
    rewardsPending=status.contains("未能确认")||status.contains("待核对");
    r.log("周常领奖 · "+status);
  }
  String run()throws Exception{return run(true);}
  String run(boolean collectAtEnd)throws Exception{
    boolean scan=r.p.optBoolean("weeklyScan");
    String invalid=WeeklyProject.invalid(r.p);
    if(!scan&&invalid!=null)throw new Exception(invalid);
    if(Store.accountKey(r.p).isEmpty())throw new Exception("请先选择账号");
    if(!scan&&WeeklyProject.enabled(r.p,0)&&!FavorBook.initialized(r)){
      r.stage("周常 · 好感度","初次读取器者感应进度");
      new FavorBook(r).manual();
    }
    r.stage("周常任务","读取本周进度");
    JSONObject before=board.scan();
    int selected=0,index=0;
    for(int k=0;k<6;k++)if(WeeklyProject.enabled(r.p,k))selected++;
    for(int k=0;k<6;k++){
      int n=before.optInt(""+k,-1);
      String task=WeeklyProject.TASKS[k];
      if(scan||!WeeklyProject.enabled(r.p,k))continue;
      index++;
      if(n==WeeklyProject.GOAL[k]){r.log("周常 · "+task+"已完成");continue;}
      r.stage("周常 · 核对进度",task+" · "+index+"/"+selected);
      if(n<0){
        int remaining=board.locate(k,false);
        if(remaining<=0)continue;
        n=WeeklyProject.GOAL[k]-remaining;
      }
      if(k==0){
        tryShare(WeeklyProject.GOAL[0]-n);
        continue;
      }
      int need=board.locate(k,k!=5);
      if(need<=0)continue;
      String target=r.p.optString(WeeklyProject.TARGET[k]);
      r.shot();
      r.stage("周常 · "+task,index+"/"+selected+" · "+(target.isEmpty()?"":target+" · ")+"还差 "+need);
      MaterialLedger pending=null;
      switch(k){
        case 1:pending=new WeeklyExchange(actions).make(target,need);break;
        case 2:
          try{pending=actions.level(target,need);}
          catch(WeeklyActions.RosterStalled failed){
            r.svc.check(r.token);
            if(!actions.rosterReady(null))throw failed;
            deferred+=(deferred.isEmpty()?"":"、")+"器者升级待复核";
            r.log("周常 · "+failed.getMessage()+"，未升级，继续其他项目");
            continue;
          }
          break;
        case 3:new WeeklyEquipment(actions).upgrade(target,need);break;
        case 4:if(!new WeeklyEquipment(actions).disassemble(need))continue;break;
        case 5:
          GameData data=new GameData(r.store);
          JSONArray stage=data.stages.optJSONArray(data.index(target));
          if(!WeeklyProject.training(stage))throw new Exception("请重新选择基础训练关卡");
          JSONObject config=new JSONObject(r.p.toString()).put(GameData.KEY,target)
              .put("stageRevision",data.selectionRevision(stage)).put("runs",need);
          r.home();r.log("周常 · "+new Play(r,data,config).stamina());break;
      }
      r.stage("周常 · 复核结果","返回任务列表 · "+task);
      int left=board.locate(k,false);
      if(left==0&&pending!=null)pending.confirmed();
      r.log("周常 · "+task+(left==0?"已完成":"还差 "+left+"，本轮不重复提交"));
    }
    JSONObject data=WeeklyBoard.cached(r.store,r.p);
    int done=0,unknown=0,total=0;
    for(int k=0;k<6;k++)if(scan||WeeklyProject.enabled(r.p,k)){
      total++;
      int n=data.optInt(""+k,-1);
      if(n<0)unknown++;else if(n>=WeeklyProject.GOAL[k])done++;
    }
    settled=total>0&&done==total;
    if(!scan&&collectAtEnd){
      if(settled)rewards();
      else r.log("周常 · 所选项目尚未全部确认完成，保留奖励");
    }
    return "完成 "+done+"/"+total+" · 还差 "+(total-done-unknown)+" 项"+(unknown>0?" · "+unknown+" 项待检查":"")
        +(deferred.isEmpty()?"":" · "+deferred)
        +(rewardsPending?" · 奖励待核对":rewardsReceived?" · 奖励已领取":"");
  }

  // Only the pre-gift card entry may be skipped. A stale account,
  // a different detail or an uncertain submission must still propagate.
  boolean tryShare(int remaining)throws Exception{
    try{
      share(remaining);
      return true;
    }catch(WeeklyActions.RosterStalled failed){
      r.svc.check(r.token);
      if(!actions.rosterReady(new FavorBook(r)))throw failed;
      deferred="同享待复核";
      r.log("周常 · "+failed.getMessage()+"，本批未送，继续其他项目");
      return false;
    }
  }

  void share(int remaining)throws Exception{
    Set<String> guests=new LinkedHashSet<>(Arrays.asList(r.p.optString("weekGuest"),r.p.optString("weekExtra")));
    for(String name:guests){
      if(name.isEmpty())continue;
      // Each successful batch must strictly reduce the verified shortfall.
      // Re-enter for the same recipient even if the previous gift filled a level.
      for(int batch=1;remaining>0;batch++){
        r.stage("周常 · 核对进度","同享感应物资 · "+name);
        int need=board.locate(0,true);
        if(need<=0)return;
        if(need!=remaining)throw new Exception("同享前周常进度变化，已停止追加");
        r.stage("周常 · 同享感应物资",name+" · 第 "+batch+" 批 · 还差 "+need+" 件");
        r.shot();
        int given=actions.gift(name,need);
        if(given==0){
          if(actions.giftResult!=null&&actions.giftResult.capped())break;
          r.log("同享 · 未确认可用物资，剩余 "+need+" 件未送");
          return;
        }
        r.stage("周常 · 复核结果","返回任务列表 · 同享感应物资");
        int left=board.locate(0,false);
        if(left<0||need-left!=given||actions.giftResult==null)
          throw new Exception("同享后周常进度变化与所选件数不一致，已停止追加");
        r.svc.check(r.token);
        r.store.setFavor(r.p,name,actions.giftResult.display());
        r.gainedFavor.add(name);
        r.log("同享 · "+name+" 已送 "+given+" 件 · "+actions.giftResult.display()+" · 还差 "+left+" 件");
        if(left==0)return;
        remaining=left;
        if(actions.giftResult.capped())r.progress(name+" · 核对突破后继续同享");
      }
    }
    if(remaining>0)r.log("同享 · 本轮还差 "+remaining+" 件，暂无其他可送器者");
  }
}
