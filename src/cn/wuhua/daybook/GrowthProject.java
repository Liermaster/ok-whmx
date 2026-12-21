package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.widget.*;
import java.util.*;
import org.json.*;

final class GrowthProject {
  static final int FAVOR=4;
  static final String[] MODES={"器者升级","武器升级","武器洗练","焕彰","好感度突破"};
  static final String[] PHASES={"开启感闻","属性提升一","属性提升二","属性提升三","进修至优异","进修至特出"};
  static final String[] CATEGORIES={"器者经验","装备涂料","职业核定牌","资质证明","考核素材","拟态钢材","建立档案","冬谷币"};
  static final String[] FIELDS={"胚子锁定词","第一目标 · 命中任一条","第二目标 · 命中任一条"};
  static int mode(JSONObject p){return Math.max(0,Math.min(FAVOR,p.optInt("growMode")));}
  static int goal(JSONObject p){return p.optInt("growGoal"+mode(p),1);}
  static String who(JSONObject p){return p.optString("growWho"+mode(p));}
  static String summary(JSONObject p){
    int k=mode(p);
    String name=who(p);int n=goal(p);
    if(k==FAVOR)return (name.isEmpty()?"全部达标器者":name)+" · 最高 "+FavorPromotion.limit(p)+" 级";
    if(!name.isEmpty()&&k!=2&&!p.has("growGoal"+k))
      return name+(k==3?" · 请选择焕彰阶段":" · 请选择目标等级");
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
    if(m==FAVOR)return null;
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
  static void pick(Main m,JSONObject data,int k){
    if(m.active())return;
    if(k==1||k==2){
      new GearPicker(m,data.optJSONObject("gear"),k).dialog.show();
      return;
    }
    List<String> names=new ArrayList<>();
    for(int i=0;i<m.people.length();i++){
      String name=m.people.optJSONObject(i).optString("name");
      if(k==3&&!data.optJSONObject("awaken").has(name)&&!GameData.prefs(m.store).getBoolean("awaken."+name,false))continue;
      names.add(name);
    }
    if(names.isEmpty()){m.toast("请先在资料工具检查资料");return;}
    if(k==3){Awakening.pick(m,names,Professions.ranks(m.people,data.optJSONObject("ranks")));return;}
    m.selectPerson("选择器者",names,names,Professions.ranks(m.people,data.optJSONObject("ranks")),
        index->WeeklyProject.save(m,"growWho"+k,names.get(index)));
  }
  static String materialArt(int i,String job){
    switch(i){
      case 0:return "深度社会学";
      case 1:return "精炼灰雾涂料";
      case 2:return (Professions.JOBS.contains(job)?job:"轻锐")+"核定牌IV";
      case 3:return "资质证明IV";
      case 4:return "颜料-矿物颜料";
      case 5:return "III型拟态钢材";
      case 6:return "建立档案";
      case 7:return "冬谷币";
      default:return "";
    }
  }
  static void flags(Main m,LinearLayout card,String title,String key,boolean def){
    flags(m,card,title,key,def,"");
  }
  static void flags(Main m,LinearLayout card,String title,String key,boolean def,String art){
    m.divider(card);
    LinearLayout row=m.row(card);m.pad(row,14,8);
    if(!art.isEmpty())m.picture(row,art,36);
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
    JSONObject gaps=data.optJSONObject("partial");
    JSONArray partial=gaps==null?null:gaps.optJSONArray(name);
    JSONArray steps=data.optJSONObject("roles").optJSONArray(name);
    JSONObject found=lv==60?data.optJSONObject("precision").optJSONObject(name):steps==null?null:steps.optJSONObject(i);
    return found!=null||partial==null?found:partial.optJSONObject(lv==60?3:lv<60?i:i+1);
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
      detail.append("\n\n技能与属性");
      for(int j=0;j<GrowthBranches.LEVEL.length;j++)for(int part=0;part<2;part++){
        if(part==0&&j>=GrowthBranches.UP.length)continue;
        int id=2*j+part;JSONObject row=GrowthData.branch(data,name,id);
        detail.append("\n\n").append(GrowthBranches.label(id)).append("\n")
              .append(row==null?"待从考核页读取":materials(row));
        incomplete|=row==null;
      }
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
  static String[] favorSteps(){
    String[] labels=new String[9];
    for(int i=2;i<=10;i++)labels[i-2]=i+" 级 · "+FavorNode.step(i)+"  "+FavorNode.reward(i);
    return labels;
  }
  static void favor(Main m){
    String who=who(m.p);
    int limit=FavorPromotion.limit(m.p);
    List<String> people=new ArrayList<>();
    for(int i=0;i<m.people.length();i++)people.add(m.people.optJSONObject(i).optString("name"));
    Set<String> ready=FavorPromotion.eligible(m.store,m.p,people);
    m.heading(m.content,"突破目标");
    LinearLayout card=m.card(m.content);
    m.option(card,"突破范围",who.isEmpty()?"全部达标器者":who+" · "+WeeklyProject.favorText(m.store.favor(m.p,who)),()->
      m.select("突破范围",Arrays.asList("全部达标器者","指定器者"),i->{
        if(i==0)WeeklyProject.save(m,FavorPromotion.TARGET,"");
        else WeeklyProject.people(m,FavorPromotion.TARGET,"选择突破器者");
      }));
    m.divider(card);
    m.option(card,"突破上限",limit+" 级",()->new AlertDialog.Builder(m)
        .setTitle("突破上限").setSingleChoiceItems(favorSteps(),limit-2,
            (d,i)->{d.dismiss();WeeklyProject.save(m,FavorPromotion.CEILING,i+2);})
        .setNegativeButton("取消",null).show());
    flags(m,card,"任务结束后自动突破本次达标的器者",FavorPromotion.AUTO,false);
    TextView hint=m.secondary("按以上范围和上限执行。只点亮已有好感可解锁的节点，保留剩余好感，不赠送物资。",13);
    m.pad(hint,14,10);card.addView(hint);
    m.heading(m.content,"本账号进度");
    LinearLayout progress=m.card(m.content);
    boolean initial=who.isEmpty()&&!FavorBook.initialized(m.store,m.p);
    m.option(progress,who.isEmpty()?"已达标 "+ready.size()+" 位":"当前进度",
        initial?"首次运行时读取器者好感度":!who.isEmpty()?who+" · "+WeeklyProject.favorText(m.store.favor(m.p,who))
        :ready.isEmpty()?"暂无可突破的记录":String.join("、",ready),
        ()->WeeklyProject.people(m,null,"本账号好感度"));
    m.divider(progress);
    m.option(progress,who.isEmpty()?"同步达标器者":"同步 "+who+" 的好感度","只读取游戏内等级和进度",()->m.startSpecial("preview"));
  }
  static void draw(Main m){
    JSONObject data;
    try{data=GrowthData.load(m.store);}catch(Exception e){m.toast("读取培养资料失败");return;}
    int k=mode(m.p);
    boolean compact=m.getResources().getConfiguration().screenWidthDp<510;
    if(!compact)m.tabs(m.content,MODES,k,j->{if(!m.active()){Store.put(m.p,"growMode",j);m.persist();m.go(m.page);}});
    LinearLayout types=compact?m.row(m.content):null;
    for(int i=0;compact&&i<MODES.length;i++){
      if(compact&&i==3){m.space(m.content,5);types=m.row(m.content);}
      int j=i;
      TextView t=m.text(MODES[i],14,true);
      t.setGravity(17);t.setTextColor(k==i?m.white:m.green);
      m.touchable(t,k==i?m.green:m.soft,10,false,()->{if(!m.active()){Store.put(m.p,"growMode",j);m.persist();m.go(m.page);}});
      if(i!=0&&(!compact||i!=3))m.space(types,5);
      types.addView(t,new LinearLayout.LayoutParams(0,m.dp(48),1));
    }
    if(k==FAVOR){favor(m);return;}
    m.heading(m.content,"培养目标");
    LinearLayout goal=m.card(m.content);
    m.option(goal,k==0||k==3?"选择器者":"盈级武器",k==3?Awakening.label(m.store,m.p,who(m.p)):who(m.p).isEmpty()?"请选择":who(m.p),()->pick(m,data,k));
    if(k==3){
      m.divider(goal);
      m.option(goal,"同步本号焕彰进度","只看列表角标，具体阶段在培养时核对",()->m.startSpecial("awaken"));
    }
    if(k!=2&&!who(m.p).isEmpty()&&(k!=1||data.optJSONObject("gear").has(who(m.p)))){
      m.divider(goal);
      m.option(goal,"各阶段材料参考",identity(data,who(m.p),k)+(k==0?" · 已记录 "+GrowthData.count(data,who(m.p))+"/30 个节点":""),()->new AlertDialog.Builder(m)
        .setTitle(who(m.p)+" · 各阶段材料").setMessage(nodes(data,who(m.p),k)).setPositiveButton("关闭",null).show());
    }
    if(k==1){
      m.divider(goal);
      m.option(goal,"从库存挑选 1 级武器","只检查未穿戴的盈级武器，选用后仍需点击开始培养",()->m.startSpecial("gearRead"));
      try{
        JSONObject saved=new JSONObject(m.store.prefs.getString(GrowthGear.candidateKey(m.p),"{}"));
        String found=saved.optString("name"),attrs=saved.optString("attrs");
        if(data.getJSONObject("gear").has(found)&&attrs.split("/").length==3){
          m.divider(goal);
          m.option(goal,"选用 "+found+" · 1 → 2 级",attrs,()->{
            if(m.active())return;
            Store.put(m.p,"growWho1",found);Store.put(m.p,"growGoal1",2);
            Store.put(m.p,"growTerms1_0",attrs.split("/")[0]);
            Store.put(m.p,"lowWeapon",found);Store.put(m.p,"lowStats",attrs);
            m.persist();m.redraw();
          });
        }
      }catch(JSONException ignore){}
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
      if(k==3){
        int n=goal(m.p);
        m.option(goal,"焕彰阶段",m.p.has("growGoal3")&&n>=1&&n<=PHASES.length?PHASES[n-1]:"请选择",
            ()->m.select("焕彰阶段",Arrays.asList(PHASES),i->WeeklyProject.save(m,"growGoal3",i+1)));
      }else{
        m.option(goal,"目标等级",m.p.has("growGoal"+k)?goal(m.p)+" 级":"请选择",
            ()->GrowthLevel.show(m,k));
      }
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
      flags(m,c,"合成不能直接刷取的材料","growMake",true);
      if(k==1){
        flags(m,c,"易物所补齐武器突破材料","growTrade",false);
        TextView rule=m.secondary("先在资料工具读取兑换库存。自选包用完后，按突破缺口从招集易市补货，再刷取缺少的材料。",12);
        m.pad(rule,14,8);c.addView(rule);
      }
      flags(m,c,"体力不足时使用体力药","growMedicine",false);
      m.heading(m.content,"允许消耗体力速通");
      LinearLayout farm=m.card(m.content);
      for(int i=0;i<CATEGORIES.length;i++){
        if(k==1&&(i==0||i==2||i==3||i==6)||k!=1&&(i==1||i==5)||k==3&&(i==3||i==4||i==6))continue;
        flags(m,farm,CATEGORIES[i],"growFarm"+i,false,materialArt(i,data.optJSONObject("professions").optString(who(m.p))));
      }
    }
  }
}
