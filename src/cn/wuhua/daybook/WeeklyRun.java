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
  String run()throws Exception{
    boolean scan=r.p.optBoolean("weeklyScan");
    String invalid=WeeklyProject.invalid(r.p);
    if(!scan&&invalid!=null)throw new Exception(invalid);
    if(Store.accountKey(r.p).isEmpty())throw new Exception("请先选择账号");
    FavorBook book=!scan&&WeeklyProject.enabled(r.p,0)?new FavorBook(r):null;
    boolean firstGift=book!=null&&!FavorBook.initialized(r);
    if(firstGift){
      r.stage("周常 · 好感度","初次读取器者感应进度");
      book.manual();
    }
    r.stage("周常任务","读取本周进度");
    JSONObject before=board.scan();
    for(int k=0;k<6;k++){
      int n=before.optInt(""+k,-1);
      String task=WeeklyProject.TASKS[k];
      if(scan||!WeeklyProject.enabled(r.p,k))continue;
      if(n<0){r.log("周常 · 未确认"+task+"进度，已跳过");continue;}
      if(n==WeeklyProject.GOAL[k]){r.log("周常 · "+task+"已完成");continue;}
      r.stage("周常 · "+task,"还差 "+(WeeklyProject.GOAL[k]-n));
      if(k==0){share(book);continue;}
      int need=board.locate(k,k!=5);
      if(need<=0)continue;
      String target=r.p.optString(WeeklyProject.TARGET[k]);
      r.shot();
      switch(k){
        case 1:new WeeklyExchange(actions).make(target,need);break;
        case 2:actions.level(target,need);break;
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
      int left=board.locate(k,false);
      r.log("周常 · "+task+(left==0?"已完成":"还差 "+left+"，本轮不重复提交"));
    }
    JSONObject data=WeeklyBoard.cached(r.store,r.p);
    int done=0,unknown=0,total=0;
    for(int k=0;k<6;k++)if(scan||WeeklyProject.enabled(r.p,k)){
      total++;
      int n=data.optInt(""+k,-1);
      if(n<0)unknown++;else if(n>=WeeklyProject.GOAL[k])done++;
    }
    return "完成 "+done+"/"+total+" · 还差 "+(total-done-unknown)+" 项"+(unknown>0?" · "+unknown+" 项待检查":"");
  }

  void share(FavorBook book)throws Exception{
    Set<String> guests=new LinkedHashSet<>(Arrays.asList(r.p.optString("weekGuest"),r.p.optString("weekExtra")));
    for(String name:guests){
      if(name.isEmpty())continue;
      // For an existing record, check the live capacity during the gift itself.
      // The preview is saved only after the objective confirms the exact quantity.
      String saved=r.store.favor(r.p,name);
      if(FavorBook.maxed(saved)||book.refreshed.contains(name)&&FavorBook.capped(saved)){
        r.log("同享 · "+name+" 已达到当前上限");continue;
      }
      for(int batch=1;batch<=2;batch++){
        int need=board.locate(0,true);
        if(need==0)return;
        r.progress(name+" · 第 "+batch+" 批 · 还差 "+need+" 件");
        r.shot();
        int given=actions.gift(name,need);
        if(given==0){r.log("同享 · "+name+" 已达上限或无可用物资");break;}
        int left=board.locate(0,false);
        if(need-left!=given)throw new Exception("同享后周常进度变化与所选件数不一致，已停止追加");
        if(actions.giftResult!=null){
          r.store.setFavor(r.p,name,actions.giftResult.display());
          r.gainedFavor.add(name);
          if(actions.giftResult.capped()&&left>0){
            r.log("同享 · "+name+" 当前进度已满，剩余 "+left+" 件转给备用器者");
            break;
          }
        }
        r.log("同享 · "+name+" 已送 "+given+" 件 · 还差 "+left+" 件");
        if(left==0)return;
        if(FavorBook.capped(r.store.favor(r.p,name)))break;
      }
    }
    r.log("同享 · 本轮未完成，已保留剩余件数");
  }
}
