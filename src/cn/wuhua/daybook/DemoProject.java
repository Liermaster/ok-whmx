package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.util.*;
import org.json.*;

/** Independent limits and last observation for each trial family. Reports never authorize a fight. */
final class DemoProject {
  static final String[] NAMES={"奇技初试","焕彰试用"};
  static final int READY=0,DONE=1,WON=2,FAILED=3,UNKNOWN=4;
  static final String[] STATES={"未完成","已完成","本次通关","挑战失败","待核对"};
  static boolean page(int n){return n==Main.SHOWCASE||n==Main.AWAKEN_TRIAL;}
  static int kind(int n){return n==Main.SHOWCASE?0:1;}
  static String mode(int k,boolean scan){return (k==0?"showcase":"awakeningTrial")+(scan?"Scan":"");}
  static int type(String mode){
    for(int i=0;i<2;i++)if(mode(i,false).equals(mode)||mode(i,true).equals(mode))return i;
    throw new IllegalArgumentException("未知试用类型");
  }
  static int limit(JSONObject p,int k){return Math.max(0,Math.min(999,p.optInt("demoLimit"+k,0)));}
  static String summary(JSONObject p,int k){
    int n=limit(p,k);
    return NAMES[k]+" · "+(n==0?"全部未完成":"最多完成 "+n+" 关");
  }
  static String key(JSONObject p,int k){return "demoReport."+k+"."+Store.accountKey(p);}
  static void count(Main m,int k){
    EditText e=new EditText(m);e.setInputType(InputType.TYPE_CLASS_NUMBER);e.setHint("1 至 999");
    int n=limit(m.p,k);if(n>0){e.setText(""+n);e.selectAll();}
    LinearLayout panel=m.column();m.pad(panel,24,8);panel.addView(e);
    AlertDialog d=new AlertDialog.Builder(m).setTitle("本次通关数量").setView(panel)
      .setPositiveButton("确定",null).setNegativeButton("取消",null).create();
    d.show();
    d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      String s=e.getText().toString().trim();
      if(!s.matches("[1-9][0-9]{0,2}")){e.setError("请输入 1 至 999");return;}
      WeeklyProject.save(m,"demoLimit"+k,Integer.parseInt(s));d.dismiss();
    });
  }
  static void draw(Main m){
    int k=kind(m.page),n=limit(m.p,k);
    LinearLayout panel=m.card(m.content);m.pad(panel,14,13);
    LinearLayout header=m.row(panel);
    m.stretch(header,m.text("本次通关数量",16,true));
    header.addView(m.action("检查进度",R.drawable.ui_search,false,()->m.startSpecial(mode(k,true))));
    m.space(panel,10);
    LinearLayout choices=m.row(panel);
    int[] options={0,1,2,3,-1};
    for(int z:options){
      if(z!=0)m.space(choices,5);
      boolean active=z==n||z==-1&&n>3;
      TextView item=m.text(z==0?"全部":z>0?z+" 关":n>3?n+" 关":"自定",14,active);
      item.setGravity(Gravity.CENTER);item.setSelected(active);item.setMinHeight(m.dp(40));
      item.setTextColor(active?m.white:m.brand);
      m.touchable(item,active?m.green:m.soft,10,false,()->{
        if(z<0)count(m,k);else WeeklyProject.save(m,"demoLimit"+k,z);
      });
      m.stretch(choices,item);
    }
    m.space(panel,10);
    panel.addView(m.secondary(k==0?"从运营活动查找当期试用，跳过已通关的器者。":"先查运营活动的本期新增，再查器者列表中的历期试用。",13));
    panel.addView(m.secondary("只打零消耗的指定阵容关卡。检查进度不会开战。",13));
    JSONObject report;
    try{report=new JSONObject(GameData.prefs(m.store).getString(key(m.p,k),"{}"));}catch(Exception e){report=new JSONObject();}
    JSONArray list=report.optJSONArray("rows");
    if(k==1&&list!=null)for(int i=0;i<list.length();i++){
      if(list.optJSONArray(i)!=null&&list.optJSONArray(i).optInt(1,-1)==UNKNOWN){
        m.space(panel,10);
        panel.addView(m.action("仅复核待核对项",R.drawable.ui_search,false,()->m.startSpecial("trialReview")));
        break;
      }
    }
    m.heading(m.content,"试用进度");
    LinearLayout result=m.card(m.content);
    if(list==null){
      m.pad(result,15,17);
      result.addView(m.text("还没有检查记录",15,true));m.space(result,5);
      result.addView(m.secondary("可直接开始挑战，执行时会重新确认每关的首通状态。",13));return;
    }
    LinearLayout top=m.column();m.pad(top,14,12);top.setBackgroundColor(m.soft);result.addView(top);
    top.addView(m.text(report.optString("summary"),15,true));m.space(top,4);
    top.addView(m.secondary(report.optString("time")+" · "+report.optString("scope"),12));
    for(int i=0;i<list.length();i++){
      JSONArray a=list.optJSONArray(i);if(a==null)continue;
      int state=a.optInt(1,UNKNOWN);if(state<0||state>=STATES.length)state=UNKNOWN;
      boolean done=state==DONE||state==WON;
      m.divider(result);
      LinearLayout line=m.row(result);m.pad(line,14,12);
      LinearLayout labels=m.column();labels.addView(m.text(a.optString(0),15,true));
      if(state==UNKNOWN&&!a.optString(2).isEmpty())labels.addView(m.secondary(a.optString(2),12));
      m.stretch(line,labels);
      m.space(line,5);
      TextView tag=m.text(STATES[state],13,true);m.pad(tag,9,5);
      tag.setTextColor(done?m.green:m.amber);
      tag.setBackground(m.shape(done?m.soft:0xfffff1da,8,false));line.addView(tag);
    }
  }
}
