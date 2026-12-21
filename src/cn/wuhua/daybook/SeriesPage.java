package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

final class SeriesPage {
  static String summary(JSONObject p){
    int n=Series.selected(p).size();
    return n==0?"请选择需要执行的项目":"已选 "+n+" 项 · 使用本账号配置";
  }
  static void save(Main m,List<String> list){
    if(m.active()){m.toast("请等本次执行结束");return;}
    Store.put(m.p,Series.SAVED,new JSONArray(list));m.persist();m.redraw();
  }
  static String line(Main m,String id){
    try{return Series.title(Series.settings(m.p,id,Collections.emptyList()),id);}
    catch(Exception e){return Series.names.get(id);}
  }
  static void draw(Main m){
    List<String> list=Series.selected(m.p);
    m.heading(m.content,"执行顺序");
    LinearLayout box=m.card(m.content);
    TextView note=m.secondary("按勾选顺序执行，点击已选项目可排序或移除。周常任务合并执行，最后统一领奖。",13);
    m.pad(note,14,11);box.addView(note);
    int i=0;
    for(String id:Series.order(list)){
      int number=++i;
      boolean work=id.equals("work"),reward=TaskRewards.isRewardTask(id);
      List<String> group=new ArrayList<>();
      for(String k:list)if(work?Series.week(k):id.equals(k))group.add(k);
      String detail="";
      if(work){
        List<String> tasks=new ArrayList<>();
        for(int k=0;k<6;k++)if(list.contains("w"+k))tasks.add(WeeklyProject.TASKS[k]);
        detail=String.join("、",tasks);
      }else if(reward)detail=group.isEmpty()?"周常完成后自动领取":"最后领取";
      m.divider(box);
      m.option(box,number+"　"+line(m,id),detail,()->{
        if(group.isEmpty()){m.toast("周常项目全部完成后统一领取");return;}
        if(reward){list.remove(id);save(m,list);return;}
        m.select(line(m,id),Arrays.asList("上移","下移","移除"),which->{
          List<String> order=Series.order(list);
          order.removeIf(TaskRewards::isRewardTask);
          int at=order.indexOf(id);
          if(which==2)order.remove(id);
          else{
            int pos=at+(which==0?-1:1);
            if(pos<0||pos>=order.size())return;
            Collections.swap(order,at,pos);
          }
          List<String> changed=new ArrayList<>();
          for(String item:order){
            if(item.equals("work")){for(String k:list)if(Series.week(k))changed.add(k);}
            else changed.add(item);
          }
          for(String item:list)if(TaskRewards.isRewardTask(item))changed.add(item);
          save(m,changed);
        });
      });
    }
    m.space(m.content,15);
    m.tabs(m.content,Series.GROUPS,m.seriesTab,i0->{m.seriesTab=i0;m.redraw();});
    m.space(m.content,8);
    LinearLayout choices=m.card(m.content);
    for(String id:Series.names.keySet()){
      if(Series.groups.get(id)!=m.seriesTab)continue;
      if(choices.getChildCount()>0)m.divider(choices);
      LinearLayout row=m.row(choices);row.setGravity(Gravity.CENTER_VERTICAL);m.pad(row,14,7);
      m.stretch(row,m.text(line(m,id),15,false));
      Switch sw=m.toggle(Series.names.get(id),list.contains(id),on->{
        if(on&&!list.contains(id))list.add(id);else if(!on)list.remove(id);
        save(m,list);
      });
      sw.setEnabled(!m.active());row.addView(sw);
      row.setOnClickListener(v->{if(sw.isEnabled())sw.performClick();});
    }
    m.space(m.content,10);
    m.content.addView(m.secondary("目标、次数和允许使用的材料沿用各功能的设置。启动前会核对账号和所选项目。",13));
  }
  static void start(Main m){
    try{
      List<String> items=Series.selected(m.p);
      Series.validate(m.store,m.p,items);
      StringBuilder lines=new StringBuilder();
      int i=0;
      for(String id:Series.order(items)){
        lines.append(++i).append("　").append(line(m,id)).append("\n");
        if(id.equals("work"))for(int k=0;k<6;k++)if(items.contains("w"+k))lines.append("　　").append(line(m,"w"+k)).append("\n");
      }
      if(items.contains("g2"))lines.append("\n武器洗练会消耗珀片，优先锁定 ").append(String.join("、",GrowthProject.terms(Series.settings(m.p,"g2",items),0))).append(" 中的一条。");
      if(items.contains("winter"))lines.append("\n冬谷连打会使用本周出场次数。");
      String snapshot=m.p.toString();
      new AlertDialog.Builder(m).setTitle("确认多项执行 · "+m.phoneLabel(m.p)).setMessage(lines.toString().trim())
        .setNegativeButton("取消",null).setPositiveButton("开始执行",(d,n)->{
          if(!m.active()&&snapshot.equals(m.p.toString()))m.startSpecial("series");
          else m.toast("配置已变化，请重新确认");
        }).show();
    }catch(Exception ex){m.toast(ex.getMessage());}
  }
}
