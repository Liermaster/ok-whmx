package cn.wuhua.daybook;

import java.util.*;
import org.json.*;

/** Sequences a single, verified profile. Each task owns its modal and navigation rules. */
final class DailyQueue {
  enum Outcome { DONE, SKIPPED, REVIEW }
  static Outcome classify(String message){
    if(message==null||message.trim().isEmpty()||message.startsWith("待复核")||message.startsWith("待核对"))return Outcome.REVIEW;
    if(message.startsWith("跳过 · ")||message.equals("茶叶或今日次数不足"))return Outcome.SKIPPED;
    return Outcome.DONE;
  }
  static void run(Runner r,PhoneGate gate)throws Exception{
    JSONObject p=r.p;
    DailyProgress resume=new DailyProgress(r.store,p);
    r.daily=resume;
    int ok=0,pending=0,skipped=0;
    List<String> jobs=DailyProgress.jobs(p);
    int total = jobs.size() + 1, step = 1;
    r.stage("每日签到  1 / " + total, "检查可领状态");
    boolean signChecked=resume.done("sign");
    if(signChecked)r.log("每日签到 · 续跑跳过已确认项目");
    else if(resume.pending("sign"))r.log("待复核 · 上次签到回执不明，未重新提交");
    else try {
      resume.enter("sign");
      String result=r.checkSign(gate);
      signChecked=classify(result)==Outcome.DONE;
      if(signChecked)resume.completed("sign");
      r.log("每日签到 · "+result);
    }catch(TouchCheck.Failure stopped){
      throw stopped;
    }catch(Exception e){
      r.checkGame();
      r.store.rememberSign(p,"待复核");
      r.log("待复核 · 每日签到 · "+e.getMessage());
    }finally{resume.leave();}
    boolean insideCompany = false;
    for (int i = 0; i < jobs.size(); i++) {
      String id = jobs.get(i);
      r.task = id;
      r.stage(Store.label(id) + "  " + (++step) + " / " + total, "正在定位游戏页面");
      r.checkGame();
      if(resume.done(id)){
        skipped++;r.log("续跑 · 已完成，跳过 "+Store.label(id));continue;
      }
      boolean verifyCollection=resume.pending(id)&&id.equals("collect");
      boolean resumeTea=id.equals("tea")&&resume.pending(id);
      if(resume.pending(id)&&!verifyCollection&&!resumeTea){
        pending++;r.log("待复核 · "+Store.label(id)+" 上次提交结果不明，未重复执行");continue;
      }
      if(resumeTea)resume.resumeTea();
      else if(!verifyCollection)resume.enter(id);
      r.log("开始 · " + Store.label(id));
      try {
        boolean previousCompany = insideCompany;
        insideCompany = Store.COMPANY_TASKS.contains(id);
        if(verifyCollection){
          r.progress("续跑 · 核对征集队列，不重复领取");
          if(r.collectionSettled()){
            resume.reconcileCollection();ok++;
            r.log("收取征集 · 续跑已确认没有待领结果，未重复提交");
          }else{
            pending++;
            r.log("待复核 · 队列仍有已完成征集，未重复提交");
          }
          continue;
        }
        String result = r.runTask(id, previousCompany);
        if(classify(result)!=Outcome.REVIEW)resume.completed(id);
        resume.leave();
        r.log(Store.label(id) + " · " + result);
        if (TaskRewards.isRewardTask(id) && (i + 1 == jobs.size() || !TaskRewards.isRewardTask(jobs.get(i + 1))))
          TaskRewards.leave(r);
        switch(classify(result)){
          case SKIPPED: skipped++;break;
          case REVIEW: pending++;break;
          default: ok++;
        }
      } catch (TouchCheck.Failure stopped) {
        throw stopped;
      } catch (Exception e) {
        resume.leave();
        r.checkGame();
        r.log("待复核 · " + Store.label(id) + " · " + e.getMessage());
        pending++;
        r.progress("待复核 · " + e.getMessage());
        try {
          if (insideCompany) r.company(); else r.home();
        } catch (TouchCheck.Failure stopped) {
          throw stopped;
        } catch (Exception navigation) {
          throw new Exception(Store.label(id) + " · " + e.getMessage()
              + (insideCompany ? "。未能返回派遣公司" : "。未能返回主页") + "，后续任务未执行");
        }
      }
    }
    r.endTitle = signChecked && pending == 0 ? "执行完成" : "执行结束 · 有项目待复核";
    String skippedText = skipped == 0 ? "" : "，跳过 " + skipped + " 项";
    r.endDetail =
        "完成 "
            + (ok + (signChecked ? 1 : 0))
            + " 项"
            + skippedText
            + "，待复核 "
            + (pending + (signChecked ? 0 : 1))
            + " 项";
    r.daily=null;
    try{
      r.finishFavor();
    }catch(TouchCheck.Failure unsafe){
      throw unsafe;
    }catch(Exception failure){
      r.checkGame();
      r.endTitle="执行结束 · 好感突破待复核";
      r.endDetail+=" · 好感突破待复核";
      r.log("待复核 · 好感突破收尾 · "+failure.getMessage());
    }
    if(signChecked&&pending==0){
      if(p.optBoolean("batchRun"))resume.closeAccount();
      else if("执行完成".equals(r.endTitle))resume.clear();
    }
    r.log(
        "队列结束 · "
            + (signChecked ? "已检查签到" : "签到待复核")
            + "，完成 "
            + ok
            + " 项可选任务"
            + skippedText
            + "，待复核 "
            + pending
            + " 项可选任务");
  }
}
