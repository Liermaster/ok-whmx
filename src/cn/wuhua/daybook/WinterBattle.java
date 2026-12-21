package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** A replay is a list of visual predicates. Every action consumes a fresh frame.
 * Unknown pairs use the current actor, legal highlights and visible health bars. */
final class WinterBattle {
  final WinterRun w;
  final Runner r;
  final TrialScreen s;
  final String key,team;
  final boolean swapped;
  final WinterIdentity identity;
  final JSONArray hints;
  JSONArray steps;
  JSONObject legacy;
  WinterBattle(WinterRun w)throws Exception{
    this.w=w;r=w.r;s=w.s;team=w.team;key=w.group+team;identity=w.identity;
    swapped=team.equals("E")&&w.pompeiiFirst;
    protections.addAll(w.planner.effects(w.group));
    hints=w.book.getJSONObject("samples").optJSONArray(key);
    steps=w.book.getJSONObject("routes").optJSONArray(key);
    int id=key.equals("C04F")?0:key.equals("C02D")?1:key.equals("C03E")?2:-1;
    if(swapped)steps=null;
    if(id>=0&&!swapped){
      legacy=w.data.getJSONArray("layouts").getJSONObject(id);
      steps=w.data.getJSONObject("routes").getJSONArray(legacy.getJSONArray("plans").getJSONObject(0).getString("route"));
    }
  }
  String evidence()throws Exception{
    if(swapped)return "庞贝在前 · 按当前站位核对";
    JSONArray rounds=w.book.getJSONObject("rounds").optJSONArray(key);
    if(rounds!=null)return "实录 "+GameData.join(rounds," / ")+" 轮";
    return hints!=null?"有胜例，轮数未知":"未验证搭配";
  }
  boolean all(JSONArray a,int max)throws Exception{
    if(a==null||a.length()==0)return false;
    for(int i=0;i<a.length();i++)if(w.error(a.getString(i))>max)return false;
    return true;
  }
  boolean map(){
    int n=w.group.equals("X05")?3:2;
    for(int i=0;i<n;i++)if(w.error(w.group+"pos"+i)>24)return false;
    return true;
  }
  boolean bars(String... keys){
    for(String k:keys)if(w.error(k)>25)return false;
    return true;
  }
  boolean bar(String reference,int member,int slot){
    String name=w.book.optJSONObject("teams").optJSONArray(team).optString(member);
    if(identity.bench(name,slot))return true;
    return w.error(reference)<=25;
  }
  boolean stoneSlot(boolean second){
    if(!key.equals("X06D")||!w.match("begin")||!bars("map.X06D","rock.X06D"))return false;
    for(int i=0;i<6;i++)if(w.error("enemy.X06D"+i)>25)return false;
    if(!"D".equals(identity.active())&&!w.match("otherActor.D")&&!w.match("actor.D"))return false;
    int index=second?1:0;
    if(!bar(second?"otherBar.D":"otherBar.D0",0,index)&&s.error("bar.D",120*index,0)>24)return false;
    if(second)return w.match("unit2Hp")||w.match("unit.X06D");
    return bars("dest.X06D")&&(w.match("unit1Hp")||w.match("unit.X06D0"));
  }
  // A single deployed unit is also identified by the HUD name and
  // the only occupied bench position, even with a new costume.
  boolean singleBar(String role,int slot){
    if(!role.equals(identity.active()))return false;
    for(int j=0;j<6;j++){
      int e=s.error("emptyBench",120*(j-1),0);
      if(j==slot?e<35:e>23)return false;
    }
    return true;
  }
  // Camera perspective shifts the unit bar by a few pixels relative to
  // distant terrain. Look for the cyan gauge, never for the colour of hair.
  boolean allyGauge(int cx,int cy){
    int rows=0;
    for(int dy=-12;dy<=12;dy+=2){
      int light=0;
      for(int dx=-25;dx<=25;dx+=2){
        int c=s.color(cx+dx,cy+dy);
        if(Color.blue(c)>162&&Color.green(c)>151&&Color.red(c)<104&&
            Color.green(c)-Color.red(c)>64)light++;
      }
      if(light>=15&&++rows>=2)return true;
    }
    return false;
  }
  // The board is centred on the active unit until the camera pans. The bench and
  // turn order remain fixed. Use both terrain markers and the destination circle.
  int bx,by;
  boolean sunflower(boolean placed){
    if(!key.equals("X07B")||!w.match("begin"))return false;
    int slot=placed?4:0;
    if(!bar(placed?"bar.B5":"bar.B",0,slot)&&s.error("goldBar",120*slot,0)>23&&!singleBar("B",slot))return false;
    String unit=placed?"unit.B5":"unit.startB";
    if(placed&&singleBar("B",4)){
      boolean lineup=true;
      for(int i=0;i<6;i++)if(w.error("enemy.X07B"+i)>25)lineup=false;
      if(lineup)return true;
    }
    int best=999;
    for(int dx=-12;dx<=108;dx+=6)for(int dy=-24;dy<=36;dy+=6){
      int a=s.error("X07pos0",dx,dy);
      if(a>23)continue;
      int b=s.error("X07pos1",dx,dy);if(b>24)continue;
      int c=s.error(unit,dx,dy);
      if(c>29&&"B".equals(identity.active())){
        c=s.error(placed?"hp.B5":"hp.B0",dx,dy);
        if(c>29&&allyGauge((placed?441:561)+dx,(placed?81:255)+dy))c=20;
      }
      if(c>29)continue;
      if(!placed&&s.error("dest.startB",dx,dy)>23)continue;
      if(a+b+c<best){best=a+b+c;bx=dx;by=dy;}
    }
    return best<999;
  }
  boolean chibiPlaced(){
    return map()&&bar("bar.C4",0,3)&&(bars("unit.C4")||
        (bars("bar.C4board")&&(w.error("unit.C4lit")<34||identity.party.containsKey("赤壁赋页"))));
  }
  boolean restartable(){
    if(key.equals("X05E")){
      for(int i=0;i<6;i++)if(w.error("enemy.X05E"+i)>25)return false;
      return w.match("begin")&&map()&&bar("rightbar0",0,0)&&bar("rightbar1",1,1)&&
          (w.match("law.onmap")||w.match("hp.law"))&&(w.match("pom.onmap")||w.match("hp.pom"));
    }
    if(key.equals("X02C")){
      for(int i=0;i<=6;i++)if(w.error("enemy.X02C"+i)>25)return false;
      return w.match("begin")&&chibiPlaced();
    }
    if(key.equals("X07B")){
      for(int i=0;i<6;i++)if(w.error("enemy.X07B"+i)>25)return false;
      return sunflower(false)||sunflower(true);
    }
    return stoneSlot(false)||stoneSlot(true);
  }
  boolean formation()throws Exception{
    if(!w.match("begin"))return false;
    if(swapped){
      if(!w.match("deployment")&&!w.match("deployment2"))return false;
      boolean first=identity.bench("庞贝",0)||s.error("rightbar1",-120,0)<=25;
      boolean second=identity.bench("汉谟拉比法典",1)||s.error("rightbar0",120,0)<=25;
      return first&&second;
    }
    if(key.equals("X05E"))return restartable();
    if(key.equals("X06D"))return stoneSlot(true);
    if(legacy!=null){
      if(!all(legacy.getJSONArray("anchors"),31))return false;
      String layout=legacy.getString("id");
      JSONArray positions=legacy.getJSONArray("plans").getJSONObject(0).getJSONArray("positions");
      for(int i=0;i<positions.length();i++){
        if(!bar(layout+"bar"+i,i,i))return false;
        if(w.error(layout+"slot"+i)>31&&w.error("hp."+layout+i)>25)return false;
      }
      return true;
    }
    switch(key){
      case "X07B":return sunflower(true);
      case "X02C":return chibiPlaced();
      case "X05D":return map()&&bar("bar.D",0,0)&&(w.match("unit.D")||w.match("hp.D"));
    }
    // The three preview portraits and full player team have already been verified twice.
    // For unseen layouts require the deployment toolbar and the actual party on it.
    if(!w.match("deployment")&&!w.match("deployment2"))return false;
    switch(team){
      case "E":return bar("rightbar0",0,0)&&bar("rightbar1",1,1);
      case "F":return bar("leftbar0",0,0)&&bar("leftbar1",1,1)&&bar("leftbar2",2,2);
      case "A":
        if(identity.bench("李小孩项链",0))return true;
        if(w.faces==null)w.faces=new TrialFaces(r.store,s,new String[]{"李小孩项链"});
        List<byte[]> probes=new ArrayList<>();
        for(float z=.85f;z<=1.32f;z+=.05f)for(int dx=-4;dx<=4;dx+=2)
          for(int dy=-6;dy<=6;dy+=2)probes.add(w.faces.face(327+dx,641+dy,z));
        return "李小孩项链".equals(w.faces.identify(probes))||w.match("actor.A");
      default:return bar("bar."+team,0,0);
    }
  }
  boolean initial(){
    if(key.equals("X06D"))return stoneSlot(false);
    if(key.equals("X07B"))return sunflower(false);
    return w.match("begin")&&map()&&key.equals("X02C")&&bar("bar.C",0,0)&&w.match("dest.C")&&(w.match("unit.C")||w.match("hp.C"));
  }
  void deploy()throws Exception{
    w.await("布阵和出场器者",65,()->formation()||initial());
    if(!formation()){
      boolean b=key.equals("X07B");
      Point from=s.pos(b?553+bx:640,b?357+by:357),to=s.pos(b?438+bx:763,b?164+by:268);
      if(key.equals("X06D"))to=s.pos(710,418);
      r.drag(from.x,from.y,to.x,to.y,680);r.sleep(1010);
    }
    w.await("最终站位",9,this::formation);
    if(key.equals("X07B")&&bars("X07detail","X07detailRock")&&singleBar("B",4)){
      r.progress("第五格已确认，收起对手详情");
      w.tap(1044,494);
      w.await("收起详情后的第五格",9,this::formation);
    }
    w.control("begin",1163,678,1280,720);
  }

  // Both initial cells lead to the same square on the map. The camera is
  // centred on the actor, so the blue square has a different screen position.
  Point stoneOpening(){
    if(!key.equals("X06D")||!w.match("wait")||!w.match("ownHp")||movedOnScreen()||
        !"D".equals(identity.active()))return null;
    for(int i=0;i<6;i++)if(w.error("openingEnemy"+i)>26)return null;
    Point cell=null;
    for(int i=0;i<2;i++){
      if(w.error("horse"+i)>21||w.error("pit"+i)>21||
          w.error("openingBar"+i)>22||w.error("firstRound"+i)>19)continue;
      Point dest=i==0?new Point(490,574):new Point(420,518);
      if(count(dest.x,dest.y,0)<57||cell!=null)return null;
      cell=dest;
    }
    return cell;
  }
  boolean accepts(JSONObject step)throws Exception{
    JSONArray frames=step.getJSONArray("frames");
    String action=step.getString("action");
    if("X06D_0".equals(frames.optString(0)))return stoneOpening()!=null;
    String hud=action.equals("确认")?"confirm":action.equals("选")?"target":"wait";
    if(w.error(hud)>(hud.equals("target")?27:24))return false;
    for(int i=0;i<frames.length();i++){
      String f=frames.getString(i);
      if(!identity.matches(team,f)||w.error(f+"-scene")>36)continue;
      if(w.error(f+"-button")>33){
        if(!key.equals("X07B")||!"B".equals(identity.active())||!movedOnScreen())continue;
        if(!((action.equals("绝")&&allyGauge(781,174))||(action.equals("技")&&allyGauge(865,319))))continue;
      }
      if(step.getJSONArray("point").length()==0||w.error(f+"-tile")<=42)return true;
      if(key.equals("X07B")&&action.equals("选")&&"B".equals(identity.active())&&
          allyGauge(781,174)&&w.match("target"))return true;
    }
    return false;
  }
  int[] sceneStamp(){
    int[] result=new int[17*12+30];int n=0;
    for(int x=185;x<=985;x+=50)for(int y=106;y<=546;y+=40)result[n++]=s.color(x,y);
    for(int x=12;x<=87;x+=15)for(int y=13;y<=73;y+=15)result[n++]=s.color(x,y);
    return result;
  }
  int difference(int[] a){
    int[] b=sceneStamp();int sum=0;
    for(int i=0;i<a.length;i++)sum+=Math.abs(Color.red(a[i])-Color.red(b[i]))+
        Math.abs(Color.green(a[i])-Color.green(b[i]))+Math.abs(Color.blue(a[i])-Color.blue(b[i]));
    return sum/(3*a.length);
  }
  private Point unitNear(int x,int y){
    Point hit=null;
    for(Point p:enemies())if(Math.abs(p.x-x)<=8&&Math.abs(p.y-y)<=8){
      if(hit!=null)return null;
      hit=p;
    }
    return hit;
  }

  // Selecting a unit only opens a preview. Its body can sparkle while the
  // gauge, tile and active actor stay fixed. Confirmation remains separate.
  static boolean underTools(int x,int y){return x>=887&&y<=111;}

  private Point aimAnchor(int x,int y){
    if(team.equals("B")&&w.match("target")&&"B".equals(identity.active())&&movedTo!=null
        &&Math.abs(x-movedTo.x)<=5&&Math.abs(y-movedTo.y)<=5&&allyGauge(x+8,y-94))return movedTo;
    return unitNear(x,y);
  }

  boolean aim(int x,int y)throws Exception{
    if(!r.svc.active||!w.fight||aimAnchor(x,y)==null)return false;
    String who=actor();
    boolean target=w.match("target"),wait=w.match("wait");
    if(who.isEmpty()||target==wait||w.match("confirm"))return false;
    long layout=r.v.layoutVersion,epoch=r.svc.focusEpoch,time=r.svc.frameUptime;
    int display=r.svc.shotDisplay,window=r.svc.shotWindowId;
    Point old=aimAnchor(x,y);
    boolean lock=team.equals("C")&&old.equals(ding(enemies()));
    int[] stamp=sceneStamp();
    r.sleep(120);r.shot();
    if(epoch!=r.svc.focusEpoch||display!=r.svc.shotDisplay||window!=r.svc.shotWindowId)
      throw new DailyService.ScreenChanged();
    Point next=aimAnchor(x,y);
    if(layout!=r.v.layoutVersion||time>=r.svc.frameUptime||!ScreenGeometry.close(next,old,4)
        ||target!=w.match("target")||wait!=w.match("wait")||w.match("confirm")
        ||!who.equals(actor())||difference(stamp)>31||lock&&!next.equals(ding(enemies())))
      throw new FrameGuard.NotSent();
    Point hit=s.pos(next.x-5,next.y-13);
    r.v.recognized();
    if(!r.trackedTap(hit,CatTrack.STILL))throw new FrameGuard.NotSent();
    r.sleep(740);
    return true;
  }

  void action(String op,int x,int y)throws Exception{
    switch(op){
      case "技":w.press(1097,530,1280,720);return;
      case "绝":w.press(1212,445,1280,720);return;
      case "待":w.press(1166,649,1280,720);return;
      case "确认":
        // The confirmation artwork appears before the camera stops sliding.
        int[] stamp=sceneStamp();
        r.sleep(470);r.shot();
        if(!w.match("confirm")||difference(stamp)>31)throw new Exception("确认前战局变化，未点击");
        w.control("confirm",1169,596,1280,720);r.sleep(850);r.shot();
        for(int wait=0;wait<5&&w.match("confirm");wait++){r.sleep(440);r.shot();}
        if(w.match("confirm"))throw new Exception("攻击已提交，未确认结果，停止重复点击");
        return;
      case "选":case "走":case "普":
        if(x<110||x>=1080||y<45||y>=604)throw new Exception("目标在棋盘外");
        if(underTools(x,y))throw new Exception("冬谷目标被顶部工具遮挡，未点击");
        if(steps!=null||op.equals("走")||!aim(x,y))w.tap(x,y);
        r.sleep(430);return;
      default:throw new Exception("未知战术动作");
    }
  }
  // Moving leaves a bright return marker on the vacated tile. The rest of the
  // scene can be almost identical when the game has missed the movement tap.
  boolean awaitingMove;
  boolean movedOnScreen(){
    if(!w.match("wait"))return false;
    int bright=0;
    for(int y=330;y<=410;y+=3)for(int x=545;x<=733;x+=3){
      int c=s.color(x,y);
      if(Color.red(c)>231&&Color.green(c)>231&&Color.blue(c)>231)bright++;
    }
    return bright>=57;
  }
  boolean moveOnTape(int index)throws Exception{
    if(awaitingMove&&!movedOnScreen())return false;
    JSONObject step=steps.optJSONObject(index);
    if(step==null||!accepts(step))return false;
    JSONArray p=step.getJSONArray("point");
    String op=step.getString("action");
    r.progress(key+" · "+(index+1)+"/"+steps.length()+" · "+op);
    awaitingMove=op.equals("走");
    if(index==0&&key.equals("X06D")){
      Point dest=stoneOpening();if(dest==null)return false;
      action(op,dest.x,dest.y);
    }else action(op,p.optInt(0),p.optInt(1));
    resolved(team,op);
    return true;
  }

  // Dynamic play is separate from the exact replay. A failed replay cannot turn
  // into a guess. A directional sample may break a tie, never authorize a tap.
  int count(int x,int y,int kind){
    int n=0;
    for(int i=-20;i<=20;i+=4)for(int j=-12;j<=12;j+=4){
      int c=s.color(x+i,y+j),a=Color.red(c),g=Color.green(c),b=Color.blue(c);
      if(kind==0&&b>a+46&&g>a+33&&b>113&&g>90&&b<209)n++;
      if(kind==1&&a>191&&g>150&&b+62<g)n++;
      if(kind==2&&a>132&&a>g+52&&a>b+55)n++;
    }
    return n;
  }
  static int dist(Point a,Point b){
    return Math.max(Math.round(Math.abs(a.x-b.x)/65f),Math.round(Math.abs(a.y-b.y)/48f));
  }
  int rgb(int x,int y){
    // Vision holds 1280x720 even on a tablet. Keep the board's centre anchors.
    return r.v.pixels[rows[y]+columns[x]];
  }
  final int[] rows=new int[720],columns=new int[1280];
  void axes(){
    for(int i=0;i<rows.length;i++)rows[i]=1280*Math.round(360+(i-360)*r.v.unitY());
    for(int i=0;i<columns.length;i++)columns[i]=Math.round(640+(i-640)*r.v.unitX());
  }
  static boolean red(int c){
    int a=Color.red(c);
    return a>=121&&a>Color.green(c)+55&&a>Color.blue(c)+52&&Color.green(c)<126;
  }
  static boolean dark(int c){
    return Color.red(c)<100&&Color.green(c)<100&&Color.blue(c)<100;
  }
  boolean gauge(int x,int y){
    int badge=0,top=0,bottom=0,fill=0,bright=0;
    for(int j=-9;j<=9;j+=3)for(int i=-26;i<=-6;i+=5)
      if(dark(rgb(x+i,y+j)))badge++;
    if(badge<17)return false;
    for(int i=0;i<60;i+=5){
      if(dark(rgb(x+i,y-5))||dark(rgb(x+i,y-6)))top++;
      if(dark(rgb(x+i,y+5))||dark(rgb(x+i,y+6)))bottom++;
    }
    for(int i=0;i<5;i++)for(int j=-2;j<=2;j++){
      int c=rgb(x+i,y+j);
      if(!red(c))continue;
      fill++;
      if(Math.abs(Color.green(c)-Color.blue(c))<20||Color.red(c)>155)bright++;
    }
    // A pillar edge has no bright red core. Keep short, tinted bars whose
    // tips are partly covered by a floating damage number.
    return top>=8&&bottom>=8&&fill>=13&&bright>=4;
  }
  private Bitmap gaugeFrame;
  private List<Point> gaugeCells;
  List<Point> enemies(){
    if(r.v.image!=null&&r.v.image==gaugeFrame)return gaugeCells;
    axes();
    List<Point> out=new ArrayList<>();
    // A low-health unit can have as few as six red pixels. Use the entire gauge
    // and its class badge. Off-board feet can inform movement but never a tap.
    for(int y=10;y<=676;y+=2)for(int x=156;x<1070;x+=2){
      // The red auto-use switch in the lower right also has a dark frame.
      if(x>=951&&y>=565)continue;
      if(!red(rgb(x,y))||red(rgb(x-2,y)))continue;
      if(!gauge(x,y))continue;
      Point p=new Point(x+30,y+94);
      boolean duplicate=false;
      for(Point other:out)if(Math.abs(p.x-other.x)<51&&Math.abs(p.y-other.y)<30)duplicate=true;
      if(!duplicate)out.add(p);
      x+=58;
    }
    gaugeCells=Collections.unmodifiableList(out);gaugeFrame=r.v.image;
    return gaugeCells;
  }
  int density(Point p,List<Point> units,int range){
    int n=0;for(Point u:units)if(dist(p,u)<=range)n++;
    return n;
  }
  Point bestCell(List<Point> foes,int range,int color,int maxDistance)throws Exception{
    int best=Integer.MIN_VALUE;Point bestPoint=null;
    Point reference=new Point(640,368);
    boolean stone=color==0&&team.equals("D");
    int pressure=WinterTurn.pursuitCost(WinterTurn.badges(r.v));
    for(int i=-maxDistance;i<=maxDistance;i++)for(int j=-maxDistance;j<=maxDistance;j++){
      if((i==0&&j==0)||((i+j)&1)!=0)continue;
      Point p=new Point(640+i*65,368+j*48);
      if(underTools(p.x,p.y)||p.y<104||p.y>556||count(p.x,p.y,color)<37)continue;
      int near=100;
      for(Point enemy:foes)near=Math.min(near,dist(p,enemy));
      if(near==0)continue;
      int coverage=WinterGeometry.afterMove(p,foes,stone,range);
      int score=100*coverage-12*near-(1+pressure)*dist(reference,p);
      if(hints!=null)for(int a=0;a<Math.min(hints.length(),3);a++){
        JSONArray q=hints.getJSONArray(a);
        if(Math.abs(q.getInt(0)-p.x)<37&&Math.abs(q.getInt(1)-p.y)<29)score+=5;
      }
      if(score>best){best=score;bestPoint=p;}
    }
    return bestPoint;
  }
  // The camera can stay on the original square after a move. Verify the
  // player's bar at the destination before computing a directional hit.
  Point movedTo;
  Point origin(){
    if(moved&&movedTo!=null&&allyGauge(movedTo.x+8,movedTo.y-100))return movedTo;
    return new Point(640,368);
  }

  // Confirm the cyan hair below the shield marker AND the green bronze
  // instrument. Coordinates are relative to each live HP bar, not to the board.
  Point ding(List<Point> units){
    Point found=null;
    for(Point p:units){
      if(p.x<145||p.x>1060||p.y<100||p.y>575)continue;
      int cyan=0,bronze=0;
      for(int dy=-69;dy<-12;dy+=2)for(int dx=-37;dx<28;dx+=2){
        int c=rgb(p.x+dx,p.y+dy),r=Color.red(c),g=Color.green(c),b=Color.blue(c);
        if(r<181&&g>133&&b>151&&b-r>34&&g-r>26&&Math.abs(g-b)<39)cyan++;
        if(g-r>32&&b-r>23&&r<111&&g>85)bronze++;
      }
      if(cyan>=85&&bronze>=18){
        if(found!=null)return null;
        found=p;
      }
    }
    return found;
  }

  // A unit behind the pause control is directional evidence only. Do not
  // tap through the toolbar. Approach on a verified blue tile, then re-read.
  boolean afterBlink(){
    if(!team.equals("A")||!"A".equals(identity.active())||!w.match("actor.A")||!w.match("wait")
       ||!allyGauge(646,266)||w.match("job.A")||!w.match("f34-button")&&!w.match("ult.A"))return false;
    int matched=0;
    for(Point p:enemies())for(int[] q:new int[][]{{776,184},{508,266},{716,312},{854,312},{994,312}}){
      if(Math.abs(p.x-q[0])<12&&Math.abs(p.y-q[1])<12)matched++;
    }
    return matched>=4&&enemies().size()<=6;
  }

  Point cornerOpening(){
    if(!team.equals("A")||!"A".equals(identity.active())||!w.match("actor.A")||
        !w.match("wait")||!w.match("job.A")||movedOnScreen()||!allyGauge(646,266))return null;
    for(Point p:enemies())if(p.y<640)return null;
    int red=0;
    for(int y=22;y<30;y++)for(int x=1206;x<1230;x++){
      int c=s.color(x,y);
      if(red(c)&&Math.abs(Color.green(c)-Color.blue(c))<17)red++;
    }
    if(red<26||count(770,272,0)<48||count(835,224,0)<38)return null;
    return new Point(835,224);
  }

  boolean sunTarget(){
    return team.equals("B")&&"B".equals(identity.active())&&w.match("actor.B")&&w.match("target")
        &&!w.match("wait")&&!w.match("confirm")&&allyGauge(842,131)&&w.match("f164-button");
  }

  boolean sunAfterMove(){
    return team.equals("B")&&"B".equals(identity.active())&&w.match("actor.B")&&w.match("wait")
        &&movedOnScreen()&&allyGauge(842,131)&&w.match("job.B")
        &&(w.match("ult.B")||w.match("f163-button"));
  }

  boolean dingDeployment(){
    if(!team.equals("C")||!w.match("begin")||!w.match("deployment")||!bar("bar.C",0,0)
       ||!w.match("unit.C")||!allyGauge(646,266))return false;
    List<Point> people=enemies();
    Point p=ding(people);
    if(p==null||Math.abs(p.x-906)>14||Math.abs(p.y-182)>14)return false;
    int left=0,right=0;
    for(Point q:people)if(Math.abs(q.y-106)<12){
      if(Math.abs(q.x-894)<14)left++;
      if(Math.abs(q.x-1018)<14)right++;
    }
    return left==1&&right==1;
  }

  boolean firstTarget(){
    if(!w.match("target")||w.match("wait")||!"C".equals(identity.active())||!w.match("actor.C")
        ||!allyGauge(646,266)||enemies().size()<4||enemies().size()>6)return false;
    Point mao=ding(enemies());
    return ScreenGeometry.close(mao,new Point(576,312),14)
        &&unitNear(578,224)!=null&&unitNear(712,224)!=null&&unitNear(714,312)!=null;
  }

  boolean duoTarget(){
    if(!w.match("target")||w.match("wait")||!"C".equals(identity.active())||!w.match("actor.C")
        ||!allyGauge(646,266)||enemies().size()!=2)return false;
    for(Point p:enemies())if(Math.abs(p.x-718)>14||Math.abs(p.y-410)>14)
      if(Math.abs(p.x-854)>14||Math.abs(p.y-312)>14)return false;
    return true;
  }

  boolean dingOpener(){
    if(!w.match("wait")||!"C".equals(identity.active())||!w.match("actor.C")
       ||!(w.match("lit.C")||w.match("ult.C2"))||!allyGauge(646,266))return false;
    List<Point> units=enemies();
    Point p=ding(units);
    if(units.size()<5||units.size()>6||p==null||Math.abs(p.x-718)>14||Math.abs(p.y-410)>14)return false;
    int count=0;
    for(Point u:units)for(int[] q:new int[][]{{712,224},{714,312},{854,312},{1012,410}})
      if(Math.abs(u.x-q[0])<=12&&Math.abs(u.y-q[1])<=12)count++;
    return count==4;
  }

  Point target(List<Point> foes,int radius,boolean melee){
    if(team.equals("C")&&w.group.contains("毛公鼎")&&((casts<=1&&!changed)||foes.size()==2&&w.match("target"))){
      Point ding=ding(foes);
      if(ding!=null){
        if(casts==0&&count(ding.x,ding.y,2)+count(ding.x-24,ding.y,2)+count(ding.x+24,ding.y,2)<6)return null;
        return ding;
      }
      if(casts==0||casts==1&&pending.equals("绝"))return null;
    }
    Point best=null,from=origin();int score=-1;
    for(Point foe:foes){
      if(melee&&(swapped||team.equals("D")&&transformed)&&dist(from,foe)>1)continue;
      if(underTools(foe.x,foe.y)||foe.y<82||foe.y>586||foe.x>=1060||foe.x>970&&foe.y<96)continue;
      if(melee&&count(foe.x,foe.y,2)+count(foe.x-24,foe.y,2)+count(foe.x+24,foe.y,2)<6)continue;
      int n=WinterGeometry.hits(from,foe,foes,team.equals("D")&&transformed,radius);
      if(n>score){best=foe;score=n;}
    }
    return best;
  }
  String actor(){
    String printed=identity.active();
    if(!printed.isEmpty()){
      String hero=identity.roles.optString(printed);
      JSONArray members=w.book.optJSONObject("teams").optJSONArray(team);
      for(int i=0;i<members.length();i++)if(hero.equals(members.optString(i)))return printed;
      return "";
    }
    if(team.equals("E")){
      if(w.error("a3now-actor")<=23)return "law";
      if(w.error("a3pom-actor")<=23)return "pom";
    }else if(team.equals("F")){
      if(w.error("d4bird-actor")<=23)return "bird";
      if(w.error("d4b2-actor")<=23)return "silk";
      if(w.error("d4s3-actor")<=23)return "song";
    }else if(w.error("actor."+team)<=23||w.error("otherActor."+team)<=23)return team;
    return "";
  }
  String pending="",lastActor="",armed="";
  boolean moved,transformed,changed;
  int casts;
  final Set<String> protections=new HashSet<>();
  int fingerprint(){
    int hash=1;
    for(int x=210;x<1020;x+=79)for(int y=125;y<534;y+=69){
      int c=s.color(x,y);hash=31*hash+((c&0xe0e0e0)>>>5);
    }
    return hash;
  }
  int before;
  // Both a pre-recorded route and a dynamic move must leave the same state
  // for cleanup. Target selection does not replace the armed skill.
  void resolved(String who,String op){
    if(op.equals("选"))return;
    if(op.equals("确认")){
      if(armed.isEmpty()||!lastActor.equals(who))return;
      if(who.equals("D")&&armed.equals("绝"))transformed=true;
      if(who.equals("C")&&armed.equals("技"))changed=true;
      casts++;moved=false;armed="";
    }else{
      moved=op.equals("走")||moved&&!op.equals("待");
      armed=op.equals("走")||op.equals("待")?"":op;
      lastActor=who;
    }
  }
  boolean send(String who,String op,Point p)throws Exception{
    if(p==null)return false;
    int start=fingerprint();
    r.progress(w.lineup(team)+" · "+op);
    r.log("冬谷 · "+who+" · "+op+(p.x>0?" ("+p.x+","+p.y+")":""));
    action(op,p.x,p.y);
    before=start;
    if(op.equals("走"))movedTo=new Point(p);
    resolved(who,op);pending=op;lastActor=who;
    return true;
  }
  private WinterBlink blink;
  int lawCoverage(){
    if(!w.match("confirm")||!"law".equals(actor())||!allyGauge(646,266))return -1;
    int n=0;
    for(Point unit:enemies()){
      if(unit.x<145||unit.x>=1100||unit.y<120||unit.y>=600)continue;
      // The preview recentres the actor. Axial distance here is the
      // diamond's Manhattan radius, independent of the order of the duo.
      if(dist(new Point(640,368),unit)<=3)n++;
    }
    return n;
  }

  private boolean checkLaw()throws Exception{
    int n=lawCoverage();
    if(n<0)return false;
    r.sleep(285);r.shot();
    int fresh=lawCoverage();
    if(n!=fresh||!w.match("confirm"))return false;
    if(n==0){
      if(!w.match("undoPreview"))return false;
      r.log("冬谷 · 法典职业技能未覆盖敌人，取消预览并调整站位");
      w.press(1003,639,1280,720);
      w.await("取消法典技能",9,()->w.match("wait")&&"law".equals(actor()));
      pending="";armed="";missed=true;
      return true;
    }
    r.log("冬谷 · 法典职业技能已核对范围内敌人 "+n+" 名");
    return send("law","确认",new Point());
  }

  // A camera recenter moves the undo circle to the opposite side of the
  // screen. Verify it relative to the last move and the current ally bar.
  private boolean relocated(){
    if(!swapped||movedTo==null||!allyGauge(646,266))return false;
    int cx=1280-movedTo.x,cy=736-movedTo.y;
    if(cx<65||cx>=1200||cy<95||cy>=622)return false;
    int light=0;
    for(int y=cy-18;y<=cy+18;y+=2)for(int x=cx-32;x<=cx+32;x+=2){
      int c=s.color(x,y);
      if(Color.red(c)>232&&Color.green(c)>231&&Color.blue(c)>225)light++;
    }
    return light>86;
  }
  boolean duoTurn(){
    return swapped&&w.match("wait")&&!w.match("confirm")&&"pom".equals(actor())
        &&w.error("a3pom-actor")<=19&&allyGauge(646,266)&&allyGauge(567,547)
        &&unitNear(576,312)!=null&&unitNear(714,312)!=null;
  }
  boolean duoMiss(){
    return swapped&&w.match("wait")&&"law".equals(identity.active())&&w.match("skill.law")
        &&allyGauge(498,172)&&relocated()&&enemies().size()>=2&&enemies().size()<=6;
  }
  void afterCancelledLaw(){
    moved=true;movedTo=new Point(835,320);missed=true;lastActor="law";casts=1;
  }

  private boolean missed;
  private int repositionTries;
  private boolean pair(String who,List<Point> foes)throws Exception{
    boolean law=who.equals("law");
    if(!law&&!who.equals("pom"))return false;
    if(!who.equals(lastActor)){missed=false;repositionTries=0;}
    // A new layout may expose the first enemy only after the camera pans.
    // Use only highlighted reachable squares, never fixed attack points.
    if(!moved){
      Point cell=null;
      if(w.group.equals("C03")&&casts<2&&!missed){
        for(Point q:new Point[]{new Point(835,224),new Point(835,320),new Point(770,272),new Point(770,176)})
          if(count(q.x,q.y,0)>=37){cell=q;break;}
      }
      if(cell==null&&!foes.isEmpty()){
        int range=law?3:4;
        Point best=bestCell(foes,range,0,4);
        if(best!=null&&(missed||density(best,foes,range)>density(new Point(640,368),foes,range)))cell=best;
      }
      if(cell!=null){missed=false;return send(who,"走",cell);}
    }
    if(missed){
      Point attack=target(foes,1,true);
      if(attack!=null&&dist(origin(),attack)==1)return send(who,"普",attack);
      if(++repositionTries>1)return false;
      r.log("冬谷 · 法典当前没有可命中目标，待机等敌人靠近");
      missed=false;return send(who,"待",new Point());
    }
    if(!law&&w.match("lit.pom"))return send(who,"绝",new Point());
    if(w.match("skill."+who))return send(who,"技",new Point());
    Point adjacent=target(foes,1,true);
    if(adjacent!=null)return send(who,"普",adjacent);
    if(!foes.isEmpty()&&w.match("wait")&&who.equals(identity.active()))return send(who,"待",new Point());
    return false;
  }
  boolean dynamic()throws Exception{
    String who=actor();
    if(who.isEmpty())return false;
    if(w.match("confirm")){
      if(!Arrays.asList("选","技","绝","普").contains(pending)||!who.equals(lastActor))return false;
      if(swapped&&who.equals("law")&&armed.equals("技"))return checkLaw();
      return send(who,"确认",new Point());
    }
    if(who.equals("A")&&who.equals(lastActor)&&pending.equals("技")&&WinterBlink.active(w)){
      if(blink==null)blink=new WinterBlink(this);
      return blink.select();
    }
    if(w.match("target")&&!w.match("wait")&&who.equals(lastActor)&&
        (pending.equals("绝")||pending.equals("技"))){
      List<Point> foes=enemies();
      if((foes.isEmpty()&&!who.equals("B"))||foes.size()>6)return false;
      Point p=null;
      if(who.equals("A")||who.equals("pom")){
        int range=who.equals("A")?4:3;
        p=bestCell(foes,range,1,5);
        if(p==null||density(p,foes,range)==0)return false;
      }
      if(who.equals("C")||who.equals("song"))p=target(foes,changed?2:1,true);
      if(who.equals("B")){
        p=self();
        if(moved&&movedTo!=null&&allyGauge(movedTo.x+8,movedTo.y-94))p=movedTo;
      }
      if(who.equals("silk"))p=ally();
      return send(who,"选",p);
    }
    if(!w.match("wait")||!(pending.isEmpty()||pending.equals("走")||pending.equals("确认")||pending.equals("待")))return false;
    if(!pending.isEmpty()&&before==fingerprint())return false;
    if(pending.equals("确认")&&who.equals(lastActor)&&casts>9)return false;
    if(moved&&(!who.equals(lastActor)||!movedOnScreen()&&!relocated()))return false;
    List<Point> foes=enemies();
    if(foes.size()>6)return false;
    if(swapped)return pair(who,foes);
    Point button=new Point();
    if(who.equals("D")&&moved&&!transformed&&w.match("ult.D"))return send(who,"绝",button);
    if(who.equals("B")&&moved&&casts==0&&(w.match("ult.B")||w.match("f163-button")))return send(who,"绝",button);
    if(who.equals("B")&&casts>0&&foes.isEmpty()&&w.match("job.B"))return send(who,"技",button);
    if(who.equals("A")&&casts==0){
      if(moved&&w.match("job.A"))return send(who,"技",button);
      if(!moved){
        Point corner=cornerOpening();
        if(corner!=null)return send(who,"走",corner);
      }
    }
    if(who.equals("A")&&casts==1&&(w.match("ult.A")||w.match("f34-button")))return send(who,"绝",button);
    if(foes.isEmpty()&&!who.equals("B"))return false;
    int range=who.equals("B")||who.equals("bird")||who.equals("pom")||who.equals("A")?4:
      who.equals("law")?3:who.equals("song")?7:1;
    if(who.equals("D")&&!transformed&&w.match("ult.D")&&density(new Point(640,368),foes,3)>1)
      return send(who,"绝",button);
    if(who.equals("C")&&casts==1&&(w.match("lit.C")||w.match("ult.C2")))return send(who,"绝",button);
    if(who.equals("C")&&casts==2&&!changed&&w.error("job.C")<=43&&w.error("job.C2")>w.error("job.C"))return send(who,"技",button);
    if(who.equals("C")&&changed&&w.match("ult.C2"))return send(who,"绝",button);
    Point attack=target(foes,transformed?2:1,true);
    if((who.equals("C")&&!changed||transformed)&&attack!=null)return send(who,"普",attack);
    // Against sustain or intervention prefer overlapping hits to a single early shot.
    boolean overlap=protections.contains("续航")||protections.contains("护盾")||protections.contains("保命");
    boolean stone=who.equals("D");
    int current=WinterGeometry.afterMove(new Point(640,368),foes,stone,range);
    int wanted=overlap?foes.size():Math.min(3,foes.size());
    if(!moved&&!who.equals("silk")&&current<wanted){
      Point cell=bestCell(foes,range,0,4);
      if(cell!=null&&WinterGeometry.afterMove(cell,foes,stone,range)>=current)return send(who,"走",cell);
    }
    if(who.equals("A")&&casts==0&&w.match("job.A"))return send(who,"技",button);
    if(who.equals("B")&&casts==0)return (w.match("ult.B")||w.match("f163-button"))&&send(who,"绝",button);
    if(who.equals("B")&&casts>0&&w.match("job.B"))return send(who,"技",button);
    if(who.equals("D")&&!transformed&&w.match("ult.D"))return send(who,"绝",button);
    if((who.equals("pom")||who.equals("song"))&&w.match("lit."+who))return send(who,"绝",button);
    if((who.equals("law")||who.equals("pom")||who.equals("song")||who.equals("bird")||who.equals("silk"))&&
        w.match("skill."+who))return send(who,"技",button);
    if(who.equals("silk")||who.equals("song")||who.equals("bird"))return false;
    return send(who,"普",attack);
  }
  Point self(){
    // The active ally has a blue segmented HP gauge. Ambiguous targets are declined.
    Point result=null;
    for(int y=124;y<470;y+=2)for(int x=244;x<982;x+=3){
      int c=s.color(x,y);
      if(Color.blue(c)>174&&Color.green(c)>138&&Color.red(c)<96){
        int hits=0;for(int d=0;d<40;d+=3){
          int t=s.color(x+d,y);
          if(Color.blue(t)>174&&Color.green(t)>138&&Color.red(t)<96)hits++;
        }
        if(hits<10)continue;
        if(result!=null&&(Math.abs(result.x-x-24)>48||Math.abs(result.y-y-90)>20))return null;
        result=new Point(x+24,y+90);x+=41;
      }
    }
    return result;
  }
  Point ally(){
    // Follow is ally-only. Do not infer an ally from an enemy or a highlighted free cell.
    return w.error("d4s1-tile")<23?new Point(636,172):null;
  }
  boolean lastChibi(){
    return key.equals("X02C")&&"C".equals(identity.active())&&w.match("wait")&&!movedOnScreen()
        &&bars("lastC.map","lastC.enemy","lastC.unit","lastC.gauge","lastC.second")
        &&allyGauge(647,266)&&count(708,333,2)+count(680,323,2)+count(736,323,2)>=5;
  }
  private WinterTurn submittedTurn;
  private String movedFinisher="";
  private long moveLayout;
  boolean finishPose(){
    boolean changed=movedOnScreen();
    if(movedFinisher.isEmpty())return !changed;
    return changed&&movedFinisher.equals(identity.active())&&moveLayout==r.v.layoutVersion;
  }
  private Point approach(String who)throws Exception{
    if(!movedFinisher.isEmpty()||!w.match("wait")||movedOnScreen()||!who.equals(identity.active())||
       actor().isEmpty()||!allyGauge(646,266)||who.equals("silk"))return null;
    List<Point> targets=enemies();
    if(targets.isEmpty()||targets.size()>6)return null;
    int range=who.equals("C")&&changed?2:who.equals("law")||who.equals("pom")?3:
        who.equals("B")||who.equals("bird")?4:who.equals("song")?7:1;
    Point destination=bestCell(targets,range,0,4);
    if(destination==null)return null;
    for(Point target:targets)if(target.x<154||target.x>1048||target.y<92||target.y>580)return null;
    Point origin=new Point(640,368);
    boolean stone=who.equals("D")&&transformed;
    int before=WinterGeometry.afterMove(origin,targets,stone,range);
    int after=WinterGeometry.afterMove(destination,targets,stone,range);
    return after>before?destination:null;
  }
  boolean reposition()throws Exception{
    String who=identity.active();
    if(who.isEmpty()||cleanupTarget()!=null)return false;
    Point p=approach(who);
    if(p==null)return false;
    WinterTurn a=WinterTurn.read(this);
    if(!a.advancedFrom(submittedTurn))return false;
    r.sleep(310);r.shot();
    Point q=approach(who);
    if(!ScreenGeometry.close(p,q,4)||cleanupTarget()!=null||count(q.x,q.y,0)<37)return false;
    WinterTurn b=WinterTurn.read(this);
    if(!a.agrees(b)||!b.advancedFrom(submittedTurn))return false;
    r.progress("冬谷收尾 · 移动后复核可攻击范围");
    moveLayout=r.v.layoutVersion;
    r.checkedTouch(s.pos(q.x,q.y));
    movedFinisher=who;
    r.sleep(820);
    w.await("收尾移动结果",10,()->w.won()||w.match("wait")&&finishPose());
    submittedTurn=null;
    return true;
  }

  // Never infer victory from an exhausted recording. A legal basic hit needs
  // two stable frames with a live hostile bar AND a highlighted enemy tile.
  Point cleanupTarget(){
    if(!w.match("wait")||!finishPose()||identity.active().isEmpty()||actor().isEmpty())return null;
    if(lastChibi())return new Point(707,310);
    if(!allyGauge(646,266))return null;
    List<Point> visible=enemies();
    if(visible.isEmpty()||visible.size()>6)return null;
    Point best=null;int bestScore=0;
    for(Point e:visible){
      if(e.x<164||e.x>=1050||e.y<140||e.y>573)continue;
      int redTiles=count(e.x,e.y+13,2)+count(e.x-24,e.y+7,2)+count(e.x+24,e.y+7,2);
      if(redTiles<14)continue;
      int footprint=WinterGeometry.hits(new Point(640,368),e,visible,team.equals("D")&&transformed,
          team.equals("C")&&changed?2:1);
      int score=footprint*300+redTiles;
      if(score>bestScore){bestScore=score;best=e;}
    }
    return best;
  }
  boolean cleanupAttack()throws Exception{
    Point first=cleanupTarget();
    if(first==null&&(!w.match("wait")||identity.active().isEmpty()||actor().isEmpty()||
        !finishPose()||!allyGauge(646,266)||enemies().isEmpty()||enemies().size()>6||
        !new WinterFinish(this,null).available()))return false;
    WinterTurn before=WinterTurn.read(this);
    if(!before.advancedFrom(submittedTurn))return false;
    String who=identity.active();
    r.sleep(350);r.shot();
    Point next=cleanupTarget();
    if(!who.equals(identity.active())||!w.match("wait")||!finishPose())return false;
    if(first==null){
      if(next!=null||!allyGauge(646,266)||actor().isEmpty())return false;
    }else if(next==null||Math.abs(first.x-next.x)>6||Math.abs(first.y-next.y)>6)return false;
    WinterTurn now=WinterTurn.read(this);
    if(!before.agrees(now)||!now.advancedFrom(submittedTurn))return false;
    WinterFinish finisher=new WinterFinish(this,next);
    if(next!=null)finisher.execute();
    else if(!finisher.skillOnly()){
      if(reposition())return true;
      throw new Exception("技能预览未能全收且没有更优的合法移动格，已取消预览");
    }
    movedFinisher="";
    submittedTurn=now;
    return true;
  }
  void play()throws Exception{play(false);}
  void play(boolean closing)throws Exception{
    int i=closing?steps.length():0,total=0,stalled=0,blocked=0;
    boolean cleanup=false;
    long last=r.elapsed(),start=last;
    while(r.elapsed()-last<70000&&r.elapsed()-start<420000&&total<52){
      r.shot();
      if(w.won()){
        r.sleep(390);r.shot();
        if(w.won())return;
        continue;
      }
      if(steps!=null&&steps.optJSONObject(i)!=null&&steps.getJSONObject(i).has("branch")){
        JSONArray alt=w.data.getJSONObject("routes").getJSONArray(steps.getJSONObject(i).getString("branch"));
        if(accepts(alt.getJSONObject(0))){steps=alt;i=0;}
      }
      boolean tail=steps!=null?i>=steps.length():casts>0&&pending.equals("确认")&&!moved&&(!swapped||casts>=4)&&
          w.match("wait")&&(stalled>1||enemies().size()<=2);
      boolean acted;
      try{
        if((tail||cleanup)&&(cleanupAttack()||reposition())){
          cleanup=true;total++;stalled=blocked=0;last=r.elapsed();continue;
        }
        acted=!cleanup&&(steps!=null?moveOnTape(i):dynamic());
      }catch(FrameGuard.NotSent busy){
        // Pre-dispatch only. Keep the route index and re-observe the board.
        // A submitted attack with no receipt must never reach this path.
        if(++blocked>8)throw busy;
        if(steps!=null)awaitingMove=false;
        r.log("冬谷 · 手势未发出，重新核对行动人和目标，第 "+blocked+" 次");
        r.sleep(260);continue;
      }
      if(acted)blocked=0;
      if(acted){i++;total++;last=r.elapsed();stalled=0;}
      else{
        if((w.match("wait")||w.match("confirm")||w.match("target"))&&(!swapped||!actor().isEmpty())){
          if(++stalled>=9)break;
        }else stalled=0;
        r.sleep(490);
      }
    }
    r.log("冬谷 · 画面核对 "+identity.active()+"，上次 "+pending+"，已放 "+casts+"，目标 "+enemies().size()
        +"，待机 "+w.match("wait")+"，瞄准 "+w.match("target")+"，确认 "+w.match("confirm"));
    throw new Exception((w.number==0?"冬谷接续":"冬谷第 "+w.number+" 关")+" · "+key+" 第 "+(i+1)+" 步画面不符，请接管");
  }
}
