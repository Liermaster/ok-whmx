package cn.wuhua.daybook;

import java.util.Arrays;
import org.json.JSONObject;

/** Only build transient execution flags on a copy of the selected profile. */
final class OverlayActions {
  private static final String[] TRANSIENT={
      "winterAction","researchOnly","trialOnly","weeklyOnly","weeklyScan","accountOnly","inventoryOnly",
      "seasonAction","approvedSeason","eventBattle","eventOnly","readGame","browseGame","growthAction","tradeAction","demoAction","favorOnly","batchRun","singleTask",Series.RUN,"seriesWashApproved","reviewTrials"
  };

  static boolean currentGame(JSONObject p){
    return "journeyHere".equals(p.optString("tradeAction"))||WinterRun.mode(p.optString("winterAction"))||p.optBoolean("researchOnly")||p.optBoolean("trialOnly")||p.optBoolean("eventBattle")
        ||p.optBoolean("eventOnly")||p.optBoolean("readGame")||p.optBoolean("browseGame");
  }

  static boolean single(String id){
    return id.equals("sign")||Arrays.asList(Store.IDS).contains(id);
  }

  static JSONObject clean(JSONObject profile)throws Exception{
    JSONObject p=new JSONObject(profile.toString());
    for(String key:TRANSIENT)p.remove(key);
    p.remove("approvedTrade");
    return p;
  }
  static JSONObject plan(Store store,JSONObject profile,String mode)throws Exception{
    JSONObject p=clean(profile);
    switch(mode){
      case "daily": break;
      case "winterAuto": case "winterCurrent": case "winterPreview": p.put("winterAction",mode);break;
      case "research": p.put("researchOnly",true);break;
      case "trial": TrialProject.validate(p);p.put("trialOnly",true);break;
      case "eventBattle": EventCombat.order(p);p.put("eventBattle",true);break;
      case "events": p.put("eventOnly",true);p.put("readGame",true);break;
      case "readGame": case "browseGame": p.put(mode,true);break;
      case "inventory": case "account": case "favor": p.put(mode+"Only",true);break;
      case "scan": case "weekly":
        p.put("weeklyOnly",true);
        p.put("weeklyScan",mode.equals("scan"));
        break;
      case "showcase": case "showcaseScan": case "awakeningTrial": case "awakeningTrialScan":
        p.put("demoAction",mode);break;
      case "seasonRead":case "seasonStory":p.put("seasonAction",mode);break;
      case "marketRead":case "journey":case "journeyHere":p.put("tradeAction",mode);break;
      case "growth": case "preview": case "dress": case "awaken": case "teaScan":
        p.put("growthAction",mode);
        break;
      default:
        if(!mode.startsWith("one:")||!single(mode.substring(4)))throw new Exception("未识别任务");
        p.put("singleTask",mode.substring(4));
    }
    if(!currentGame(p)&&Store.accountKey(p).isEmpty())throw new Exception("请先在账号管理填写手机号");
    if(mode.equals("weekly")){
      String issue=WeeklyProject.invalid(p);
      if(issue!=null)throw new Exception(issue);
    }
    if(mode.equals("growth")||mode.equals("preview")){
      if(GrowthProject.mode(p)==2)throw new Exception("请在助手内确认武器洗练");
      String issue=GrowthProject.invalid(p,store.asset("growth.json"));
      if(issue!=null)throw new Exception(issue);
    }
    if(mode.equals("inventory")&&new Stock(store.context,p.optString("pkg"),p.optString("phone")).selected().isEmpty())
      throw new Exception("请先在资料工具选择要识别的材料");
    return p;
  }
}
