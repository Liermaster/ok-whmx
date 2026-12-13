package cn.wuhua.daybook;
import android.graphics.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class GrowthRun {
  final Runner r;
  final WeeklyActions a;
  final JSONObject d;
  final GameData game;
  final String name;
  final int mode,goal;
  final GrowthGear gear;
  final GrowthAudit audit;
  final GrowthBranches branches;
  boolean studied;
  final StringBuilder liveCosts=new StringBuilder();
  int level,cap,progress;
  int[] first;
  String job="";
  static final Pattern RATIO=Pattern.compile("([0-9]{1,8})/([0-9]{1,8})");
  GrowthRun(Runner r)throws Exception{
    this.r=r;a=new WeeklyActions(r);
    d=r.store.asset("growth.json");game=new GameData(r.store);
    name=GrowthProject.who(r.p);mode=GrowthProject.mode(r.p);goal=GrowthProject.goal(r.p);
    gear=new GrowthGear(this);audit=new GrowthAudit(this);branches=new GrowthBranches(this);
  }
  static int[] ratio(String value){
    Matcher m=RATIO.matcher(value);
    if(!m.matches())return null;
    return new int[]{Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2))};
  }
  void check(boolean ok,String reason)throws Exception{if(!ok)throw new Exception("培养 · "+reason);}
  void actor()throws Exception{
    FavorBook book=new FavorBook(r);
    book.open();a.actor(name);
    check(a.guest(name)&&a.title("器者"),"未确认器者 "+name);
  }
  boolean precisionPending(){return mode==0&&goal>=60&&cap<=70&&!studied;}
  boolean done(){
    if(mode!=0)return level>=stageGoal();
    return level>goal||level==goal&&!precisionPending()&&!(cap==level&&GrowthBranches.breakNeeded(level,goal));
  }
  String finish()throws Exception{
    if(mode==0&&level==goal)branches.apply();
    return name+" 已达到目标";
  }
  int shownLevel()throws Exception{
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(Math.abs(w.box.centerX()-753)>35||Math.abs(w.box.centerY()-111)>12)continue;
      String s=RoleLabel.key(w.text);
      if(s.matches("[0-9]{1,3}(/[0-9]{1,3})?"))return Integer.parseInt(s.split("/")[0]);
    }
    String raw=RoleLabel.at(r.v,751,112,45,47);
    return raw.matches("[0-9]{1,3}")?Integer.parseInt(raw):-1;
  }
  void precision()throws Exception{
    actor();
    check(audit.badge()==0,"精研状态有变化");
    a.click(976,202,1230);
    audit.locate(60);
    check(a.exact(name,280,163,85,17)!=null&&a.text("未解锁"),"未确认精研器者或当前状态");
    audit.verify(60);
    check(audit.precisionMet(240)&&audit.precisionMet(315),"未确认精研等级和品级条件");
    a.submit(a.exact("解锁",978,548,42,19));
    a.afterUpgrade(true);
    r.home();actor();check(audit.badge()==1,"未确认写照已解锁，未重复提交");
    studied=true;r.home();
  }
  void hero()throws Exception{
    actor();
    int badge=audit.badge();
    studied=badge==1;
    String shown=a.label(801,111,23,12);
    int detail=WeeklyActions.integer(shown);
    if(detail>=60&&detail<=70&&goal>=60&&detail<=goal)check(badge>=0,"未确认精研状态");
    if(detail>0&&detail<=120&&(detail>goal||detail==goal&&!GrowthBranches.breakNeeded(goal,goal))){
      level=detail;progress=0;cap=level<=70?70:120;return;
    }
    check(a.exact("+",1213,109,26,23)!=null||a.exact("十",1213,109,26,23)!=null,"未确认升级入口");
    a.click(1213,108,930);
    check(a.guest(name)&&a.title("器者升级"),"未确认升级页");
    level=shownLevel();progress=-1;
    if(level<1)level=detail;
    if(detail>0)check(detail==level,"详情和升级页等级不一致");
    if(level>=60&&level<=70&&goal>=60)check(badge>=0,"未确认精研状态");
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(y<77||y>141)continue;
      String s=RoleLabel.key(w.text);

      if(x>817&&x<1030){
        int[] pair=ratio(s);
        if(pair!=null)progress=pair[0];
      }
    }
    check(level>0&&level<=120,"未读清器者等级");
    if(level>goal)return;
    if(a.text("突破等级上限")||a.text("经验已满")||a.text("经验值已满")||a.text("等级已满")){cap=level;progress=0;return;}
    cap=120;
    for(int c:GrowthPlan.HERO)if(c>level){cap=c;break;}
    if(progress<0){
      int[] pair=ratio(RoleLabel.at(r.v,911,110,155,34));
      if(pair!=null)progress=pair[0];
    }
    check(progress>=0&&a.books()==0,"未读清当前经验或升级页已有选择");
  }
  int[] demands(int y)throws Exception{
    List<Ocr.Word> rows=new ArrayList<>();
    for(Ocr.Word w:r.v.words(Runner.ALL))if(w.box.centerX()>785&&Math.abs(w.box.centerY()-y)<18&&ratio(RoleLabel.key(w.text))!=null)rows.add(w);
    rows.sort(Comparator.comparingInt(w->w.box.centerX()));
    int[] out=new int[rows.size()];
    for(int j=0;j<out.length;j++)out[j]=ratio(RoleLabel.key(rows.get(j).text))[1];
    return out;
  }
  void phase()throws Exception{
    if(a.text("已提升至最高等级")||a.text("已提升至最高等")){level=6;return;}
    check(a.guest(name)&&a.title("焕彰"),"未确认焕彰器者");
    int costY=a.text("进修为")?597:559;
    int[] cost=demands(costY);
    if(cost.length==0){
      List<Integer> xs=new ArrayList<>();
      for(int x:new int[]{906,1009,1113}){
        int[] pair=ratio(RoleLabel.at(r.v,x,costY,91,29));
        if(pair!=null)xs.add(pair[1]);
      }
      cost=xs.stream().mapToInt(i->i).toArray();
    }
    if(a.text("进修为优异")||a.text("进修为特出")){
      level=a.text("进修为优异")?0:1;
      check(cost.length==3,"未读清进修成本");
      first=new int[]{cost[0],cost[1],cost[2],150000};
    }else if(cost.length==3&&cost[0]==20&&a.text("感闻")){
      level=2;first=new int[]{cost[0],cost[1],cost[2],600000};
    }else if(cost.length==2&&a.text("属性提升")){
      int bars=0;
      for(int x:new int[]{857,983,1107}){
        int n=0;
        for(int y=78;y<=101;y++)if(StockShelf.light(r.v.pixels[1280*y+x])>235)n++;
        if(n>=4)bars++;
      }
      level=3+bars;check(level<=5,"未能核对属性提升阶段");
      first=new int[]{0,cost[0],cost[1],300000};
    }else throw new Exception("未读清焕彰阶段和所需材料");
    String coins=a.label(927,level<2?654:635,49,16);
    check(coins.matches("[1-9][0-9]{3,6}"),"未确认焕彰费用");
    first[3]=Integer.parseInt(coins);
  }
  void awaken()throws Exception{
    actor();
    for(int i=0;i<game.people.length();i++){
      JSONObject person=game.people.getJSONObject(i);
      if(name.equals(person.optString("name")))job=person.optString("profession");
    }
    check(Professions.JOBS.contains(job),"未确认器者职业");
    a.click(1064,507,1020);
    if(a.text("点击任意")||a.text("通过以上")||a.text("器者可通过"))a.click(1133,590,790);
    phase();
  }
  void inspect()throws Exception{
    if(mode==0)hero();
    else if(mode==1)gear.find(false);
    else awaken();
  }
  int stageGoal(){return mode!=3?goal:goal==5?1:goal==6?2:goal+2;}
  static int[] awakenCost(int phase){
    if(phase<1||phase>6)throw new IllegalArgumentException("焕彰阶段超出范围");
    return phase<3?new int[]{5,10,20,150000}:phase==3?
          new int[]{20,50,70,600000}:new int[]{0,25,35,300000};
  }
  GrowthPlan plan()throws Exception{
    GrowthPlan plan=new GrowthPlan(r.p,d);
    if(mode==3){
      for(int phase=level+1;phase<=stageGoal();phase++){
        int[] amounts=phase==level+1?first:awakenCost(phase);
        String[] materials={"所遇之欣",job+"核定牌V",GrowthPlan.BOOK[4],"冬谷币"};
        for(int i=0;i<4;i++)GrowthPlan.add(plan.need,materials[i],amounts[i]);
      }
    }else{
      plan.levels(mode==1,name,level,cap,progress,goal);
      if(mode==1)plan.weaponMaterials.addAll(plan.need.keySet());
      if(precisionPending())plan.precision(name);
      if(mode==0)branches.include(plan);
    }
    return plan;
  }
  String run(boolean preview)throws Exception{
    String invalid=GrowthProject.invalid(r.p,d);
    check(invalid==null,invalid);
    r.stage(GrowthProject.MODES[mode],name+" · 核对目标");
    if(mode==2){
      check(!preview,"洗练不可从材料检查启动");
      return gear.wash();
    }
    try{return calculate(preview);}
    catch(Exception e){
      String report=r.store.prefs.getString(GrowthBudget.key(r.p),"");
      if(report.endsWith("正在重新核算"))GrowthBudget.save(r,"核算未完成 · "+e.getMessage());
      throw e;
    }
  }
  String calculate(boolean preview)throws Exception{
    GrowthBudget.save(r,"正在重新核算");
    r.stage("培养 · 先计算材料",name+" · 读取当前进度");
    inspect();
    if(level>stageGoal()||mode!=0&&level==stageGoal()){
      GrowthBudget.save(r,name+" 已达目标，无需消耗");
      return name+" 已达目标";
    }
    audit.readPath();
    if(mode==1)for(int lv:GrowthPlan.GEAR)if(lv>=cap&&lv<goal){
      JSONArray steps=d.getJSONObject("gear").getJSONObject(name).optJSONArray("steps");
      JSONObject row=steps==null?null:steps.optJSONObject(Arrays.binarySearch(GrowthPlan.GEAR,lv));
      check(row!=null,"缺少 "+lv+" 级突破资料，未消耗");
      liveCosts.append(lv).append(" 级突破　").append(GrowthProject.materials(row)).append("\n");
    }
    if(mode==3)for(int i=level+1;i<=stageGoal();i++){
      int[] q=i==level+1?first:awakenCost(i);
      liveCosts.append(GrowthProject.PHASES[i<=2?i+3:i-3]).append(i==level+1?" · 实读":" · 预计")
        .append("　所遇之欣 ×").append(q[0]).append("、").append(job).append("核定牌V ×").append(q[1])
        .append("、深度社会学 ×").append(q[2]).append("、冬谷币 ×").append(q[3]).append("\n");
    }
    GrowthPlan plan=plan();
    if(plan.need.isEmpty()&&plan.xp==0&&done()){
      GrowthBudget.save(r,name+" 已达目标，所选节点均已完成");
      return name+" 已达目标";
    }
    TradeRun market=mode==1&&r.p.optBoolean("growTrade")?new TradeRun(r):null;
    if(market!=null&&market.book.pending()!=null)throw new Exception("请先在资料工具核对易物所扣款");
    GrowthStock stock=new GrowthStock(r,plan);stock.read();
    plan.prepare(game.stages,market==null?null:market.book);
    r.log("培养 · 总需 "+GrowthPlan.summary(plan.need)+(plan.xp>0?" · 经验 "+plan.xp:""));
    String gap=GrowthPlan.summary(plan.lack);
    String report=(gap.isEmpty()?"无需刷取":"缺口 "+gap)+" · 自选包 "+plan.boxes.values().stream().mapToInt(i->i).sum()+" 个 · 速通 "+plan.farm.values().stream().mapToInt(i->i).sum()+" 次";
    if(plan.purchase.length()>0){
      StringJoiner goods=new StringJoiner("、");
      for(TradeBook.Offer o:TradeBook.offers.values())if(plan.purchase.has(o.id))goods.add(o.name+" ×"+plan.purchase.optInt(o.id));
      report+=" · 易物所 "+goods+" · 消耗 "+TradeBook.totals(plan.purchase);
    }else if(market!=null&&market.book.balance(0)<0)report+=" · 易物所库存未读取";
    if(!plan.craft.isEmpty())report+=" · 合成 "+GrowthPlan.summary(plan.craft);
    if(!plan.blocked.isEmpty())report+=" · 未解决 "+GrowthPlan.summary(plan.blocked);
    r.log("培养 · "+report);
    GrowthBudget.save(r,GrowthBudget.text(plan,liveCosts.toString(),report));
    if(preview)return report;
    check(plan.blocked.isEmpty(),"材料未齐，未开始消耗 · "+GrowthPlan.summary(plan.blocked));
    r.stage("培养 · 核算完成",report);
    if(plan.purchase.length()>0)market.spend(plan.purchase,true);
    stock.acquire(game);
    if(plan.purchase.length()>0||!plan.farm.isEmpty()||!plan.boxes.isEmpty()||!plan.craft.isEmpty()){
      GrowthPlan audit=plan();
      new GrowthStock(r,audit).read();audit.prepare(game.stages);
      check(audit.farm.isEmpty()&&audit.boxes.isEmpty()&&audit.blocked.isEmpty()&&audit.craft.isEmpty(),"补充后库存仍不足，未继续消耗");
      plan=audit;
    }
    int expected=level;
    int[] planned=first;
    for(int step=0;step<26;step++){
      r.stage(GrowthProject.MODES[mode],name+" · 复核进度");
      if(mode==1)gear.find(true);else inspect();
      check(level==expected,"当前进度变化，请重新计算");
      if(done())return finish();
      int before=level;
      if(mode==3){
        check(Arrays.equals(planned,first),"当前焕彰用量与计划不符，未继续消耗");
        Point submit=a.exact("焕彰",1051,638,57,26);
        if(submit==null)submit=a.exact("煥彰",1051,638,57,26);
        if(submit==null)submit=a.exact("提升",1051,638,57,26);
        check(submit!=null&&a.guest(name),"未确认焕彰提交");
        a.submit(submit);
        r.sleep(1680);r.shot();
        if(a.text("点击任意"))a.click(1139,555,840);
        phase();check(level==before+1,"焕彰结果不明，不重复提交");
        if(level<stageGoal())planned=awakenCost(level+1);
      }else if(level>=60&&precisionPending()){
        precision();continue;
      }else if(level==cap){
        if(mode==1)gearBreak();
        else exam();
        r.home();inspect();check(level==before&&cap>before,"突破结果未确认");
      }else increase(plan);
      expected=level;
      if(done())return finish();
    }
    throw new Exception("进度未达到目标，已停止");
  }
  void exam()throws Exception{
    Point jump=a.exact("突破等级上限",1078,667,120,25);
    check(jump!=null&&a.guest(name),"未找到突破等级上限");
    a.click(jump.x,jump.y,1290);
    check(a.title("器者考核"),"未进入考核");
    audit.locate(level);
    audit.verify(level);
    check(a.text(level+"级上限突破")&&a.text("解锁条件")&&!a.text("未解锁")&&!a.text("未达成"),"未确认考核条件");
    a.submit(a.exact("考核",1106,606,72,25));
    a.afterUpgrade(level==50||level==70);
  }
  void gearBreak()throws Exception{
    Point b=r.first(new Rect(782,565,1260,712),"=突破","=等级突破","=突破等级上限");
    check(b!=null&&equipName(),"未确认武器突破");
    a.submit(b);
    if(a.text("突破材料")&&a.text(name)&&a.text("确认突破"))a.submit(a.exact("确认突破",800,607,285,55));
  }
  boolean equipName()throws Exception{return gear.equip.sameGear(name);}
  void increase(GrowthPlan plan)throws Exception{
    boolean item=mode==1;
    int target=Math.min(goal,cap),rem=-progress;
    JSONArray cost=d.getJSONArray(item?"paint":"book");
    for(int l=level;l<target;l++)rem+=cost.getInt(l);
    String[] cards=item?GrowthPlan.PAINT:GrowthPlan.BOOK;
    int count=0;
    while(rem>0){
      int[] available=new int[5];
      for(int i=0;i<5;i++)available[i]=plan.stock.getOrDefault(cards[i],0);
      int choice=GrowthPlan.card(available,item?50:500,rem,target==cap?Integer.MAX_VALUE:cost.getInt(target));
      check(choice>=0&&count<1200,"单次可用经验材料不足");
      int x=item?new int[]{345,684,570,458,345}[choice]:779+106*choice;
      int y=item?(choice==0?244:132):446;
      check(item?equipName():a.guest(name)&&a.books()==count,"升级选择页变化");
      a.click(x,y,365);count++;
      GrowthPlan.add(plan.stock,cards[choice],-1);
      rem-=(item?50:500)<<choice;
      if(item){
        String lv=gear.line(983,174,185,30);
        Matcher levels=Pattern.compile("lv\\.?([0-9]{1,2}).*?lv\\.?([0-9]{1,2})").matcher(lv);
        if(!levels.find())levels=Pattern.compile("lv\\.?([0-9]{1,2}).*?lv\\.?([0-9]{1,2})").matcher(RoleLabel.at(r.v,971,174,184,32));
        if(levels.find(0)){
          int proposed=Integer.parseInt(levels.group(2));
          check(proposed<=target,"预览等级超过指定目标");
          if(proposed==target)rem=0;
        }
      }
    }
    if(!item){
      check(a.guest(name)&&a.books()==count&&shownLevel()==target,"升级预览与目标等级不符，未提交");
      a.submit(a.exact("等级提升",1142,667,57,19));
    }else{
      check(equipName(),"升级前装备已变化");
      String line=gear.line(946,174,195,30);
      check(line.matches(".*lv[.]?"+target+"$"),"装备预览与目标等级不符，未提交");
      String fee=a.label(1007,603,54,18);
      check(fee.matches("[1-9][0-9]{0,6}"),"未确认升级费用");
      a.submit(a.exact("升级",954,651,44,19));
    }
    a.afterUpgrade(!item&&level<60&&target>=60);
    r.home();inspect();
    check(level==target,"未确认升级到 "+target+"，未重复提交");
  }
}
