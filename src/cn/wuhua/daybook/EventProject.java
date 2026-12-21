package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.widget.*;
import java.util.*;
import org.json.*;

final class EventProject {
  static void draw(Main m){
    SeasonBook b=new SeasonBook(m.store,m.p);
    if(b.differentBoard()){
      m.heading(m.content,b.live()?b.name():"请检查新一期活动");
      SeasonProject.status(m,m.content);
      if(!b.live())return;
      String detail=GameData.prefs(m.store).getString("eventDetails","");
      if(detail.startsWith(b.name())){
        m.heading(m.content,"本期关卡与掉落");
        LinearLayout card=m.card(m.content);
        m.option(card,"查看已核实的关卡","可在日常队列的清体力设置中选择已开放的速通关卡",()->EventReport.open(m,null,detail));
      }else{
        m.space(m.content,12);
        m.content.addView(m.secondary("检查活动更新后显示本期已核实的战斗关卡和掉落。",14));
      }
      return;
    }
    try{
      draw(m,new EventHistory(m.store,m.p,m.game.editions.get(EventBoard.EVENT)));
    }catch(JSONException ex){
      m.content.addView(m.secondary("活动记录读取失败，请重新检查活动更新",14));
      m.content.addView(m.action("检查活动更新",R.drawable.ui_search,false,m::checkEvents));
    }
  }
  static String summary(Main m){
    SeasonBook b=new SeasonBook(m.store,m.p);
    return b.differentBoard()?b.summary():summary(m.p);
  }
  static String summary(JSONObject p){
    try{return "实战 "+EventCombat.order(p).size()+" 关 · "+(p.optBoolean("eventMedicine",false)?"缺体力时使用体力药":"不自动补充体力");}
    catch(Exception e){return e.getMessage();}
  }
  static void set(Main m,String key,Object value){
    if(m.active()){m.toast("请先停止执行再修改");return;}
    Store.put(m.p,key,value);m.persist();m.redraw();
  }
  static void team(Main m,int t){
    if(m.active())return;
    EditText input=new EditText(m);
    input.setSingleLine(true);input.setHint("填写游戏内的完整编队名");
    input.setText(EventCombat.team(m.p,t));input.selectAll();
    new AlertDialog.Builder(m).setTitle(EventBoard.TABS[t]+" · 左下角编队").setView(input)
      .setNegativeButton("取消",null).setPositiveButton("保存",(d,b)->{
        String name=input.getText().toString().trim();
        if(name.isEmpty()){m.toast("编队名不能为空");return;}
        set(m,"eventTeam"+t,name);
      }).show();
  }
  static void range(Main m,int t,boolean first,List<String> labels){
    if(m.active())return;
    m.select(first?"起始关卡":"结束关卡",labels,i->{
      int n=i+1;
      if(m.active())return;
      if(first&&n>m.p.optInt("eventLast"+t,1))Store.put(m.p,"eventLast"+t,n);
      if(!first&&n<m.p.optInt("eventFirst"+t,1))Store.put(m.p,"eventFirst"+t,n);
      set(m,(first?"eventFirst":"eventLast")+t,n);
    });
  }
  static void draw(Main m,EventHistory history)throws JSONException{
    m.space(m.content,12);
    m.heading(m.content,"山河育灵 · 持正护法");
    m.content.addView(m.secondary("使用当前游戏账号，已过关也会重打。可能调整编队。从主页核对唯一昵称后才会使用体力药、保存账号进度。",14));
    m.space(m.content,10);
    LinearLayout auto=m.row(m.card(m.content));
    m.pad(auto,14,3);
    String title="体力不足时使用体力药";
    m.stretch(auto,m.text(title,15,true));
    Switch medicine=m.toggle(title,m.p.optBoolean("eventMedicine",false),
        on->set(m,"eventMedicine",on));
    medicine.setEnabled(!m.active());
    auto.addView(medicine);
    m.touchable(auto,0,10,false,medicine::performClick);
    m.space(m.content,10);
    m.content.addView(m.action("检查活动更新",R.drawable.ui_search,false,m::checkEvents));
    SeasonProject.status(m,m.content);
    JSONArray rows=history.board.optJSONArray("rows");
    if(rows==null)rows=new JSONArray();
    if(rows.length()==0){
      m.content.addView(m.secondary("当前使用内置关卡，可直接挑战。完整扫描后显示可速通关卡。",13));
    }else{
      m.content.addView(m.secondary(history.summary(),13));
    }
    if(rows.length()>0)m.content.addView(m.action("查看战斗关卡、速通和掉落",0,false,()->
        EventReport.open(m,history,"")));
    for(int k=0;k<3;k++){
      final int t=k;
      List<String> labels=new ArrayList<>();
      int passed=0;
      for(int i=0;i<rows.length();i++){
        JSONObject row=rows.optJSONObject(i);
        if(row==null||!EventBoard.TABS[t].equals(row.optString("tab")))continue;
        String name=row.getString("name");
        if(history.passed(name))passed++;
        labels.add(history.label(name)+(row.optBoolean("repeatable")?"　战斗 · 可速通":"　战斗"));
      }
      boolean scanned=!labels.isEmpty();
      if(!scanned)for(int n=1;n<=new int[]{9,6,3}[t];n++){
        String name=EventBoard.name(t,n);
        if(history.passed(name))passed++;
        labels.add(history.label(name));
      }
      m.heading(m.content,EventBoard.TABS[t]+" · "+labels.size()+" 关"+(scanned||passed>0?" · 已通过 "+passed+" 关":""));
      LinearLayout card=m.card(m.content);
      boolean enabled=m.p.optBoolean("eventTab"+t,t==0);
      m.option(card,"本次挑战",enabled?"已选择":"跳过",()->set(m,"eventTab"+t,!enabled));
      m.divider(card);
      m.option(card,"起始关卡",history.label(EventBoard.name(t,m.p.optInt("eventFirst"+t,1))),()->range(m,t,true,labels));
      m.divider(card);
      m.option(card,"结束关卡",history.label(EventBoard.name(t,m.p.optInt("eventLast"+t,1))),()->range(m,t,false,labels));
      m.divider(card);
      String[] squad=EventSquad.read(m.p,t);
      String status=Arrays.equals(squad,EventSquad.WATER)?"水图 · 默认推荐":"自定义";
      m.option(card,"主动编队　"+status,String.join("、",squad),()->EventSquad.edit(m,t));
      m.divider(card);
      m.option(card,"优先查找游戏编队",EventCombat.team(m.p,t),()->team(m,t));
    }
  }
}
