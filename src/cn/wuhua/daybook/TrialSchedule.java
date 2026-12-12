package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.view.Gravity;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

/** Independent side plans with a read-only fallback to the legacy shared schedule. */
final class TrialSchedule {
  static final String KEY="trialRounds", DEFAULT="11222";
  static final String[] TEAMS={"一队","二队"};

  static String read(JSONObject profile){
    return profile.optString(KEY,DEFAULT);
  }

  static int firstCount(String plan){
    return plan.length()-plan.replace("1","").length();
  }

  static boolean valid(String plan){
    if(!plan.matches("[12]{5}"))return false;
    int count=firstCount(plan);
    return count==2 || count==3;
  }

  static int group(JSONObject profile,int stage)throws Exception{
    String plan=read(profile);
    if(stage<1 || stage>5 || !valid(plan))throw new Exception("请检查试炼关卡分配，每队应打 2 或 3 关");
    return plan.charAt(stage-1)-'1';
  }

  static String label(JSONObject profile,int team){
    String plan=read(profile);
    if(!valid(plan))return TEAMS[team]+" · 请重新分配";
    List<String> levels=new ArrayList<>();
    for(int i=0;i<5;i++)if(plan.charAt(i)=='1'+team)levels.add(String.valueOf(i+1));
    return TEAMS[team]+" · 第 "+String.join("、",levels)+" 关";
  }

  static int limit(JSONObject p,int side){return p.optBoolean("trialFour"+Math.max(0,side))?4:5;}
  static String sidePlan(JSONObject p,int side){
    String value=p.optString("trialPlan"+Math.max(0,side),read(p));
    return value.substring(0,Math.min(value.length(),limit(p,side)));
  }
  static boolean allowed(String s){
    return valid(s)||s.matches("[12]{4}")&&firstCount(s)>=1&&firstCount(s)<=3;
  }
  static int team(JSONObject p,int side,int stage)throws Exception{
    String s=sidePlan(p,side);
    if(!allowed(s)||stage<1||stage>s.length())throw new Exception("试炼关卡分配无效");
    return s.charAt(stage-1)-'1';
  }
  static String summary(JSONObject p){
    return "左侧 "+limit(p,0)+" 关 · 右侧 "+limit(p,1)+" 关 · 领取可领奖励";
  }
  static String stages(JSONObject p,int side){
    String s=sidePlan(p,side);
    if(!allowed(s))return "请重新分配";
    List<String> labels=new ArrayList<>();
    for(char c:s.toCharArray())labels.add(TEAMS[c-'1']);
    return String.join(" → ",labels);
  }
  static void edit(Main m,int side){
    if(m.active()){m.toast("请先停止执行再修改");return;}
    String current=m.p.optString("trialPlan"+side,read(m.p));
    int size=limit(m.p,side);
    char[] plan=(valid(current)?current:DEFAULT).toCharArray();
    LinearLayout body=m.column();
    m.pad(body,20,8);
    TextView counts=m.secondary("",14);
    body.addView(counts);
    TextView[][] buttons=new TextView[5][2];
    AlertDialog dialog=new AlertDialog.Builder(m).setTitle((side==0?"左侧":"右侧")+" · 关卡分配")
        .setView(m.scrolling(body)).setNegativeButton("取消",null)
        .setNeutralButton("恢复默认",null)
        .setPositiveButton("保存",(d,b)->{
          if(m.active()){m.toast("执行中不能修改");return;}
          String chosen=new String(plan);
          if(!allowed(chosen.substring(0,size)))return;
          if(size==4&&!valid(chosen))chosen=chosen.substring(0,4)+(firstCount(chosen.substring(0,4))==3?"2":"1");
          Store.put(m.p,"trialPlan"+side,chosen);
          m.persist();m.redraw();
        }).create();
    Runnable refresh=()->{
      String value=new String(plan,0,size);
      int first=firstCount(value);
      boolean ok=allowed(value);
      counts.setText("一队 "+first+" 关 · 二队 "+(size-first)+" 关　每队 "+(size==4?"1–3":"2–3")+" 关");
      counts.setTextColor(ok?m.muted:m.amber);
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(ok);
      for(int i=0;i<size;i++)for(int j=0;j<2;j++){
        boolean selected=plan[i]=='1'+j;
        TextView cell=buttons[i][j];
        cell.setSelected(selected);
        cell.setTextColor(selected?m.white:m.muted);
        cell.setBackground(m.shape(selected?m.green:m.soft,9,false));
      }
    };
    for(int i=0;i<size;i++){
      m.space(body,10);
      LinearLayout row=m.row(body);
      String label="第 "+(i+1)+" 关";
      row.addView(m.text(label,15,true),m.lp(68,-2));
      for(int j=0;j<2;j++){
        final int stage=i,team=j;
        TextView cell=buttons[i][j]=m.text(TEAMS[j],15,true);
        cell.setContentDescription(label+" · "+TEAMS[j]);
        cell.setGravity(Gravity.CENTER);
        cell.setOnClickListener(v->{plan[stage]=(char)('1'+team);refresh.run();});
        m.space(row,8);
        row.addView(cell,new LinearLayout.LayoutParams(0,m.dp(44),1));
      }
    }
    dialog.show();
    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
      DEFAULT.getChars(0,5,plan,0);refresh.run();
    });
    refresh.run();
  }
}
