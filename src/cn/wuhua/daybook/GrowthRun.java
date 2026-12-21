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
    this(r,GrowthProject.who(r.p),GrowthProject.mode(r.p),GrowthProject.goal(r.p),null);
  }
  GrowthRun(Runner r,String who,int type,int target,JSONObject data)throws Exception{
    this.r=r;a=new WeeklyActions(r);
    d=data!=null?data:type==0?GrowthData.load(r.store):r.store.asset("growth.json");game=new GameData(r.store);
    name=who;mode=type;goal=target;
    gear=new GrowthGear(this);audit=new GrowthAudit(this);branches=new GrowthBranches(this);
  }
  static int[] ratio(String value){
    Matcher m=RATIO.matcher(value);
    if(!m.matches())return null;
    return new int[]{Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2))};
  }
  void check(boolean ok,String reason)throws Exception{if(!ok)throw new Exception("培养 · "+reason);}
  void actor()throws Exception{
    if(a.title("器者")&&a.guest(name))return;
    FavorBook book=new FavorBook(r);
    if(a.title("器者升级")||a.title("器者考核")&&branches.map()){
      book.back();
      if(a.title("器者")&&a.guest(name))return;
    }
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
      if(!r.v.east.near(w,753,111,35,12))continue;
      String s=RoleLabel.key(w.text);
      if(s.matches("[0-9]{1,3}(/[0-9]{1,3})?"))return Integer.parseInt(s.split("/")[0]);
    }
    String raw=r.v.east.line(751,112,45,47);
    return raw.matches("[0-9]{1,3}")?Integer.parseInt(raw):-1;
  }
  void precision()throws Exception{
    actor();
    check(audit.badge()==0,"精研状态有变化");
    a.press("考核",978,203,48,24,1230);
    audit.locate(60);
    check(a.exact(name,280,163,85,17)!=null&&a.text("未解锁"),"未确认精研器者或当前状态");
    audit.verify(60);
    check(audit.precisionMet(240)&&audit.precisionMet(315),"未确认精研等级和品级条件");
    Point unlock=a.exact("解锁",978,548,42,19);
    check(unlock!=null,"未确认精研解锁");
    MaterialLedger receipt=a.change(unlock,"器者精研",MaterialLedger.cost(GrowthProject.actorNode(d,name,60)));
    a.afterUpgrade(true);
    actor();check(audit.badge()==1,"未确认写照已解锁，未重复提交");
    receipt.confirmed();studied=true;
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
    long epoch=r.svc.focusEpoch;
    a.levelEntry(930);
    a.awaitBooks(name,0,epoch,false);
    level=shownLevel();progress=-1;
    if(level<1)level=detail;
    if(detail>0)check(detail==level,"详情和升级页等级不一致");
    if(level>=60&&level<=70&&goal>=60)check(badge>=0,"未确认精研状态");
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(y<77||y>141)continue;
      String s=RoleLabel.key(w.text);

      if(x>r.v.rightX(817)&&x<r.v.rightX(1030)){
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
      int[] pair=ratio(r.v.east.line(911,110,155,34));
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
  long awakeningOwner=-1;
  String resonanceSkill="";
  boolean attributePage()throws Exception{
    if(!boundAwakening()||!(a.title("焕彰")||a.title("煥彰"))||
        !a.text("属性提升")||!a.text("感闻技能"))return false;
    String skill=RoleLabel.at(r.v,r.v.leftX(335),r.v.middleY(106),273,48);
    return !skill.isEmpty()&&skill.equals(resonanceSkill);
  }
  private int numberAt(int x,int y,boolean percent)throws Exception{
    String value=r.v.west.line(x,y,67,26);
    if(!value.matches(percent?"[0-9]{1,3}%":"[0-9]{1,5}"))return -1;
    return Integer.parseInt(value.replace("%",""));
  }
  void attributes()throws Exception{
    check(attributePage(),"共鸣技能或目标窗口变化");
    if(a.text("已提升至最高等")||a.text("已达最高等")){level=6;return;}
    check(a.exact("升级",1121,658,67,21)!=null&&a.exact("取消",881,658,62,21)!=null,"未确认共鸣升级面板");
    int row=-1,lines=0;
    for(int y:new int[]{452,486,520,554}){
      int from=numberAt(400,y,y>=520),to=numberAt(539,y,y>=520);
      if(from<=0||to<=from||from%(to-from)!=0)continue;
      int stage=from/(to-from);
      if(stage<1||stage>3)continue;
      check(row<0||row==stage,"各项属性显示的阶段不一致");
      row=stage;lines++;
    }
    check(lines>=2,"共鸣提升阶段未读清");
    int[] cost=demands(579);
    String coin=r.v.east.line(1020,615,115,27);
    check(cost.length==2&&cost[0]>0&&cost[1]>0&&coin.matches("[1-9][0-9]{3,6}"),"共鸣材料或费用未读清");
    level=2+row;first=new int[]{0,cost[0],cost[1],Integer.parseInt(coin)};
  }
  boolean boundAwakening(){return awakeningOwner>=0&&awakeningOwner==r.svc.focusEpoch;}
  Point resonance()throws Exception{
    if(!boundAwakening()||!(a.title("焕彰")||a.title("煥彰"))||!a.text("属性提升"))return null;
    if(!a.text("感闻技能")&&!a.text("感闻回顾")&&!a.text("焕彰试用"))return null;
    return a.exact("提升共鸣",987,656,110,24);
  }
  void openResonance()throws Exception{
    Point entry=resonance();
    if(entry==null)return;
    String signature=RoleLabel.at(r.v,r.v.leftX(335),r.v.middleY(106),273,48);
    check(!signature.isEmpty()&&(resonanceSkill.isEmpty()||signature.equals(resonanceSkill)),"未确认感闻技能名称");
    resonanceSkill=signature;
    r.progress(name+" · 查看共鸣属性阶段");
    r.sleep(350);r.watch();
    Point next=resonance();
    check(ScreenGeometry.close(entry,next,6)&&attributePage(),"提升共鸣入口变化");
    r.navigate(next);r.sleep(1230);r.watch();
    check(boundAwakening(),"共鸣窗口已切换");
  }
  void confirmedPhase()throws Exception{
    if(attributePage()){attributes();return;}
    check((a.title("焕彰")||a.title("煥彰"))&&(a.guest(name)||a.exact(name,285,103,95,21)!=null),"未确认焕彰器者");
    phase();
  }
  void phase()throws Exception{
    if(a.text("已提升至最高等级")||a.text("已提升至最高等")){level=6;return;}
    check(a.guest(name)&&(a.title("焕彰")||a.title("煥彰")),"未确认焕彰器者");
    int costY=a.text("进修为")?597:559;
    int[] cost=demands(costY);
    if(cost.length==0){
      List<Integer> xs=new ArrayList<>();
      for(int x:new int[]{906,1009,1113}){
        int[] pair=ratio(r.v.east.line(x,costY,91,29));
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
        for(int y=78;y<=101;y++)if(StockShelf.light(r.v.east.pixel(x,y))>235)n++;
        if(n>=4)bars++;
      }
      level=3+bars;check(level<=5,"未能核对属性提升阶段");
      first=new int[]{0,cost[0],cost[1],300000};
    }else throw new Exception("未读清焕彰阶段和所需材料");
    String coins=a.label(927,level<2?654:635,49,16);
    check(coins.matches("[1-9][0-9]{3,6}"),"未确认焕彰费用");
    first[3]=Integer.parseInt(coins);
  }
  boolean openAwakening(int delay)throws Exception{
    check(a.title("器者")&&a.guest(name),"未确认焕彰目标");
    long epoch=r.svc.focusEpoch;
    boolean opened=ViewEntry.open(r,"焕彰 · "+name,r.v.east.at(1064,507),delay,()->{
      if(!a.title("器者")||!a.guest(name))return null;
      return a.exact("焕彰",1064,535,50,26)!=null||a.exact("煥彰",1064,535,50,26)!=null?
          r.v.east.at(1064,507):null;
    },()->a.title("焕彰")||a.title("煥彰")||a.text("点击任意")||a.text("通过以上")||a.text("器者可通过"),false);
    awakeningOwner=opened&&r.svc.focusEpoch==epoch?epoch:-1;
    return opened;
  }
  void awaken()throws Exception{
    actor();
    for(int i=0;i<game.people.length();i++){
      JSONObject person=game.people.getJSONObject(i);
      if(name.equals(person.optString("name")))job=person.optString("profession");
    }
    check(Professions.JOBS.contains(job),"未确认器者职业");
    check(openAwakening(1020),"未能打开目标器者的焕彰页");
    if(a.text("点击任意")||a.text("通过以上")||a.text("器者可通过"))r.v.middle.click(a,1133,590,790);
    if(boundAwakening()&&a.text("感闻技能")&&a.text("属性提升"))resonanceSkill=RoleLabel.at(r.v,r.v.leftX(335),r.v.middleY(106),273,48);
    openResonance();
    confirmedPhase();
    Awakening.save(r,name,level);
  }
  void inspect()throws Exception{
    if(mode==0)hero();
    else if(mode==1)gear.find(true);
    else awaken();
  }
  Map<String,Integer> visibleBooks()throws Exception{
    Map<String,Integer> amounts=new LinkedHashMap<>();
    if(mode!=0||!a.title("器者升级")||!a.upgradeName(name)||a.books()!=0)return amounts;
    for(int i=0;i<5;i++){
      int x=779+106*i;
      String q=a.label(x,505,46,15);
      if(!q.matches("拥有[0-9]{1,6}"))q=r.v.east.line(x,505,96,26);
      if(q.matches("拥有[0-9]{1,6}"))amounts.put(GrowthPlan.BOOK[i],Integer.parseInt(q.substring(2)));
    }
    return amounts;
  }
  private Map<String,Integer> shownBalances()throws Exception{
    if(mode==0)return visibleBooks();
    if(mode==1&&equipName()){
      Map<String,Integer> paint=new LinkedHashMap<>();
      for(int i=0;i<5;i++){
        int x=new int[]{345,684,570,458,345}[i],y=i==0?285:171;
        String raw=r.v.west.line(x+13,y,86,25);
        if(!raw.matches("[0-9]{1,7}"))continue;
        for(Ocr.Word w:r.v.words(Runner.ALL))if(r.v.west.near(w,x+20,y,36,11)&&
            raw.equals(Vision.norm(w.text)))paint.put(GrowthPlan.PAINT[i],Integer.parseInt(raw));
      }
      return paint;
    }
    Map<String,Integer> result=new LinkedHashMap<>();
    if(mode!=3||first==null||level>=6||!(a.title("焕彰")||a.title("煥彰"))||!a.guest(name)&&!attributePage())return result;
    int y=level>=3&&attributePage()?579:level<2?597:559;
    List<Ocr.Word> fields=new ArrayList<>();
    for(Ocr.Word w:r.v.words(Runner.ALL))if(w.box.centerX()>r.v.rightX(785)&&
        Math.abs(w.box.centerY()-r.v.middleY(y))<17&&ratio(RoleLabel.key(w.text))!=null)fields.add(w);
    int offset=level>=3?1:0;
    if(fields.size()!=3-offset)return result;
    fields.sort(Comparator.comparingInt(w->w.box.centerX()));
    String[] material={"所遇之欣",job+"核定牌V",GrowthPlan.BOOK[4]};
    int previous=0;
    for(int i=0;i<fields.size();i++){
      int[] q=ratio(RoleLabel.key(fields.get(i).text));
      int x=fields.get(i).box.centerX();
      if(q[1]!=first[i+offset]||q[1]<=0||x-previous<60*r.v.unitX())return Collections.emptyMap();
      previous=x;
      result.put(material[i+offset],q[0]);
    }
    return result;
  }
  private Map<String,Integer> checkedBalances()throws Exception{
    Map<String,Integer> one=shownBalances();
    if(!one.isEmpty()){
      long epoch=r.svc.focusEpoch;
      r.sleep(310);r.watch();
      if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
      Map<String,Integer> two=shownBalances();
      if(one.equals(two)){
        r.log(GrowthProject.MODES[mode]+" · 两帧核对持有量 "+GrowthPlan.summary(two));
        return two;
      }
    }
    return Collections.emptyMap();
  }
  private void readStock(GrowthStock stock,Map<String,Integer> verified)throws Exception{
    for(String n:verified.keySet())if(stock.names.containsKey(GrowthStock.key(n)))stock.note(n,verified.get(n));
    stock.read();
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
    if(mode==0)GrowthData.importReport(this);
    GrowthBudget.save(r,"正在重新核算");
    r.stage("培养 · 先计算材料",name+" · 读取当前进度");
    inspect();
    if(level>stageGoal()||mode!=0&&level==stageGoal()){
      GrowthBudget.save(r,name+" 已达目标，无需消耗");
      return name+" 已达目标";
    }
    Map<String,Integer> firstStock=checkedBalances();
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
    GrowthStock stock=new GrowthStock(r,plan);readStock(stock,firstStock);
    plan.prepare(game.stages,market==null?null:market.book);
    r.log("培养 · 总需 "+GrowthPlan.summary(plan.need)+(plan.xp>0?" · 经验 "+plan.xp:""));
    Set<String> unknown=new LinkedHashSet<>(plan.uncertain);
    unknown.retainAll(plan.need.keySet());
    for(String material:plan.lack.keySet()){
      String box=GrowthPlan.boxFor(material);
      if(plan.lack.get(material)>0&&plan.uncertain.contains(box)){
        // An optional box is not a mandatory input. The requested material
        // still needs a confirmed count and an explicitly enabled farm.
        if(!plan.stock.containsKey(material)||plan.farm.isEmpty()||
            !r.p.optBoolean("growFarm"+GrowthPlan.group(material))||plan.blocked.containsKey(material))
          unknown.add(box);
        else r.log("培养 · 未确认"+box+"，不开包，按已允许的速通补齐"+material);
      }
    }
    if(!unknown.isEmpty()){
      String pause="库存待核对 "+String.join("、",unknown)+"，未开始消耗";
      plan.farm.clear();plan.boxes.clear();
      GrowthBudget.save(r,GrowthBudget.text(plan,liveCosts.toString(),pause));
      if(preview)return pause;
      throw new Exception(pause);
    }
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
      if(mode==3){int prior=level;inspect();check(level==prior,"补充期间焕彰进度变化");}
      readStock(new GrowthStock(r,audit),checkedBalances());audit.prepare(game.stages);
      check(Collections.disjoint(audit.uncertain,audit.need.keySet()),"补充后的材料仍待核对，未继续消耗");
      check(audit.farm.isEmpty()&&audit.boxes.isEmpty()&&audit.blocked.isEmpty()&&audit.craft.isEmpty(),"补充后库存仍不足，未继续消耗");
      plan=audit;
    }
    int expected=level;
    int[] planned=first;
    for(int step=0;step<26;step++){
      r.stage(GrowthProject.MODES[mode],name+" · 复核进度");
      if(mode==1)gear.find(true);
      else if(mode==3&&step>0)confirmedPhase();
      else if(mode!=0||step==0||!a.title("器者升级")||!a.guest(name))inspect();
      check(level==expected,"当前进度变化，请重新计算");
      if(done())return finish();
      int before=level;
      if(mode==3){
        advancePhase(before,planned);
        if(level<stageGoal())planned=awakenCost(level+1);
      }else if(level>=60&&precisionPending()){
        precision();continue;
      }else if(level==cap){
        MaterialLedger receipt=mode==1?gearBreak():exam();
        if(mode==1)r.home();inspect();check(level==before&&cap>before,"突破结果未确认");
        receipt.confirmed();
      }else increase(plan);
      expected=level;
      if(done())return finish();
    }
    throw new Exception("进度未达到目标，已停止");
  }
  private Point awakeSubmit()throws Exception{
    if(attributePage())return a.exact("升级",1121,658,67,21);
    Point p=a.exact("焕彰",1051,638,57,26);
    if(p==null)p=a.exact("煥彰",1051,638,57,26);
    if(p==null)p=a.exact("提升",1051,638,57,26);
    return p;
  }
  private void advancePhase(int before,int[] planned)throws Exception{
    long epoch=r.svc.focusEpoch;
    Map<String,Integer> change=new LinkedHashMap<>();
    String[] required={"所遇之欣",job+"核定牌V",GrowthPlan.BOOK[4],"冬谷币"};
    for(int i=0;i<required.length;i++)GrowthPlan.add(change,required[i],-planned[i]);
    Point prior=null;
    MaterialLedger receipt=null;
    for(int frame=0;frame<9;frame++){
      if(frame>0){r.sleep(320);r.watch();}
      if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
      confirmedPhase();
      check(level==before&&Arrays.equals(planned,first),"当前焕彰阶段或用量有变化，未继续消耗");
      Point submit=awakeSubmit();
      boolean stable=ScreenGeometry.close(prior,submit,6);
      prior=submit;
      if(!stable)continue;
      r.progress(name+" · 提交焕彰第 "+(before+1)+" 阶，核对结果");
      try{receipt=a.change(submit,"焕彰",change);break;}
      catch(FrameGuard.NotSent veto){
        prior=null;r.log("焕彰 · 手势未发出，重新核实阶段和用量");
      }
    }
    check(receipt!=null,"焕彰按钮仍在变化，未提交");
    boolean approved=false;
    Point last=null;
    for(int i=0;i<22;i++){
      r.sleep(i==0?1080:540);r.watch();
      if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
      SweepNotice dialog=SweepNotice.read(r);
      if(dialog!=null){
        check(dialog.awakening&&before==2&&!dialog.purchase,"非预期焕彰确认，未操作");
        if(approved)continue;
        if(!ScreenGeometry.close(last,dialog.proceed,5)){last=dialog.proceed;continue;}
        confirmedPhase();
        check(level==before&&Arrays.equals(planned,first)&&a.guest(name),"焕彰二次确认时目标或材料发生变化");
        r.progress(name+" · 确认开启感闻");
        try{r.submit(dialog.proceed);approved=true;}
        catch(FrameGuard.NotSent veto){last=null;}
        continue;
      }
      last=null;
      if(a.title("焕彰")||a.title("煥彰")){
        Point review=a.exact("关闭回顾",988,658,97,29);
        if(review!=null){
          r.progress(name+" · 收起感闻回顾，核对下一阶段");
          r.navigate(review);continue;
        }
      }
      if(a.text("点击任意")||a.text("点击空白处继续")){
        r.navigate(r.v.anchored(1139,555,640,360));continue;
      }
      if(before==2&&resonance()!=null){
        level=3;receipt.confirmed();Awakening.save(r,name,level);
        r.log("焕彰 · "+name+" · 感闻已开，进入共鸣属性页");
        if(stageGoal()>3)openResonance();
        return;
      }
      if(!(a.title("焕彰")||a.title("煥彰")))continue;
      if(before>=3&&resonance()!=null){openResonance();continue;}
      if(!attributePage()&&!a.guest(name)&&a.exact(name,285,103,95,21)==null)continue;
      try{confirmedPhase();}
      catch(DailyService.ScreenChanged wrong){throw wrong;}
      catch(Exception transition){r.svc.check(r.token);continue;}
      if(level==before)continue;
      check(level==before+1,"焕彰结果不明，不重复提交");
      receipt.confirmed();Awakening.save(r,name,level);
      r.log("焕彰 · "+name+" · "+Awakening.state(level));
      return;
    }
    throw new Exception("焕彰提交后未读到下一阶段，未重复提交");
  }
  MaterialLedger exam()throws Exception{
    Point jump=a.exact("突破等级上限",1078,667,120,25);
    check(jump!=null&&a.guest(name),"未找到突破等级上限");
    check(ViewEntry.open(r,"突破等级上限入口",jump,1290,()->a.title("器者升级")&&a.guest(name)?
        a.exact("突破等级上限",1078,667,120,25):null,()->a.title("器者考核"),false),"未进入考核");
    audit.locate(level);
    audit.verify(level);
    check(a.text(level+"级上限突破")&&a.text("解锁条件")&&!a.text("未解锁")&&!a.text("未达成"),"未确认考核条件");
    Point go=a.exact("考核",1106,606,72,25);
    check(go!=null,"未确认考核提交");
    MaterialLedger receipt=a.change(go,"器者考核",MaterialLedger.cost(GrowthProject.actorNode(d,name,level)));
    a.afterUpgrade(level==50||level==70);return receipt;
  }
  MaterialLedger gearBreak()throws Exception{
    Point b=r.first(new Rect(782,565,1260,712),"=突破","=等级突破","=突破等级上限");
    check(b!=null&&equipName(),"未确认武器突破");
    JSONObject row=d.getJSONObject("gear").getJSONObject(name).getJSONArray("steps").getJSONObject(Arrays.binarySearch(GrowthPlan.GEAR,level));
    MaterialLedger receipt=a.change(b,"武器突破",MaterialLedger.cost(row));
    if(a.text("突破材料")&&a.text(name)&&a.text("确认突破"))a.submit(a.exact("确认突破",800,607,285,55));
    return receipt;
  }
  boolean equipName()throws Exception{return gear.equip.sameGear(name);}
  boolean bookAdded(long epoch,int old)throws Exception{
    int stationary=0;
    for(int i=0;i<6;i++){
      if(i>0){r.sleep(260);r.watch();}
      if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
      if(!a.title("器者升级")||!a.upgradeName(name)){stationary=0;continue;}
      int shown=a.books();
      if(shown==old+1)return true;
      if(shown<0){stationary=0;continue;}
      check(shown==old,"升级材料数量意外改变，未提交");
      if(++stationary>=4)return false;
    }
    throw new Exception("升级物资数量未读稳，未提交");
  }
  void increase(GrowthPlan plan)throws Exception{
    boolean item=mode==1;
    int target=Math.min(goal,cap),rem=-progress;
    JSONArray cost=d.getJSONArray(item?"paint":"book");
    for(int l=level;l<target;l++)rem+=cost.getInt(l);
    String[] cards=item?GrowthPlan.PAINT:GrowthPlan.BOOK;
    Map<String,Integer> spent=new LinkedHashMap<>();
    int count=0,exp=0,blocked=0;
    long epoch=r.svc.focusEpoch;
    while(rem>0){
      int[] available=new int[5];
      for(int i=0;i<5;i++)available[i]=plan.stock.getOrDefault(cards[i],0);
      int choice=GrowthPlan.card(available,item?50:500,rem,target==cap?Integer.MAX_VALUE:cost.getInt(target));
      check(choice>=0&&count<1200,"单次可用经验材料不足");
      int x=item?new int[]{345,684,570,458,345}[choice]:779+106*choice;
      int y=item?(choice==0?244:132):446;
      if(item)check(equipName(),"升级选择页变化");
      else a.awaitBooks(name,count,epoch,false);
      r.progress(name+" · 选择"+cards[choice]+"第 "+(count+1)+" 份 · 目标 "+target+" 级");
      r.navigationDeferred=false;
      (item?r.v.west:r.v.east).click(a,x,y,365);
      if(r.navigationDeferred){
        check(++blocked<=4,"材料选择位置持续变化，未提交");
        continue;
      }
      if(!item&&!bookAdded(epoch,count)){
        check(++blocked<=3,"材料选择连续未生效，未提交");
        r.log("器者升级 · 仍为 "+count+" 本，重新核对同一张经验卡");
        continue;
      }
      blocked=0;count++;
      GrowthPlan.add(plan.stock,cards[choice],-1);
      GrowthPlan.add(spent,cards[choice],-1);
      exp+=(item?50:500)<<choice;
      rem-=(item?50:500)<<choice;
      if(item){
        String lv=gear.line(983,174,185,30);
        Matcher levels=Pattern.compile("lv\\.?([0-9]{1,2}).*?lv\\.?([0-9]{1,2})").matcher(lv);
        if(!levels.find())levels=Pattern.compile("lv\\.?([0-9]{1,2}).*?lv\\.?([0-9]{1,2})").matcher(r.v.east.line(971,174,184,32));
        if(levels.find(0)){
          int proposed=Integer.parseInt(levels.group(2));
          check(proposed<=target,"预览等级超过指定目标");
          if(proposed==target)rem=0;
        }
      }
    }
    Point confirm;
    if(!item){
      a.awaitBooks(name,count,epoch,false);
      check(shownLevel()==target,"升级预览与目标等级不符，未提交");
      confirm=a.exact("等级提升",1142,667,57,19);
      spent.put("冬谷币",-exp/2);
    }else{
      check(equipName(),"升级前装备已变化");
      int fee=exp*2;
      int stable=0;
      for(int i=0;i<5&&stable<2;i++){
        if(i>0){r.sleep(310);r.watch();}
        if(r.svc.focusEpoch!=epoch)throw new DailyService.ScreenChanged();
        stable=gear.preview(target,fee)?stable+1:0;
      }
      check(stable==2,"武器名称、目标等级或升级费用未确认，未提交");
      confirm=a.exact("升级",954,651,44,19);spent.put("冬谷币",-fee);
    }
    check(confirm!=null,"未确认升级按钮");
    r.progress(name+" · 确认升至 "+target+" 级");
    MaterialLedger receipt;
    for(int retry=0;;retry++){
      try{receipt=a.change(confirm,item?"武器升级":"器者升级",spent);break;}
      catch(FrameGuard.NotSent veto){
        if(retry>=3)throw veto;
        r.sleep(430);r.watch();
        if(r.svc.focusEpoch!=epoch)throw new DailyService.ScreenChanged();
        Point next;
        if(item){
          if(!gear.preview(target,exp*2))throw veto;
          next=a.exact("升级",954,651,44,19);
        }else{
          a.awaitBooks(name,count,epoch,false);
          next=a.exact("等级提升",1142,667,57,19);
          if(shownLevel()!=target)throw veto;
        }
        if(!ScreenGeometry.close(confirm,next,5))throw veto;
        confirm=next;
      }
    }
    a.afterUpgrade(!item&&level<60&&target>=60);
    if(item){
      r.sleep(670);r.watch();
      if(equipName()&&gear.actualLevel()==target){
        r.sleep(340);r.watch();
        if(equipName()&&gear.actualLevel()==target)level=target;
      }
      if(level!=target){r.home();inspect();}
    }else inspect();
    check(level==target,"未确认升级到 "+target+"，未重复提交");
    r.log((item?"武器":"器者")+"升级 · "+name+" · 已复核 "+level+" 级");
    receipt.confirmed();
  }
}
