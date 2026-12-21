package cn.wuhua.daybook;

import android.app.*;
import android.view.Gravity;
import android.widget.*;
import java.util.*;
import org.json.*;

final class WeeklyProject {
  static final String[] TASKS={"同享感应物资","物质交换机合成","器者升级","装备升级","分解蓝色装备","基础训练"};
  static final int[] GOAL={20,20,5,5,20,5};
  static final String[] TABS={"周常任务","研学","冬谷竞赛"};
  static final String[] TARGET={"weekGuest","weekRecipe","weekHero","weekGear","","weekStage"};
  static boolean enabled(JSONObject p,int k){return p.optBoolean("weekOn"+k);}
  static boolean training(JSONArray stage){return stage!=null&&stage.optString(1).startsWith("演训／基础训练／");}
  static String invalid(JSONObject p){
    boolean any=false;
    for(int k=0;k<6;k++)if(enabled(p,k)){
      any=true;
      if(k!=4&&p.optString(TARGET[k]).isEmpty())return "请先选择"+TASKS[k]+"的目标";
    }
    return any?null:"请勾选要做的周常任务";
  }

  static String summary(Main m){
    return summary(m.store,m.p);
  }
  static String summary(Store store,JSONObject p){
    JSONObject progress=WeeklyBoard.cached(store,p);
    int selected=0,left=0,unknown=0;
    for(int i=0;i<6;i++)if(enabled(p,i)){
      selected++;
      int n=progress.optInt(""+i,-1);
      if(n<0)unknown++;else if(n<GOAL[i])left++;
    }
    if(selected==0)return "未勾选任务";
    return "已选 "+selected+" 项 · "+(unknown==selected?"待检查":"还差 "+left+" 项"+(unknown==0?"":" · "+unknown+" 项待检查"));
  }

  static void save(Main m,String key,Object value){
    if(m.active()){m.toast("请先停止执行");return;}
    Store.put(m.p,key,value);
    m.persist();m.redraw();
  }
  static String favorText(String v){
    if(v.isEmpty())return "1 级 · 待核实";
    return v.matches("[0-9]+")?v+" 级":v;
  }
  static void people(Main m,String key,String title){
    List<String> values=new ArrayList<>(),labels=new ArrayList<>();
    for(int i=0;i<m.people.length();i++){
      JSONObject a=m.people.optJSONObject(i);
      String name=a==null?"":a.optString("name");
      if(name.isEmpty()||values.contains(name))continue;
      values.add(name);
      labels.add(name+"  ·  "+favorText(m.store.favor(m.p,name)));
    }
    m.selectFavor(title,labels,values,n->{
      if(key==null){m.toast(labels.get(n));return;}
      if(key.equals("weekExtra")&&values.get(n).equals(m.val("weekGuest"))){m.toast("请选择另一位器者");return;}
      if(key.equals("weekGuest")&&values.get(n).equals(m.val("weekExtra")))m.p.remove("weekExtra");
      save(m,key,values.get(n));
    });
  }

  static void favorTools(Main m){
    m.heading(m.content,"器者好感度");
    LinearLayout card=m.card(m.content);
    m.option(card,"检查好感度",FavorBook.stamp(m.store,m.p),()->m.startSpecial("favor"));
    m.divider(card);
    m.option(card,"查看好感度","按好感度排序，可按职业和名称筛选",()->people(m,null,"本账号好感度"));
  }
  static void pickStage(Main m){
    List<String> labels=new ArrayList<>(),keys=new ArrayList<>();
    for(int i=0;i<m.game.stages.length();i++){
      JSONArray a=m.game.stages.optJSONArray(i);
      if(!training(a))continue;
      labels.add(a.optString(2)+" · "+a.optInt(3)+" 体力");
      keys.add(GameData.key(a));
    }
    m.select("选择基础训练关卡",labels,n->save(m,"weekStage",keys.get(n)));
  }
  static void input(Main m,String title,String key){
    EditText text=new EditText(m);
    text.setSingleLine(true);text.setText(m.val(key));text.setHint("填写游戏内的完整名称");
    LinearLayout body=m.column();m.pad(body,20,4);body.addView(text);
    new AlertDialog.Builder(m).setTitle(title).setView(body)
        .setNegativeButton("取消",null).setPositiveButton("保存",(d,i)->save(m,key,text.getText().toString().trim())).show();
  }
  static void recipe(Main m){
    List<String> names=new ArrayList<>();
    for(String tier:new String[]{"II","III","IV","V"}){
      for(String job:new String[]{"轻锐","宿卫","构术","远击","战略"})names.add(job+"核定牌"+tier);
      names.add("资质证明"+tier);
    }
    names.add("填写其他材料名称");
    m.select("选择合成物资",names,n->{
      if(n==names.size()-1)input(m,"合成物资","weekRecipe");
      else save(m,"weekRecipe",names.get(n));
    });
  }

  private static void winterTeam(Main m,LinearLayout box,String kind,String members){
    m.divider(box);
    LinearLayout row=m.row(box);m.pad(row,14,11);
    row.addView(m.secondary(kind,13),m.lp(136,-2));
    m.stretch(row,m.text(members,14,false));
  }

  static void draw(Main m){
    m.tabs(m.content,TABS,m.weeklyTab,k->{m.weeklyTab=k;m.go(m.page);});
    if(m.weeklyTab==1){ResearchProject.draw(m);return;}
    if(m.weeklyTab==2){
      m.heading(m.content,"冬谷竞赛 · 当前游戏");
      m.content.addView(m.action("连打未完成关卡",R.drawable.ui_play,true,()->m.startSpecial("winterAuto")));
      m.space(m.content,8);
      LinearLayout controls=m.row(m.content);
      m.stretch(controls,m.action("只检查画面",R.drawable.ui_search,false,()->m.startSpecial("winterPreview")));
      m.space(controls,8);
      m.stretch(controls,m.action("只打当前关",R.drawable.ui_play,false,()->m.startSpecial("winterCurrent")));
      m.space(m.content,8);
      m.content.addView(m.action("指定第 1 关队伍并连打",R.drawable.ui_play,false,()->
        m.select("仅指定第 1 关，选择后开始连打",Arrays.asList("李小孩项链","向日葵","赤壁赋页","天王石刻",
          "庞贝 ＋ 汉谟拉比法典","太阳神鸟 ＋ 小宋香炉 ＋ 素纱单衣"),i->m.startSpecial("winterFirst"+(char)('A'+i)))));
      m.heading(m.content,"出场要求");
      LinearLayout teams=m.card(m.content);
      TextView summary=m.text("打满四关需 4 支不同队伍，组合队须全员首次参赛。可在冬谷器者列表点「只检查画面」核对当前可见次数。",14,true);
      m.pad(summary,14,11);teams.addView(summary);
      winterTeam(m,teams,"单人队 · 各自成队","李小孩项链、向日葵、赤壁赋页、天王石刻");
      winterTeam(m,teams,"双人队 · 缺一不可","庞贝 ＋ 汉谟拉比法典");
      winterTeam(m,teams,"三人队 · 缺一不可","太阳神鸟 ＋ 小宋香炉 ＋ 素纱单衣");
      return;
    }
    JSONObject progress=WeeklyBoard.cached(m.store,m.p);
    m.content.addView(m.action("检查周常进度",R.drawable.ui_search,false,()->m.startSpecial("scan")));
    m.space(m.content,8);
    int done=0,unknown=0;
    for(int j=0;j<6;j++){
      int n=progress.optInt(""+j,-1);
      if(n>=GOAL[j])done++;else if(n<0)unknown++;
    }
    String info=progress.optString("at","尚未检查")+" · "+(unknown==0?"六项中还差 "+(6-done)+" 项":done+" 项已完成，"+unknown+" 项待检查");
    m.content.addView(m.secondary(info,13));
    m.content.addView(m.secondary("所选项目全部完成后统一领奖。只检查进度时不领取。",13));
    for(int i=0;i<6;i++){
      int k=i,n=progress.optInt(""+i,-1);
      m.space(m.content,10);
      LinearLayout card=m.card(m.content),row=m.row(card);m.pad(row,14,8);
      LinearLayout left=m.column();
      left.addView(m.text(TASKS[i],15,true));
      String count=n<0?"待检查 · 目标 "+GOAL[i]:n+" / "+GOAL[i]+(n>=GOAL[i]?" · 已完成":" · 还差 "+(GOAL[i]-n));
      left.addView(m.secondary(count,13));
      m.stretch(row,left);
      Switch sw=m.toggle(TASKS[i],enabled(m.p,i),on->save(m,"weekOn"+k,on));
      sw.setEnabled(!m.active());row.addView(sw);
      m.touchable(row,0,8,false,sw::performClick);
      m.divider(card);
      String target=m.val(TARGET[i]);
      String value=target.isEmpty()?"请选择":target;
      if(i==0){
        m.option(card,"同享器者",guest(m,target),()->people(m,"weekGuest","同享器者"));
        m.divider(card);
        m.option(card,"无法再突破时改送",guest(m,m.val("weekExtra")),()->people(m,"weekExtra","备用器者"));
        if(!m.val("weekExtra").isEmpty()){
          m.divider(card);m.option(card,"清除备用器者","",()->save(m,"weekExtra",""));
        }
        m.divider(card);
        TextView hint=m.secondary("还差件数时，达标自动突破并继续送给同一位。突破上限 "+FavorPromotion.limit(m.p)+" 级，可在「培养」调整。",13);
        m.pad(hint,14,10);card.addView(hint);
      }else if(i==1)m.option(card,"合成物资",value,()->recipe(m));
      else if(i==2)m.option(card,"升级器者",value,()->people(m,"weekHero","升级器者"));
      else if(i==3)m.option(card,"升级装备",target.isEmpty()?"填写完整装备名":value,()->input(m,"升级装备","weekGear"));
      else if(i==4){
        TextView hint=m.secondary("仅选蓝色 1 级装备，数量不足整项跳过",13);
        m.pad(hint,14,10);card.addView(hint);
      }else{
        JSONArray a=m.game.stages.optJSONArray(m.game.index(target));
        m.option(card,"速通关卡",!training(a)?"请选择":a.optString(2),()->pickStage(m));
      }
    }
    m.space(m.content,12);
    m.content.addView(m.action("检查好感度",R.drawable.ui_search,false,()->m.startSpecial("favor")));
  }
  static String guest(Main m,String name){
    return name.isEmpty()?"请选择":name+" · "+favorText(m.store.favor(m.p,name));
  }
}
