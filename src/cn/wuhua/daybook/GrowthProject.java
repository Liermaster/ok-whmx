package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.widget.*;
import java.util.*;
import org.json.*;

final class GrowthProject {
  static final String[] MODES={"器者升级","武器升级","武器洗练","焕彰"};
  static final String[] PHASES={"开启感闻","属性提升一","属性提升二","属性提升三","进修至优异","进修至特出"};
  static final String[] CATEGORIES={"器者经验","装备涂料","职业核定牌","资质证明","考核素材","拟态钢材","建立档案","冬谷币"};
  static final String[] FIELDS={"胚子锁定词","第一目标 · 命中任一条","第二目标 · 命中任一条"};
  static int mode(JSONObject p){return Math.max(0,Math.min(3,p.optInt("growMode")));}
  static int goal(JSONObject p){return p.optInt("growGoal"+mode(p),1);}
  static String who(JSONObject p){return p.optString("growWho"+mode(p));}
  static String summary(JSONObject p){
    int k=mode(p);
    String name=who(p);int n=goal(p);
    return name.isEmpty()?"请选择"+MODES[k]+"目标":name+" · "+(k==2?"最多 "+p.optInt("growTries",10)+" 次":k==3&&n>=1&&n<=6?PHASES[n-1]:"目标 "+n+" 级"+(k==0?GrowthBranches.choice(p,n):""));
  }
  static List<String> terms(JSONObject p,int i){
    String raw=p.optString("growTerms"+mode(p)+"_"+i);
    return raw.isEmpty()?new ArrayList<>():new ArrayList<>(Arrays.asList(raw.split("、")));
  }
  static List<String> stats(JSONObject data,String name){
    List<String> list=new ArrayList<>();
    JSONObject item=data.optJSONObject("gear").optJSONObject(name);
    if(item==null)return list;
    JSONArray pool=data.optJSONObject("stats").optJSONArray(item.optString("job"));
    if(pool!=null)for(int i=0;i<pool.length();i++)list.add(pool.optString(i));
    return list;
  }
  static String invalid(JSONObject p,JSONObject d){
    int m=mode(p),n=goal(p);
    if(who(p).isEmpty())return "请先选择目标";
    if(m!=2&&!p.has("growGoal"+m))return "请先设置培养目标";
    if(n<1||n>(m==3?6:m==1?60:120))return "目标超出可选范围";
    if(m==1||m==2){
      List<String> pool=stats(d,who(p));
      if(pool.isEmpty())return "请重新选择盈级武器";
      for(int i=0;i<(m==1?1:p.optBoolean("growSecond")?3:2);i++){
        List<String> values=terms(p,i);
        if(values.isEmpty()||!pool.containsAll(values))return "请设置"+(m==1?"匹配词条":FIELDS[i]);
      }
      if(m==2&&!GrowthPlan.possible(p))return "各级目标需能对应三个不同词条";
    }
    return null;
  }
  static void choose(Main m,String key,String title,List<String> labels,List<String> values,JSONObject ranks){
    boolean people=ranks!=null;
    if(values.isEmpty()){m.toast("请先在资料工具检查资料");return;}
    m.selectPerson(title,labels,people?values:null,people?Professions.ranks(m.people,ranks):null,index->{
      if(m.active())return;
      if(!people&&!values.get(index).equals(m.val(key)))
        for(int i=0;i<3;i++)m.p.remove("growTerms"+mode(m.p)+"_"+i);
      WeeklyProject.save(m,key,values.get(index));
    });
  }
  static void pick(Main m,JSONObject data,int k){
    List<String> names=new ArrayList<>(),labels=new ArrayList<>();
    boolean people=k==0||k==3;
    if(people){
      for(int i=0;i<m.people.length();i++){
        String name=m.people.optJSONObject(i).optString("name");
        if(k==3&&!data.optJSONObject("awaken").has(name)&&!GameData.prefs(m.store).getBoolean("awaken."+name,false))continue;
        names.add(name);labels.add(name);
      }
    }else{
      JSONObject weapons=data.optJSONObject("gear");
      for(Iterator<String> it=weapons.keys();it.hasNext();){
        String name=it.next();
        names.add(name);labels.add(weapons.optJSONObject(name).optString("job")+" · "+name);
      }
    }
    choose(m,"growWho"+k,people?"选择器者":"盈级武器",labels,names,people?data.optJSONObject("ranks"):null);
  }
  static void flags(Main m,LinearLayout card,String title,String key,boolean def){
    m.divider(card);
    LinearLayout row=m.row(card);m.pad(row,14,8);
    m.stretch(row,m.text(title,15,true));
    Switch sw=m.toggle(title,m.p.optBoolean(key,def),on->WeeklyProject.save(m,key,on));
    sw.setEnabled(!m.active());row.addView(sw);m.touchable(row,0,8,false,sw::performClick);
  }
  static void affix(Main m,LinearLayout card,JSONObject data,int i){
    String title=mode(m.p)==1?"匹配词条 · 任一条":FIELDS[i];
    List<String> chosen=terms(m.p,i),pool=stats(data,who(m.p));
    m.divider(card);
    m.option(card,title,chosen.isEmpty()?"请选择":String.join("、",chosen),()->{
      if(pool.isEmpty()){m.toast("请先选择武器");return;}
      boolean[] marked=new boolean[pool.size()];
      for(int j=0;j<marked.length;j++)marked[j]=chosen.contains(pool.get(j));
      new AlertDialog.Builder(m).setTitle(title).setMultiChoiceItems(pool.toArray(new String[0]),marked,
        (d,j,on)->{if(on)chosen.add(pool.get(j));else chosen.remove(pool.get(j));})
        .setPositiveButton("保存",(d,j)->WeeklyProject.save(m,"growTerms"+mode(m.p)+"_"+i,String.join("、",chosen)))
        .setNegativeButton("取消",null).show();
    });
  }
  static String materials(JSONObject cost){
    if(cost==null)return "资料不全";
    List<String> items=new ArrayList<>();
    for(Iterator<String> it=cost.keys();it.hasNext();){
      String name=it.next();
      items.add(name+" ×"+cost.optInt(name));
    }
    return String.join("、",items);
  }
  static String identity(JSONObject data,String name,int k){
    if(k==1)return "盈级 · "+data.optJSONObject("gear").optJSONObject(name).optString("job");
    return data.optJSONObject("ranks").optString(name,"品级待读取")+" · "+data.optJSONObject("professions").optString(name,"职业待读取");
  }
  static JSONObject actorNode(JSONObject data,String name,int lv){
    int i=GrowthAudit.index(lv);
    JSONArray partial=data.optJSONObject("partial").optJSONArray(name);
    if(partial!=null)return partial.optJSONObject(lv==60?3:lv<60?i:i+1);
    if(lv==60)return data.optJSONObject("precision").optJSONObject(name);
    JSONArray steps=data.optJSONObject("roles").optJSONArray(name);
    return steps==null?null:steps.optJSONObject(i);
  }
  static String nodes(JSONObject data,String name,int k){
    StringBuilder detail=new StringBuilder(identity(data,name,k));
    if(k==3){
      String job=data.optJSONObject("professions").optString(name);
      String grade=data.optJSONObject("ranks").optString(name);
      if(job.isEmpty()||grade.isEmpty())return detail+"\n请先读取器者的职业和品级";
      int start="新生".equals(grade)?0:"优异".equals(grade)?1:2;
      for(int i=start;i<6;i++){
        int[] n=GrowthRun.awakenCost(i+1);
        detail.append("\n\n").append(PHASES[i<2?i+4:i-2]).append("\n");
        if(n[0]>0)detail.append("所遇之欣 ×").append(n[0]).append("、");
        detail.append(job).append("核定牌V ×").append(n[1]).append("、深度社会学 ×").append(n[2]).append("、冬谷币 ×").append(n[3]);
      }
      return detail+"\n\n已完成的进修不会重复计算，当前节点以游戏实读为准。";
    }
    if(k==0){
      boolean incomplete=false;
      for(int level:new int[]{15,30,50,60,70,90,100,110}){
        JSONObject row=actorNode(data,name,level);
        detail.append("\n\n").append(level).append(level==60?" 级精研 · 写照":" 级考核").append("\n")
              .append(row==null?"待从本号考核页读取":materials(row));
        incomplete|=row==null;
      }
      detail.append("\n\n上排技能和下排属性的材料会在培养前从考核页读取，已点亮的不再计入。");
      return detail+(incomplete?"\n\n点「先查缺口」读取目标范围内缺少的节点。":"\n\n已完成的节点不重复计算，经验与升级费用另计。");
    }
    JSONArray rows=data.optJSONObject("gear").optJSONObject(name).optJSONArray("steps");
    if(rows==null||rows.length()<3)return detail+"\n\n尚无完整突破资料。跨越突破等级时将停止。";
    for(int i=0;i<3;i++)
      detail.append("\n\n").append(GrowthPlan.GEAR[i]).append(" 级突破\n").append(materials(rows.optJSONObject(i)));
    return detail+"\n\n实际需求会扣除已完成的节点，经验和升级费用另计。";
  }
  static void start(Main m){
    if(mode(m.p)!=2){m.startSpecial("growth");return;}
    String lock=String.join("、",terms(m.p,0));
    new AlertDialog.Builder(m).setTitle("确认武器洗练")
        .setMessage(summary(m.p)+"\n优先锁定 "+lock+" 中的一条。锁定会消耗珀片，可能无法撤销。"+
          (m.p.optBoolean("growSecond")?"达到第一目标后会再锁一条。":""))
        .setNegativeButton("取消",null).setPositiveButton("确认开始",(d,i)->m.startSpecial("growth")).show();
  }
  static void draw(Main m){
    JSONObject data;
    try{data=m.store.asset("growth.json");}catch(Exception e){m.toast("读取培养资料失败");return;}
    int k=mode(m.p);
    LinearLayout types=m.row(m.content);
    for(int i=0;i<4;i++){
      int j=i;
      TextView t=m.text(MODES[i],14,true);
      t.setGravity(17);t.setTextColor(k==i?m.white:m.green);
      m.touchable(t,k==i?m.green:m.soft,10,false,()->{if(!m.active()){Store.put(m.p,"growMode",j);m.persist();m.go(m.page);}});
      if(i!=0)m.space(types,5);
      types.addView(t,new LinearLayout.LayoutParams(0,m.dp(48),1));
    }
    m.heading(m.content,"培养目标");
    LinearLayout goal=m.card(m.content);
    m.option(goal,k==0||k==3?"选择器者":"盈级武器",who(m.p).isEmpty()?"请选择":who(m.p),()->pick(m,data,k));
    if(k!=2&&!who(m.p).isEmpty()&&(k!=1||data.optJSONObject("gear").has(who(m.p)))){
      m.divider(goal);
      m.option(goal,"各阶段材料参考",identity(data,who(m.p),k),()->new AlertDialog.Builder(m)
        .setTitle(who(m.p)+" · 各阶段材料").setMessage(nodes(data,who(m.p),k)).setPositiveButton("关闭",null).show());
    }
    if(k==1||k==2)affix(m,goal,data,0);
    if(k==2){
      affix(m,goal,data,1);
      flags(m,goal,"锁住第一目标，继续洗第三条","growSecond",false);
      if(m.p.optBoolean("growSecond"))affix(m,goal,data,2);
      m.divider(goal);
      m.option(goal,"本次洗练上限",m.p.optInt("growTries",10)+" 次",()->m.numbers("growTries","本次洗练上限",new int[]{1,2,3,5,10,20,30,50,100,200}," 次"));
    }else{
      m.divider(goal);
      int size=k==0?120:k==1?60:6;
      List<String> labels=new ArrayList<>();
      for(int i=1;i<=size;i++)labels.add(k==3?PHASES[i-1]:i+" 级");
      String title=k==3?"焕彰阶段":"目标等级";
      m.option(goal,title,m.p.has("growGoal"+k)?labels.get(Math.max(0,Math.min(size,goal(m.p))-1)):"请选择",
        ()->m.select(title,labels,i->WeeklyProject.save(m,"growGoal"+k,i+1)));
      if(k==0&&m.p.has("growGoal0")){
        int target=goal(m.p);
        if(target>=90&&target<=100)flags(m,goal,"点亮 90 级下方的生命强化","growLife90",false);
        if(target>=111)flags(m,goal,"点亮通往 120 级的最后一格生命强化","growLife120",false);
        m.divider(goal);
        TextView tip=m.secondary("按目标等级点亮上排技能和下排前置属性"+(target>100?"，含 90 级生命和 100 级攻击强化":"")+"。",13);
        m.pad(tip,14,9);goal.addView(tip);
      }
      m.heading(m.content,"材料补充");
      LinearLayout c=m.card(m.content);
      m.option(c,"先查缺口","开始培养前自动核算，也可单独查看",()->m.startSpecial("preview"));
      GrowthBudget.draw(m,c);
      flags(m,c,"优先使用对应物资自选包","growBoxes",true);
      flags(m,c,"合成或兑换不能直接刷取的材料","growMake",true);
      flags(m,c,"体力不足时使用体力药","growMedicine",false);
      m.heading(m.content,"允许消耗体力速通");
      LinearLayout farm=m.card(m.content);
      for(int i=0;i<CATEGORIES.length;i++){
        if(k==1&&(i==0||i==2||i==3||i==6)||k!=1&&(i==1||i==5)||k==3&&(i==3||i==4||i==6))continue;
        flags(m,farm,CATEGORIES[i],"growFarm"+i,false);
      }
    }
  }
}
