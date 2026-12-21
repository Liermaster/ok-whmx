package cn.wuhua.daybook;

import android.graphics.*;
import android.util.Base64;
import java.util.*;
import org.json.*;

/** Only the explicit current-game control may start a week. Never reset or replay. */
final class WinterRun {
  final Runner r;
  final TrialScreen s;
  final JSONObject data,book;
  final boolean fight;
  final WinterIdentity identity;
  final WinterPlanner planner;
  final WinterRoster roster;
  final TargetLocator.Marks controls;
  final Set<String> activeLaws=new LinkedHashSet<>();
  final Set<String> used=new LinkedHashSet<>();
  final Set<String> spent=new HashSet<>();
  String group="",team="";
  int number;
  TrialFaces faces;
  static boolean mode(String m){return "winterAuto".equals(m)||"winterCurrent".equals(m)||"winterPreview".equals(m);}
  WinterRun(Runner r)throws Exception{
    this.r=r;
    data=r.store.asset("winter/plans.json");
    book=r.store.asset("winter/tactics.json");
    s=new TrialScreen(r.v,r.store,"winter/markers.json");
    JSONObject atlas=r.store.asset("winter/current.json");
    for(Iterator<String> it=atlas.keys();it.hasNext();){
      String k=it.next();s.refs.put(k,new TrialScreen.Marker(atlas.getJSONArray(k)));
    }
    identity=new WinterIdentity(s,r.store);
    planner=new WinterPlanner(book);
    roster=new WinterRoster(this);controls=new TargetLocator.Marks(s);
    fight="winterAuto".equals(r.p.optString("winterAction"))||"winterCurrent".equals(r.p.optString("winterAction"));
  }
  int error(String name){return s.refs.containsKey(name)?s.error(name,0,0):255;}
  boolean match(String name){return error(name)<=24;}
  void press(int x,int y,int px,int py)throws Exception{
    if(!fight)throw new Exception("仅检查，未点击");
    r.touch(r.v.anchored(x,y,px,py));r.sleep(740);
  }
  void tap(int x,int y)throws Exception{press(x,y,640,360);}
  interface Screen {boolean test()throws Exception;}
  void await(String what,int attempts,Screen ok)throws Exception{
    for(int i=0;i<attempts;i++){
      r.shot();
      if(match("yes")&&match("repeat")&&error("repeat")<error("short"))
        throw new Exception("关卡已通过，不重复挑战");
      if(ok.test())return;
      r.sleep(440);
    }
    throw new Exception("冬谷未确认"+what+"，请接管");
  }
  boolean onBoard(){return match("overview")&&match("book")&&match("title");}
  boolean lawsPage(){return match("law")&&match("enter")&&match("law.竞赛规则");}
  boolean prep(){return match("quick")&&match("prepare");}
  boolean list(){return s.alignRight("filter","tick")&&controls.offset("filter",24)!=null&&controls.offset("tick",24)!=null;}
  void control(String key,int x,int y,int px,int py)throws Exception{
    Point p=controls.at(key,x,y,px,py,24);
    if(!fight||p==null)throw new Exception("冬谷控件位置未确认，未点击");
    r.checkedTouch(p);r.sleep(740);
  }
  boolean won(){return match("won")&&match("result");}

  // A completed prefix, one raised Challenge card and locked suffix. Animations fail closed.
  int board(){
    if(!onBoard())return -1;
    int next=0;
    for(int j=0;j<4;j++){
      if(next==0&&s.error("medal",300*j,0)<=23)continue;
      if(next==0&&s.error("active",300*(j-1),0)<=22&&s.error("challenge",300*(j-1),0)<=24)next=j+1;
      else if(next==0||s.error("lock",300*(j-2),0)>24)return -1;
    }
    return next;
  }
  boolean prize(){
    if(error("rewardTitle")>14||error("rewardStrip")>15)return false;
    int glow=0;
    for(int y=120;y<600;y+=10)for(int x=130;x<980;x+=10){
      int c=s.color(x,y);
      if(Color.green(c)>105&&Color.green(c)>Color.red(c)+40)glow++;
    }
    return glow>=38;
  }
  int resume(int previous)throws Exception{
    roster.checkWeek();
    int last=-1;
    int dismissed=0;
    for(int i=0;i<45;i++){
      r.shot();
      if(previous!=0&&dismissed<2&&prize()){
        r.sleep(670);r.shot();
        if(prize()){press(1120,555,1280,720);dismissed++;}
        last=-1;continue;
      }
      int n=board();
      if(n>=0&&n==last){
        if(previous==0||(previous==-1&&(n==0||n>1))||n==(previous==4?0:previous+1))return n;
        if(n!=previous)break;
      }
      last=n;r.sleep(470);
    }
    throw new Exception("冬谷总览或进度未确认，未重打");
  }

  // All positions below are card columns, not a remembered order for the week.
  static final String[] FAST={"先锋锐气","安全备战","舍己之盾","重伤难愈","不堪重负",
      "势单力薄","精密防护","困守险地","战意凛然"};
  static List<String> bestPair(List<String> options){
    List<String> picks=new ArrayList<>();
    for(String name:FAST){
      if(Collections.frequency(options,name)==1)picks.add(name);
      if(picks.size()==2)return picks;
    }
    // With this exact set both alternatives cost mobility or cap burst damage.
    // Pick by verified names; this week's card order can change.
    if(options.size()==4&&options.containsAll(Arrays.asList("战术调整·二","孤立无援","强韧身躯","能量过剩")))
      return Arrays.asList("战术调整·二","孤立无援");
    return Collections.emptyList();
  }
  int occupied(){
    int n=0;
    for(int i=0;i<6;i++){
      int d=s.error("freeSlot",110*(i%2),110*(i/2-2));
      if(d>=43){if(n!=i)return -1;n++;}
      else if(d>17)return -1;
    }
    return n>=2&&n<=5&&match("count"+n)?n:-1;
  }
  int fixed(){
    if(!lawsPage()||!match("selected.竞赛规则")||s.error("fixedSeal",110,0)>25)return -1;
    int seal=s.error("fixedSeal",0,110);
    return seal<44?3:seal>51?2:-1;
  }
  String lawAt(int j)throws Exception{
    int x=171+209*j;
    int min=255,next=255;String name="";
    for(String k:s.refs.keySet()){
      TrialScreen.Marker m=s.refs.get(k);
      if(!k.startsWith("law.")||m.y[0]<400)continue;
      int d=s.error(k,x+5-m.x[0],0);
      if(d<min){next=min;min=d;name=k.substring(4);}else next=Math.min(next,d);
    }
    if(min<=23&&min+5<next)return name;
    Rect roi=r.v.anchored(new Rect(x-5,490,x+165,529),640,360);
    for(Ocr.Word word:r.v.words(roi)){
      for(String safe:FAST)if(word.text.trim().equals(safe))return safe;
    }
    return "";
  }
  List<String> options()throws Exception{
    List<String> options=new ArrayList<>();
    for(int j=0;j<4;j++)options.add(lawAt(j));
    return options;
  }
  // Check the side tray, not just the similar 3/6, 4/6 and 5/6 counters.
  boolean selected(String name,int slot,int col)throws Exception{
    int x=1020+110*(slot%2),y=108+110*(slot/2);
    String k="selected."+name;
    TrialScreen.Marker m=s.refs.get(k);
    if(m!=null)return s.error(k,x+3-m.x[0],y+4-m.y[0])<=24;
    Rect roi=r.v.anchored(new Rect(x-6,y+52,x+103,y+99),640,360);
    if(col<0)return false;
    if(r.exact(name,roi)!=null)return true;
    if(!name.equals("战术调整·二")&&!name.equals("孤立无援"))return false;
    // Align the miniature in the chosen slot against the four live cards.
    int score=999,other=999;
    for(int j=0;j<4;j++){
      int e=miniError(j,x,y);
      if(j==col)score=e;else other=Math.min(other,e);
    }
    return score<=44&&score+10<other;
  }
  int miniError(int col,int x,int y){
    int best=255;
    for(int dx=-4;dx<=4;dx+=2)for(int dy=-4;dy<=6;dy+=2){
      int diff=0;
      for(int u=1;u<10;u++)for(int v=2;v<9;v++){
        int source=s.color(162+209*col+17*u,362+16*v);
        int copy=s.color(x+dx+9*u,y+dy+9*v);
        diff+=Math.abs(Color.red(source)-Color.red(copy))+Math.abs(Color.green(source)-Color.green(copy))
            +Math.abs(Color.blue(source)-Color.blue(copy));
      }
      best=Math.min(best,diff/(9*7*3));
    }
    return best;
  }
  boolean verify(int base,List<String> chosen,List<String> opts)throws Exception{
    if(fixed()!=base||occupied()!=base+chosen.size())return false;
    for(int j=0;j<chosen.size();j++){
      String k=chosen.get(j);
      if(!selected(k,base+j,opts.indexOf(k)))return false;
    }
    return true;
  }
  void configure()throws Exception{
    roster.checkWeek();
    if(board()!=number)throw new Exception("当前关卡变化，未点选");
    tap(531+300*(number-2),549);
    await("固定律法",13,()->fixed()>0&&occupied()>=fixed());
    int base=fixed();
    activeLaws.clear();
    for(int slot=1;slot<base;slot++){
      int best=255,next=255;String label="";
      for(String name:new String[]{"羁绊之盾","连击增益","全盛状态","绝地反击","碎盾回收"}){
        TrialScreen.Marker mark=s.refs.get("selected."+name);
        if(mark==null)continue;
        int e=s.error("selected."+name,1023+110*(slot%2)-mark.x[0],112+110*(slot/2)-mark.y[0]);
        if(e<best){next=best;best=e;label=name;}else next=Math.min(next,e);
      }
      if(best<21&&best+4<next)activeLaws.add(label);
    }
    List<String> opts=number==4?options():Collections.emptyList();
    List<String> picks=number==4?bestPair(opts):Collections.emptyList();
    if(number==4&&(picks.size()!=2||opts.contains("")))throw new Exception("没有两条可核对的速通律法，保留在律法页");
    int extra=occupied()-base;
    if(extra<0||extra>picks.size())throw new Exception("已有其他扩充律法，未清空");
    List<String> chosen=new ArrayList<>();
    for(int i=0;i<extra;i++){
      for(String k:picks)if(!chosen.contains(k)&&selected(k,base+i,opts.indexOf(k))){chosen.add(k);break;}
      if(chosen.size()!=i+1)throw new Exception("已选扩充律法与速通方案不同");
    }
    for(String k:picks){
      if(chosen.contains(k))continue;
      int col=opts.indexOf(k);
      if(!verify(base,chosen,opts)||!options().equals(opts))throw new Exception("律法卡片发生变化");
      r.progress("第四关 · 选择"+k);
      tap(244+209*col,448);chosen.add(k);
      await("已勾选"+k,6,()->verify(base,chosen,opts));
    }
    r.log("冬谷第 "+number+" 关 · "+(chosen.isEmpty()?"不加扩充律法":String.join("、",chosen)));
    r.sleep(330);r.shot();
    if(!verify(base,chosen,opts))throw new Exception("律法数量或内容未确认");
    activeLaws.addAll(chosen);
    press(1156,655,1280,720);
    await("战前准备",24,this::prep);
  }

  static final String[] GROUPS={"C04","C02","C03","X07","X02","X05"};
  static final String[] MAPS={"left","ring","right","X07","X02","X05"};
  String enemy()throws Exception{
    if(!prep())return "";
    String found="";
    for(int i=0;i<MAPS.length;i++){
      boolean ok=true;
      for(int j=0;j<3;j++)if(error(MAPS[i]+"enemy"+j)>22)ok=false;
      if(ok){if(!found.isEmpty())return "";found=GROUPS[i];}
    }
    if(!found.isEmpty())return found;
    if(faces==null){
      faces=new TrialFaces(r.store,s,new String[0]);
      JSONObject lib=r.store.asset("tea-portraits.json");
      for(String name:faces.samples.keySet()){
        JSONArray a=lib.optJSONArray(name);
        if(a!=null)for(int j=0;j<a.length();j++)faces.samples.get(name).add(Base64.decode(a.getString(j),Base64.DEFAULT));
      }
    }
    Set<String> seen=new HashSet<>();
    for(int j=0;j<3;j++){
      Point center=new Point(1081+j*69+Math.round(640/r.v.unitX()-640-r.v.rightMargin()/r.v.unitX()),468);
      List<byte[]> probes=new ArrayList<>();
      for(int dx=-4;dx<=4;dx+=2)for(int dy=-4;dy<=4;dy+=2)
        for(float z=.46f;z<1;z+=.05f)probes.add(faces.face(center.x+dx,center.y+dy,z));
      String name=faces.identify(probes);
      if(name==null||!seen.add(name))return "";
    }
    String group=resolve(seen);
    return group.isEmpty()?planner.visibleGroup(seen):group;
  }
  String resolve(Set<String> seen)throws Exception{
    if(seen.size()<3)return "";
    String found="";JSONObject all=book.getJSONObject("enemies");
    for(Iterator<String> it=all.keys();it.hasNext();){
      String key=it.next();JSONArray names=all.getJSONArray(key);
      int n=0;for(int j=0;j<names.length();j++)if(seen.contains(names.getString(j)))n++;
      if(n==seen.size()){
        if(!found.isEmpty())return "";
        found=key;
      }
    }
    return found;
  }
  // Old recordings have the law tablet in slot zero. Keep them readable for
  // existing battles, but build all new dual teams in Pompeii-first order.
  boolean pompeiiFirst;
  JSONArray members(String t,boolean reverse)throws Exception{
    JSONArray raw=book.getJSONObject("teams").getJSONArray(t);
    if(!t.equals("E")||!reverse)return raw;
    return new JSONArray().put(raw.getString(1)).put(raw.getString(0));
  }
  String lineup(String t)throws Exception{return GameData.join(members(t,!t.equals(team)||pompeiiFirst),"、");}
  String rank(String g){
    String first=r.p.optString("winterFirst");
    if(number==1&&"winterAuto".equals(r.p.optString("winterAction"))&&first.matches("[A-F]"))
      return used.contains(first)||spent.contains(first)?"":first;
    return planner.order(g,used,spent,number,activeLaws);
  }
  String choice(String g){
    String candidates=rank(g);
    return candidates.isEmpty()?"":candidates.substring(0,1);
  }
  boolean empty(int from){
    for(int i=from;i<6;i++)if(!match("empty"+i))return false;
    return true;
  }
  boolean ready(String t)throws Exception{
    if(!prep()||t.isEmpty())return false;
    if(!"E".equals(t))return matchesOrder(t,false);
    if(matchesOrder(t,true)){pompeiiFirst=true;return true;}
    if(matchesOrder(t,false)){pompeiiFirst=false;return true;}
    return false;
  }
  private boolean matchesOrder(String t,boolean reverse)throws Exception{
    JSONArray names=members(t,reverse);
    if(!empty(names.length()))return false;
    for(int i=0;i<names.length();i++){
      int slot=reverse?1-i:i;
      String k=t.equals("E")?"righthero"+slot:t.equals("F")?"lefthero"+i:"hero."+names.getString(i);
      String hero=names.getString(i);
      int score=reverse?s.error(k,(i-slot)*155,0):error(k);
      if(score>26&&!(t.equals("D")&&match("ringhero0"))&&!match("other."+hero)&&
          !RoleLabel.key(hero).equals(RoleLabel.at(r.v,s.pos(98+i*155,482).x,s.pos(98,482).y,145,30))&&
          r.exact(hero,r.v.anchored(new Rect(17+i*155,454,166+i*155,508),640,360))==null)return false;
    }
    return true;
  }
  boolean available(int x,int row){
    return WinterRoster.selectable(roster.count(x,row));
  }
  // Card position varies with entry counts. Never pick a dimmed/zero-count card.
  Point locate(String hero)throws Exception{
    String key="card."+hero;
    TrialScreen.Marker m=s.refs.get(key);
    if(m==null){
      for(Ocr.Word w:r.v.words(r.v.anchored(new Rect(458,268,1278,660),640,360))){
        if(!w.text.trim().equals(hero))continue;
        int x=640+Math.round((w.box.centerX()-640)/r.v.unitX());
        int row=w.box.centerY()<360?153:460;
        if(x>=517&&x<=1222&&available(x,row))return s.pos(x,row);
      }
      return null;
    }
    TrialScreen.Marker alt=s.refs.get("skin."+hero);
    JSONArray looks=identity.skins.optJSONArray(hero);
    int best=25,next=255,x0=0,y0=0;
    for(int y:new int[]{153,460})for(int x=513;x<=1220;x+=5){
      int e=s.error(key,x-(m.x[0]+50),y-(m.y[0]+65));
      if(alt!=null)e=Math.min(e,s.error("skin."+hero,x-(alt.x[0]+50),y-(alt.y[0]+65)));
      if(looks!=null&&e>=20)for(int j=0;j<looks.length();j++){
        e=Math.min(e,s.error(looks.getString(j),x-546,y-153));
      }
      if(e<best){
        if(Math.abs(x-x0)>60||y!=y0)next=Math.min(best,next);
        best=e;x0=x;y0=y;
      }else if(Math.abs(x-x0)>60||y!=y0)next=Math.min(e,next);
    }
    if(best<25&&(next>=25||next>best+4)&&available(x0,y0)&&!outlined(x0,y0))return s.pos(x0,y0);
    return null;
  }
  boolean outlined(int x,int y){
    int height=0;
    for(int row=y-77;row<y+175;row+=6){
      int hits=0;
      for(int side:new int[]{-1,1}){
        for(int dx=58;dx<=70;dx+=2){
          int c=s.color(x+dx*side,row);
          if(Color.green(c)>168&&Color.blue(c)>171&&Color.green(c)-Color.red(c)>28&&
              Color.blue(c)-Color.red(c)>28){hits++;break;}
        }
      }
      if(hits==2)height++;
    }
    return height>=24;
  }
  Point named(String hero)throws Exception{
    for(int y:new int[]{153,460}){
      Rect line=r.v.anchored(new Rect(460,y+156,1279,y+204),640,360);
      Point p=null;
      for(Ocr.Word word:r.v.words(line)){
        if(!RoleLabel.key(hero).equals(RoleLabel.key(word.text)))continue;
        if(p!=null)return null;
        p=new Point(word.box.centerX(),word.box.centerY());
      }
      if(p==null)continue;
      int x=640+Math.round((p.x-640)/r.v.unitX());
      if(x>=516&&x<=1221&&available(x,y)&&!outlined(x,y))return s.pos(x,y);
    }
    return null;
  }
  boolean chosen(String hero,int count,Point p)throws Exception{
    if(!list())return false;
    boolean outline=outlined(640+Math.round((p.x-640)/r.v.unitX()),p.y<360?153:460);
    // The list can snap horizontally on selection. Look for the new frame
    // in the same row, then verify both the detail panel and total count.
    if(!outline)for(int x=515;x<=1220;x+=6)if(outlined(x,p.y<360?153:460)){outline=true;break;}
    if(!outline)return false;
    boolean named=identity.selected(hero);
    if(!named){
      int width=hero.length()*27+11;
      named=RoleLabel.key(hero).equals(RoleLabel.line(r.v,r.v.anchored(new Rect(73,253,73+width,287),640,360)));
    }
    if(!named)return false;
    int best=error("pick"+count),other=255;
    for(int i=0;i<=3;i++)if(i!=count)other=Math.min(other,error("pick"+i));
    if(best<22&&best+3<=other)return true;
    Rect tray=r.v.anchored(new Rect(565,664,639,713),640,360);
    for(Ocr.Word word:r.v.words(tray))if(word.text.replace(" ","").equals(count+"/6"))return true;
    return false;
  }
  int[] cardStrip(){
    int[] sample=new int[16*8];int j=0;
    for(int x=504;x<1240;x+=46)for(int y=90;y<650;y+=70)sample[j++]=s.color(x,y);
    return sample;
  }
  static boolean stationary(int[] a,int[] b){
    if(a==null||b==null)return false;
    int delta=0;
    for(int i=0;i<a.length;i++)delta+=Math.abs(Color.red(a[i])-Color.red(b[i]))+
        Math.abs(Color.green(a[i])-Color.green(b[i]))+Math.abs(Color.blue(a[i])-Color.blue(b[i]));
    return delta<7*3*a.length;
  }
  void settle()throws Exception{
    int[] prev=null;
    long until=r.elapsed()+12000,layout=r.v.layoutVersion,epoch=r.svc.focusEpoch;
    for(int j=0;j<35&&r.elapsed()<until;j++){
      r.shot();
      if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
      if(layout!=r.v.layoutVersion){layout=r.v.layoutVersion;prev=null;}
      if(list()){
        int[] row=cardStrip();
        if(stationary(prev,row))return;
        prev=row;
      }else prev=null;
      if(j==9)r.progress("名单还在滚动，等待相邻两帧位置一致");
      r.sleep(j<8?210:310);
    }
    throw new Exception(prev==null?"未核对器者列表的筛选和确定按钮":"器者列表未稳定，未选人");
  }
  void checkSpent()throws Exception{
    if(!list())return;
    roster.readVisible();
    for(int y:new int[]{153,460})for(int x=515;x<=1220;x+=4){
      if(s.error("zeroBadge",x-906,y-153)>10)continue;
      int best=x;
      for(int k=x+1;k<=Math.min(1220,x+9);k++)
        if(s.error("zeroBadge",k-906,y-153)<s.error("zeroBadge",best-906,y-153))best=k;
      String hero=identity.exhaustedName(best,y);
      roster.record(hero,WinterRoster.Status.ZERO);
      if(!hero.isEmpty()){
        for(String code:new String[]{"A","B","C","D","E","F"}){
          JSONArray members=book.getJSONObject("teams").getJSONArray(code);
          for(int j=0;j<members.length();j++)if(members.getString(j).equals(hero))spent.add(code);
        }
      }
      x+=40;
    }
    for(String code:new String[]{"B","C","D"}){
      String ref="spent."+code;
      TrialScreen.Marker m=s.refs.get(ref);
      if(m==null||used.contains(code)||spent.contains(code))continue;
      for(int y:new int[]{153,460})for(int x=515;x<=1220;x+=5){
        if(s.error("zeroBadge",x-906,y-153)>9)continue;
        TrialScreen.Marker alt=s.refs.get("spent.Alt"+code);
        if(s.error(ref,x-m.x[0]-57,y-m.y[0]-80)<=6||
            alt!=null&&s.error("spent.Alt"+code,x-alt.x[0]-57,y-alt.y[0]-80)<=6){
          spent.add(code);break;
        }
      }
    }
  }
  // Exhausted cards are grouped at the far end. Check that edge on a
  // resumed week, before choosing or logging the first team. The result
  // is intentionally scoped to this running game, never to a phone profile.
  boolean countsChecked;
  void readPriorEntries()throws Exception{
    if(countsChecked||number<=1||used.size()>=number-1||!empty(0))return;
    if(!fresh()||!group.equals(enemy()))throw new Exception("关卡变化，未查询出场次数");
    r.progress("查验此前关卡用过的器者");
    control("quick",864,654,640,720);
    int[] previous=null;int still=0;
    for(int i=0;i<17;i++){
      settle();
      int[] row=cardStrip();
      roster.readVisible();
      still=stationary(previous,row)?still+1:0;
      if(still>=2){
        checkSpent();
        r.sleep(210);r.shot();
        if(!list()||!stationary(row,cardStrip()))throw new Exception("出场次数仍在变化");
        checkSpent();
        countsChecked=true;
        break;
      }
      previous=row;
      Point from=s.pos(1175,310),to=s.pos(504,310);
      r.listDrag(this::winterList,from.x,from.y,to.x,to.y,196);r.sleep(560);
    }
    if(!countsChecked)throw new Exception("未确认器者列表末端，未开始编队");
    r.shot();
    if(!list()||!match("listCancel"))throw new Exception("未确认返回战前页的按钮");
    control("listCancel",1042,689,1280,720);
    await("已核对次数的战前页",14,()->fresh()&&empty(0)&&group.equals(enemy()));
    List<String> unavailable=new ArrayList<>();
    for(String t:spent)unavailable.add(lineup(t));
    r.log("冬谷 · 本次查验 · "+roster.report());
    r.log(unavailable.isEmpty()?"冬谷 · 已检查剩余出场次数，选人时再核对可用标记":
        "冬谷 · 有成员剩余 0 次，排除队伍 "+String.join(" / ",unavailable));
  }
  boolean pick(String hero,int count)throws Exception{
    int[] last=null;
    int still=0;
    // After choosing Pompeii the other member is often to the left.
    // Other rosters can also scroll past the next target; scan both sides.
    boolean reverse=count==2&&"汉谟拉比法典".equals(hero);
    boolean turned=false;
    for(int page=0;page<50;page++){
      settle();
      Point found=locate(hero);
      boolean byName=found==null;
      final Point p=byName?named(hero):found;
      if(p!=null){
        r.sleep(160);r.shot();
        Point now=list()?(byName?named(hero):locate(hero)):null;
        if(now==null||Math.abs(p.x-now.x)>7||p.y!=now.y)continue;
        r.touch(now);r.sleep(830);
        await("选中 "+hero,6,()->chosen(hero,count,now));
        return true;
      }
      int[] row=cardStrip();
      still=stationary(last,row)?still+1:0;
      if(still>=2){
        checkSpent();
        if(turned)return false;
        turned=true;reverse=!reverse;still=0;
        r.log("冬谷 · 名单已到边缘，反向查找 "+hero);
      }
      last=row;
      if(page<49){
        r.shot();if(!list()||!stationary(row,cardStrip()))continue;
        Point from=s.pos(reverse?655:1070,310),to=s.pos(reverse?985:740,310);
        r.listDrag(this::winterList,from.x,from.y,to.x,to.y,770);r.sleep(820);
      }
    }
    return false;
  }
  String form()throws Exception{
    if(!prep())throw new Exception("请从冬谷总览开始");
    boolean existing=!empty(0);
    if(number==1&&r.p.optString("winterFirst").matches("[A-F]"))
      r.log("冬谷 · 本次仅第 1 关指定 "+lineup(r.p.optString("winterFirst")));
    roster.restore(number);
    if(!existing)readPriorEntries();
    else r.log("冬谷 · 逐人查验现有阵容的首次参赛标记");
    r.log("冬谷 · "+group+" 候选 "+rank(group)+" · 已出场 "+used+" · 无次数 "+spent);
    for(char c:rank(group).toCharArray()){
      String t=""+c;
      if(used.contains(t)||spent.contains(t))continue;
      if(existing){
        if(!ready(t))continue;
        if(!roster.firstTeam(t))throw new Exception("现有编队有已参赛或次数不明的成员，请核对，未开战");
        return t;
      }
      if(!prep()||!empty(0)||!group.equals(enemy()))throw new Exception("战前页发生变化");
      JSONArray names=members(t,true);
      r.log("冬谷 · 核对可用次数 · "+GameData.join(names,"、"));
      control("quick",864,654,640,720);
      boolean ok=true;
      for(int i=0;i<names.length();i++){
        String hero=names.getString(i);
        r.progress("选择 "+hero+" · "+(i+1)+"/"+names.length());
        if(!pick(hero,i+1)){ok=false;break;}
      }
      if(!list())throw new Exception("未确认器者选择页");
      if(!ok){
        control("listCancel",1042,689,1280,720);
        await("取消本次编队",8,()->prep()&&empty(0));
        continue;
      }
      control("tick",1188,689,1280,720);
      await("上阵顺序和人数",10,()->ready(t)&&(!t.equals("E")||pompeiiFirst));
      return t;
    }
    throw new Exception(existing?"现有阵容不符，保留原编队":"没有可用队伍，未开始战斗");
  }
  boolean fresh(){
    return prep()&&error("unused")<=9&&error("unused")+4<error("passed");
  }
  Point beginButton(){
    Point a=controls.at("winterBegin",1112,654,1280,720,13);
    Point b=controls.at("winterBeginAlt",1112,654,1280,720,13);
    if(a!=null&&b!=null&&!ScreenGeometry.close(a,b,6))return null;
    return a==null?b:a;
  }
  void battle()throws Exception{
    await("未通关标记与敌阵",12,()->fresh()&&!enemy().isEmpty());
    group=enemy();
    r.sleep(380);r.shot();
    if(!fresh()||!group.equals(enemy()))throw new Exception("敌阵未稳定，未编队");
    if(group.startsWith("现场["))r.log("冬谷 · 两帧核对敌方 "+group+"，按当前战局选队");
    team=form();
    WinterBattle b=new WinterBattle(this);
    r.log("冬谷 · "+group+" · "+lineup(team)+" · "+b.evidence());
    r.log(b.swapped?"冬谷 · 庞贝先选，按实际行动人出手，法典职业技能核对覆盖后确认":book.getJSONObject("notes").optString(group+team,"按当前可操作的技能尝试"));
    r.sleep(330);r.shot();
    if(!fresh()||!group.equals(enemy())||!roster.firstTeam(team))
      throw new Exception("关卡、阵容或首次参赛标记未确认，未开战");
    Point first=beginButton();
    long layout=r.v.layoutVersion;
    r.sleep(240);r.shot();
    Point begin=beginButton();
    if(layout!=r.v.layoutVersion||!ScreenGeometry.close(first,begin,5)||!group.equals(enemy())||!roster.firstTeam(team))throw new Exception("出场状态变化，未开战");
    r.log("冬谷 · 已逐人核对首次参赛 · "+lineup(team));
    identity.remember(members(team,pompeiiFirst));
    roster.checkWeek();
    r.checkedTouch(begin);r.sleep(740);
    await("人数提示或布阵",48,()->match("begin")||match("short")&&match("yes")&&error("short")+7<error("repeat"));
    if(!match("begin"))control("yes",770,429,640,360);
    finishBattle(b);
  }
  void finishBattle(WinterBattle b)throws Exception{
    b.deploy();
    b.play();
    settleWin();
  }
  void settleWin()throws Exception{
    used.add(team);if(number>0)roster.won(number,team);
    roster.checkWeek();
    r.log((number==0?"冬谷接续":"冬谷第 "+number+" 关")+" · 已确认胜利");
    // The red button fades in before the result starts accepting touch.
    r.sleep(900);r.shot();
    for(int tries=0;tries<2&&won();tries++){
      tap(974,655);r.sleep(1150);r.shot();
    }
    if(won())throw new Exception("胜利已核对，结算页未关闭，请手动返回总览");
  }
  String preview()throws Exception{
    await("总览、律法、战前或器者名单",10,()->board()>=0||lawsPage()||prep()||winterList());
    if(winterList()){
      int[] first=cardStrip();r.sleep(300);r.shot();
      if(!winterList()||!stationary(first,cardStrip()))return "名单仍在移动，未采信";
      checkSpent();
      String visible=roster.report();
      r.log("冬谷 · 当前可见名单 · "+visible);return visible;
    }
    if(board()>=0)return board()==0?"本周四关已通过":"下一关为第 "+board()+" 关，未点击";
    if(lawsPage()){
      List<String> opts=options();
      if(opts.contains(""))return "前三关不加，第四关须核实四张卡片。未点击";
      List<String> pair=bestPair(opts);
      return pair.size()==2?"仅第四关建议 "+String.join("、",pair):"缺少两条可核对的速通律法";
    }
    group=enemy();
    if(group.isEmpty())return "未确认唯一敌阵，未点击";
    if(!empty(0)){
      for(String code:new String[]{"A","B","C","D","E","F"})if(ready(code))
        return group+" · "+lineup(code)+(roster.firstTeam(code)?" · 已核对首次参赛":" · 有已用或未知成员，不能自动开战");
      return "现有编队无法核实，未点击";
    }
    team=choice(group);
    return group+" · "+lineup(team)+" · "+new WinterBattle(this).evidence()+"，尚未查看名单，仅供参考";
  }
  // Never start a second stage from this entry point. A live battle can
  // only be resumed at a positively identified opening with no prior move.
  String currentOnly()throws Exception{
    r.stage("冬谷 · 只打当前关","核对本关或现有开局");
    r.shot();
    WinterEntry entry=new WinterEntry(this);
    if(won())throw new Exception("已在结算页，未进入下一关");
    entry.navigate();
    if(entry.rewardPanel())return "竞赛奖励"+entry.claim();
    if(winterList()){
      recoverPicker();
      await("从编队返回本周总览",16,()->board()>=0);
    }
    if(onBoard()){
      number=resume(0);
      if(number==0)return "本周已通关，未重复挑战"+entry.claim();
      r.stage("冬谷 · 仅第 "+number+" 关",number==4?"核对两条速通律法":"不加扩充律法");
      configure();battle();
      resume(number);
      return "第 "+number+" 关已通过，已停止连打"+(number==4?entry.claim():"");
    }
    if(!match("wait")||match("begin"))throw new Exception("仅接续已开战并能核对的回合，未点击布阵");
    continueBattle();
    return "本场已胜利，停在结算页";
  }

  // Match a supported live state twice. Do not open another stage in current-only mode.
  void continueBattle()throws Exception{
    long version=r.v.layoutVersion,epoch=r.svc.focusEpoch;
    if(match("begin")){
      group="现场[毛公鼎、贾湖骨笛、鹿角立鹤]";team="C";
      WinterBattle first=new WinterBattle(this);
      if(first.dingDeployment()){
        r.sleep(410);r.shot();
        if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!first.dingDeployment())
          throw new Exception("赤壁赋页布阵或敌方站位已变化，未开战");
        r.stage("冬谷竞赛 · 接续布阵","赤壁赋页 · 优先毛公鼎");
        r.log("冬谷 · 已确认赤壁赋页初始布阵和毛公鼎站位");
        first.deploy();first.play();return;
      }
      WinterBattle candidate=null;
      for(String key:new String[]{"X06D","X07B","X02C","X05E"}){
        group=key.substring(0,3);team=key.substring(3);
        WinterBattle b=new WinterBattle(this);
        if(!b.restartable())continue;
        if(candidate!=null)throw new Exception("冬谷布阵匹配不唯一，未开战");
        candidate=b;
      }
      if(candidate==null)throw new Exception("布阵未匹配，请从冬谷总览开始");
      group=candidate.key.substring(0,3);team=candidate.team;
      r.sleep(450);r.shot();
      if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!match("begin")||!candidate.restartable())
        throw new Exception("布阵已变化，未开战");
      r.stage("冬谷竞赛 · 接续本场","已核对敌阵和"+lineup(team));
      candidate.deploy();candidate.play();return;
    }
    if(WinterBlink.active(this)){
      group="C06";team="A";
      WinterBattle jump=new WinterBattle(this);
      r.sleep(310);r.shot();
      if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!WinterBlink.active(this))
        throw new Exception("传送画面变化，未点击");
      jump.pending=jump.armed="技";jump.lastActor="A";jump.moved=true;
      r.log("冬谷 · 已确认李小孩项链传送画面");
      jump.play();return;
    }
    if(match("target")){
      group="C07";team="B";
      WinterBattle sun=new WinterBattle(this);
      if(sun.sunTarget()){
        r.sleep(270);r.shot();
        if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!sun.sunTarget())
          throw new Exception("向日葵技能目标不稳定，未点击");
        sun.moved=true;sun.movedTo=new Point(835,224);sun.lastActor="B";sun.pending=sun.armed="绝";
        r.log("冬谷 · 重新核对向日葵血条，接续当前技能");
        sun.play();return;
      }
      group="现场[毛公鼎、贾湖骨笛、鹿角立鹤]";team="C";
      WinterBattle b=new WinterBattle(this);
      boolean first=b.firstTarget();
      if(!first&&!b.duoTarget())throw new Exception("未核对接续技能与残敌，未触碰目标");
      WinterTurn turn=WinterTurn.read(b);
      r.sleep(420);r.shot();
      if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!(first?b.firstTarget():b.duoTarget())
          ||!turn.agrees(WinterTurn.read(b)))throw new Exception("接续技能时目标变化，未点击");
      b.changed=!first;b.casts=first?1:4;b.pending=b.armed="绝";b.lastActor="C";
      r.log(first?"冬谷 · 已确认赤壁赋页的绝技目标毛公鼎":"冬谷 · 已确认赤壁赋页补刀目标，接续当前预览");
      b.play();return;
    }
    if(match("wait")){
      if(error("a3pom-actor")<=19){
        group="C03";team="E";pompeiiFirst=true;
        WinterBattle duo=new WinterBattle(this);
        if(duo.duoTurn()){
          r.sleep(300);r.shot();
          if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!duo.duoTurn())
            throw new Exception("庞贝行动位置变化，未操作");
          duo.casts=2;
          r.log("冬谷 · 核对双方站位，接续庞贝当前回合");
          duo.play();return;
        }
        pompeiiFirst=false;
      }
      if(match("skill.law")&&"law".equals(identity.active())){
        group="C03";team="E";pompeiiFirst=true;
        WinterBattle duo=new WinterBattle(this);
        duo.afterCancelledLaw();
        if(duo.duoMiss()){
          r.sleep(285);r.shot();
          if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!duo.duoMiss())
            throw new Exception("法典移动后站位变化，未点击");
          r.log("冬谷 · 已核对庞贝和法典位置，接续未命中的预览");
          duo.play();return;
        }
        pompeiiFirst=false;
      }
      group="C06";team="A";
      WinterBattle opening=new WinterBattle(this);
      if(opening.afterBlink()){
        r.sleep(330);r.shot();
        if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!opening.afterBlink())
          throw new Exception("传送后敌方站位变化，未点击");
        opening.pending="确认";opening.casts=1;opening.lastActor="A";
        r.log("冬谷 · 已核实李小孩项链传送后站位，接续绝技");
        opening.play();return;
      }
      Point cell=opening.cornerOpening();
      if(cell!=null){
        r.sleep(320);r.shot();
        if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!cell.equals(opening.cornerOpening()))
          throw new Exception("李小孩项链开局变化，未移动");
        r.log("冬谷 · 已确认李小孩项链和边缘敌阵，先移动至可达格");
        opening.play();return;
      }
      group="C07";team="B";
      WinterBattle sun=new WinterBattle(this);
      for(int i=0;i<4&&match("wait")&&match("actor.B")&&!sun.sunAfterMove();i++){
        r.sleep(270);r.shot();
      }
      if(sun.sunAfterMove()){
        r.sleep(350);r.shot();
        if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!sun.sunAfterMove())
          throw new Exception("向日葵站位变化，未继续点击");
        sun.moved=true;sun.movedTo=new Point(835,224);
        sun.lastActor="B";sun.pending="走";
        r.log("冬谷 · 核对向日葵移动后站位并接续警戒");
        sun.play();return;
      }
      group="现场[毛公鼎、贾湖骨笛、鹿角立鹤]";team="C";
      WinterBattle resumed=new WinterBattle(this);
      if(resumed.dingOpener()){
        Point target=resumed.ding(resumed.enemies());
        r.sleep(370);r.shot();
        if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!resumed.dingOpener()
            ||!ScreenGeometry.close(target,resumed.ding(resumed.enemies()),6))throw new Exception("赤壁赋页或毛公鼎位置变化，未点击");
        resumed.casts=1;
        r.log("冬谷 · 已核对赤壁赋页首击后的站位，接续绝技并优先毛公鼎");
        resumed.play();return;
      }
      group="X02";team="C";
      WinterBattle ongoing=new WinterBattle(this);
      boolean closing=ongoing.lastChibi();
      Point tile=null;
      if(!closing){
        group="X06";team="D";ongoing=new WinterBattle(this);
        tile=ongoing.stoneOpening();
        if(tile==null)throw new Exception("未核对当前战局，已停止点击");
      }
      r.sleep(330);r.shot();
      if(version!=r.v.layoutVersion||epoch!=r.svc.focusEpoch||!match("wait")||
          !(closing?ongoing.lastChibi():tile.equals(ongoing.stoneOpening())))
        throw new Exception("冬谷战局已变化，未继续点击");
      r.log("冬谷 · 接续 "+ongoing.key+" · "+lineup(team));
      ongoing.play(closing);return;
    }
    throw new Exception("未确认可接续的冬谷战局，未点击");
  }

  static int completedBefore(int next){
    return next==0?4:next>=2&&next<=4?next-1:0;
  }

  boolean winterList(){
    return list()&&match("listCancel")&&(match("listWinterLeft")||match("listWinterRight"));
  }
  // Re-enter the overview so a stopped picker cannot supply a guessed stage
  // or stale opponent. Only dismiss unsubmitted selections on this screen.
  void recoverPicker()throws Exception{
    if(!winterList())return;
    r.sleep(290);r.shot();
    if(!winterList())return;
    r.log("冬谷 · 编队中断，返回总览重新核对本关");
    control("listCancel",1042,689,1280,720);
    await("冬谷战前准备",12,()->prep()&&match("backPrep")&&fresh());
    press(51,33,0,0);
    await("冬谷律法",10,()->lawsPage()&&match("backLaw"));
    press(51,33,0,0);
  }
  String run()throws Exception{
    if("winterCurrent".equals(r.p.optString("winterAction")))return currentOnly();
    r.stage("冬谷竞赛","识别当前页面");
    if(!fight)return preview();
    int current;
    r.shot();
    WinterEntry entry=new WinterEntry(this);
    entry.navigate();
    String prize="";
    if(entry.rewardPanel())prize=entry.claim();
    if(winterList())recoverPicker();
    if(match("wait")||match("begin")||entry.skillTarget()){
      long epoch=r.svc.focusEpoch;
      continueBattle();
      settleWin();
      current=resume(-1);
      int completed=completedBefore(current);
      if(completed==0||epoch!=r.svc.focusEpoch)throw new Exception("冬谷接续进度或窗口变化，请核对出场记录");
      roster.won(completed,team);
      r.log("冬谷 · 总览已核实第 "+completed+" 关使用 "+lineup(team));
    }else{
      current=resume(0);
      if(current==0)return "本周已通关，未重复挑战"+(prize.isEmpty()?entry.claim():prize);
    }
    while(current!=0){
      number=current;
      r.stage("冬谷竞赛 · 第 "+number+" 关",number==4?"核对两条速通律法":"不加扩充律法");
      configure();battle();
      current=resume(number);
    }
    return "本周四关已通过，本次完成 "+used.size()+" 关"+entry.claim();
  }
}
