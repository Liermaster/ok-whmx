package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.widget.LinearLayout;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONObject;

/** Last calculation is for display only. A new run always rereads the game. */
final class GrowthBudget {
  static String key(JSONObject p){
    return "growBudget/"+Store.accountKey(p)+"/"+GrowthProject.mode(p)+"/"+GrowthProject.who(p);
  }
  static String text(GrowthPlan plan,String steps,String report){
    StringBuilder body=new StringBuilder();
    if(!steps.isEmpty())body.append(steps.trim()).append("\n\n");
    body.append("材料  ·  需要 / 持有 / 缺少\n");
    for(Map.Entry<String,Integer> e:plan.need.entrySet()){
      if(plan.uncertain.contains(e.getKey())){
        body.append(e.getKey()).append("　").append(e.getValue()).append(" / 待核对 / —\n");continue;
      }
      int stock=plan.stock.getOrDefault(e.getKey(),0),count=e.getValue();
      if(count>0)body.append(e.getKey()).append("　").append(count).append(" / ").append(stock)
          .append(" / ").append(Math.max(0,count-stock)).append("\n");
    }
    if(!plan.boxes.isEmpty())body.append("\n自选包　").append(GrowthPlan.summary(plan.boxes)).append("\n");
    if(!plan.farm.isEmpty())body.append("\n速通　").append(GrowthPlan.summary(plan.farm)).append("\n");
    return body.append("\n").append(report).toString();
  }
  static void save(Runner r,String detail){
    String stamp=new SimpleDateFormat("MM/dd HH:mm",Locale.CHINA).format(new Date());
    r.store.prefs.edit().putString(key(r.p),stamp+" · "+GrowthProject.summary(r.p)+"\n"+detail).apply();
  }
  static void draw(Main m,LinearLayout card){
    String record=m.store.prefs.getString(key(m.p),"");
    if(record.isEmpty()||!record.contains("\n"))return;
    int split=record.indexOf('\n');
    m.divider(card);
    m.option(card,"上次核算",record.substring(0,split),()->new AlertDialog.Builder(m)
        .setTitle(record.substring(0,split)).setMessage(record.substring(split+1)).setPositiveButton("关闭",null).show());
  }
}