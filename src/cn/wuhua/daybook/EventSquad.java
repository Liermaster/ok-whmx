package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.widget.*;
import java.util.*;
import org.json.*;

final class EventSquad {
  static final String[] WATER={"太阳神鸟","汉谟拉比法典","庞贝","洛神赋图","凯尔特之书","卷云金喇叭"};

  static String[] read(JSONObject profile,int tab){
    JSONArray saved=profile.optJSONArray("eventSquad"+tab);
    if(saved==null)return WATER.clone();
    String[] result=new String[6];
    for(int i=0;i<6;i++)result[i]=saved.optString(i).trim();
    return result;
  }

  static void validate(String[] names)throws Exception{
    Set<String> known=new HashSet<>();
    for(String name:names)if(name.isEmpty()||!known.add(Vision.norm(name)))
      throw new Exception("活动编队需要 6 位不同的器者，请检查名单");
    if(known.size()!=6)throw new Exception("活动编队人数不符");
  }

  static void replace(String[] squad,int slot,String name){
    int other=Arrays.asList(squad).indexOf(name);
    if(other>=0)squad[other]=squad[slot];
    squad[slot]=name;
  }

  static void edit(Main m,int tab){
    if(m.active()){m.toast("请先停止执行再修改");return;}
    String[] squad=read(m.p,tab);
    Map<String,String> jobs=Professions.index(m.people);
    Set<String> available=new LinkedHashSet<>(Arrays.asList(WATER));
    available.addAll(jobs.keySet());
    List<String> all=new ArrayList<>(available);
    LinearLayout body=m.column();
    m.pad(body,16,6);
    LinearLayout list=m.card(body);
    TextView[] rows=new TextView[6];
    for(int i=0;i<6;i++){
      if(i>0)m.divider(list);
      rows[i]=m.text("",15,true);
      m.pad(rows[i],12,10);
      list.addView(rows[i],m.lp(-1,-2));
    }
    Runnable refresh=()->{
      for(int i=0;i<6;i++)rows[i].setText((i+1)+"　"+squad[i]+"　· "+jobs.getOrDefault(squad[i],Professions.UNKNOWN));
    };
    for(int i=0;i<6;i++){
      final int slot=i;
      m.touchable(rows[i],0,8,false,()->{
        List<String> labels=new ArrayList<>();
        for(String name:all){
          int at=Arrays.asList(squad).indexOf(name);
          labels.add(at<0?name:name+"　· 第 "+(at+1)+" 位");
        }
        m.selectPerson("选择第 "+(slot+1)+" 位器者",labels,all,n->{
          replace(squad,slot,all.get(n));refresh.run();
        });
      });
    }
    refresh.run();
    m.space(body,8);
    body.addView(m.action("使用推荐编队 · 水图",0,false,()->{
      System.arraycopy(WATER,0,squad,0,6);refresh.run();
    }));
    new AlertDialog.Builder(m).setTitle(EventBoard.TABS[tab]+" · 主动编队")
        .setView(m.scrolling(body)).setNegativeButton("取消",null)
        .setPositiveButton("保存",(d,b)->{
          if(m.active()){m.toast("执行中不能修改编队");return;}
          if(Arrays.equals(squad,WATER))m.p.remove("eventSquad"+tab);
          else Store.put(m.p,"eventSquad"+tab,new JSONArray(Arrays.asList(squad)));
          m.persist();m.redraw();
        }).show();
  }
}
