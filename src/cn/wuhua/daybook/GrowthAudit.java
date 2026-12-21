package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** Read the full leveling path and verify amounts against the current panel. */
final class GrowthAudit {
  final GrowthRun g;
  final Runner r;
  final WeeklyActions a;
  GrowthAudit(GrowthRun g){this.g=g;r=g.r;a=g.a;}
  int badge()throws Exception{
    if(!a.title("器者")||a.exact("考核",978,203,48,24)==null)return -1;
    int bright=0,dark=0;
    for(int y=173;y<238;y+=2)for(int x=883;x<915;x+=2){
      int v=StockShelf.light(r.v.east.pixel(x,y));
      if(v>165)bright++;
      if(v<110)dark++;
    }
    return bright>210?1:dark>275?0:-1;
  }
  static int index(int level){
    for(int i=0;i<GrowthPlan.HERO.length-1;i++)if(level==GrowthPlan.HERO[i])return i;
    return -1;
  }
  int node()throws Exception{
    if(!a.title("器者考核")||a.text("库存"))return 0;
    if(a.exact("等级达到60",830,240,65,18)!=null&&a.text("写照")&&a.text("解锁条件"))return 60;
    for(int lv:GrowthPlan.HERO)if(a.exact(lv+"级上限突破",1102,94,72,20)!=null&&a.text("解锁条件"))return lv;
    return 0;
  }
  static int[] centers(int lv){
    if(lv==60)return new int[]{858,946,1035};
    return lv==50||lv==70||lv==90?new int[]{981,1063,1145,1227}:new int[]{1016,1098,1181};
  }
  int[] costs(int lv,boolean enough)throws Exception{
    g.check(node()==lv,"考核节点与目标不符");
    return costs(lv,enough,centers(lv));
  }
  int[] costs(int lv,boolean enough,int[] xs)throws Exception{
    String stage=lv==0?"技能或属性":lv+" 级";
    GamePanel panel=lv==60?r.v.middle:r.v.east;
    int[] out=new int[xs.length+1];
    for(int i=0;i<xs.length;i++){
      int y=lv==60?456:502;
      int[] pair=null;
      for(Ocr.Word w:r.v.words(Runner.ALL)){
        if(!panel.near(w,xs[i],y,32,12))continue;
        pair=GrowthRun.ratio(RoleLabel.key(w.text));
        if(pair!=null)break;
      }
      if(pair==null)pair=GrowthRun.ratio(panel.line(xs[i],y,79,26));
      g.check(pair!=null&&pair[1]>0&&pair[1]<100,"未读清 "+stage+"第 "+(i+1)+" 项用量");
      if(enough)g.check(pair[0]>=pair[1],lv+" 级材料不足");
      out[i]=pair[1];
    }
    String price=lv==60?panel.label(863,546,39,14):panel.label(1125,560,38,12);
    g.check(price.matches("[1-9][0-9]{3,5}"),"未确认考核费用");
    out[xs.length]=Integer.parseInt(price);
    return out;
  }
  // Use the text printed on the item itself. The requested node must never vote
  // on the grade, otherwise a genuine recipe change would go unnoticed.
  static String materialTitle(Vision v,Ocr.Word title,List<Ocr.Word> words)throws Exception{
    String raw=GrowthStock.key(title.text);
    String stem=raw.startsWith("资质证明")?"资质证明":"";
    for(String job:Professions.JOBS)if(raw.startsWith(job+"核定牌"))stem=job+"核定牌";
    if(stem.isEmpty())return raw;
    String confirmed=printed(v,stem,words,title.box.left,title.box.centerY());
    if(confirmed==null)return "";
    if(confirmed.isEmpty()||raw.equals(confirmed))return raw;
    return reread(v,title,confirmed)?confirmed:"";
  }
  static String printed(Vision v,String stem,List<Ocr.Word> words,int left,int cy){
    boolean cert=stem.equals("资质证明");
    java.util.regex.Pattern pattern=java.util.regex.Pattern.compile(
        cert?"第([一二三四五1-5])次":"考核复杂程度为([一二三四五1-5])");
    String confirmed="";
    for(Ocr.Word w:words){
      int dy=w.box.centerY()-cy;
      if(dy<14*v.unitY()||dy>115*v.unitY()||w.box.left<left-30*v.unitX()||w.box.left>left+461*v.unitX())continue;
      String line=GrowthStock.key(w.text);
      if(!cert)for(String job:Professions.JOBS)
        if(line.contains("用于"+job+"器者")&&!stem.startsWith(job))return null;
      java.util.regex.Matcher m=pattern.matcher(line);
      if(!m.find())continue;
      int grade="一二三四五12345".indexOf(m.group(1))%5;
      String printed=stem+new String[]{"i","ii","iii","iv","v"}[grade];
      if(!confirmed.isEmpty()&&!confirmed.equals(printed))return null;
      confirmed=printed;
    }
    return confirmed;
  }
  static boolean reread(Vision v,Ocr.Word title,String confirmed)throws Exception{
    for(int pad:new int[]{0,23}){
      Rect box=new Rect(title.box);
      box.inset(-Math.round(4*v.unitX()),-Math.round(3*v.unitY()));
      box.right=title.box.right+Math.round(pad*v.unitX());
      if(box.intersect(Vision.ALL)&&confirmed.equals(GrowthStock.key(RoleLabel.line(v,box))))return true;
    }
    return false;
  }
  String material()throws Exception{
    List<Ocr.Word> words=r.v.words(Runner.ALL);
    MaterialCard card=MaterialCard.find(r.v,words);
    if(card==null&&!a.text("库存"))return "";
    Set<String> pool=new LinkedHashSet<>();
    JSONObject recipes=g.d.getJSONObject("recipes");
    for(Iterator<String> keys=recipes.keys();keys.hasNext();){
      String n=keys.next();pool.add(n);
      for(Iterator<String> it=recipes.getJSONObject(n).keys();it.hasNext();)pool.add(it.next());
    }
    pool.add("建立档案");
    for(String j:Professions.JOBS)for(String t:new String[]{"I","II","III","IV","V"})pool.add(j+"核定牌"+t);
    if(card!=null){
      String choice=card.resolve(r.v,words);
      if(choice!=null){
        if(!pool.contains(choice))return "";
        r.log("考核 · 图标与边框已核实 "+choice);
        return choice;
      }
    }
    if(card!=null&&!a.text("库存"))return "";
    for(Ocr.Word w:words){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<r.v.middleX(315)||x>r.v.middleX(705)||y<r.v.middleY(100)||y>r.v.middleY(345))continue;
      String seen=materialTitle(r.v,w,words);
      for(String k:pool)if(GrowthStock.key(k).equals(seen))return k;
    }
    return "";
  }
  JSONObject capture(int lv)throws Exception{
    g.check(node()==lv,"考核节点已变化");
    return capture(lv,centers(lv));
  }
  JSONObject capture(int lv,int[] xs)throws Exception{
    int[] q=costs(lv,false,xs);
    JSONObject data=new JSONObject();
    for(int i=0;i<xs.length;i++){
      g.check(lv==0?a.title("器者考核")&&a.text("解锁条件")&&!a.text("库存"):node()==lv,"考核页已变化");
      (lv==60?r.v.middle:r.v.east).click(a,xs[i],lv==60?400:446,625);
      String key=material();
      if(key.isEmpty()){r.sleep(230);r.shot();key=material();}
      g.check(!key.isEmpty()&&!data.has(key),"未读清 "+(lv==0?"技能或属性":lv+" 级")+"第 "+(i+1)+" 项材料名");
      data.put(key,q[i]);
      r.v.middle.click(a,1237,228,600);
    }
    g.check(Arrays.equals(q,costs(lv,false,xs)),"材料用量发生变化");
    data.put("冬谷币",q[q.length-1]);
    return data;
  }
  void verify(int lv)throws Exception{
    JSONObject expected=GrowthProject.actorNode(g.d,g.name,lv);
    int[] amounts=costs(lv,true);
    if(!GrowthData.agrees(expected,amounts)){
      JSONObject actual=capture(lv);
      GrowthData.remember(g,"m"+lv,actual);
      throw new Exception(lv+" 级用量变化，已更新材料资料，请重新核算");
    }
  }
  List<Point> candidates(int wanted)throws Exception{
    List<Point> options=new ArrayList<>();
    GamePanel map=r.v.west;
    int row=map.y(331);
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      int x=w.box.centerX(),y=map.localY(w.box.centerY());
      if(x<map.x(45)||x>r.v.rightX(1235))continue;
      if(wanted==60){
        if(Math.abs(y-372)<22&&w.text.contains("精研"))options.add(new Point(x,row));
        continue;
      }
      if(Math.abs(y-333)<22&&w.text.trim().equals(""+wanted))options.add(0,new Point(x,row));
      if(Math.abs(y-273)<19&&w.text.contains("待考")){
        int icon=x-Math.round(52*r.v.unitX());
        if(icon>=map.x(45))options.add(0,new Point(icon,row));
      }
      if(Math.abs(y-388)<14&&w.text.contains("突破上限"))options.add(new Point(x,row));
    }
    return options;
  }
  void locate(int lv)throws Exception{
    if(node()==lv)return;
    // The locked icons obscure the numerals. Use the map positions, always
    // requiring the opened panel to name the requested level.
    int[] levels={15,30,50,60,70,90,100,110};
    int[] centers={510,882,1261,1567,1875,2158,2458,2756};
    int index=Arrays.binarySearch(levels,lv);
    for(int step=0;step<8&&index>=0&&g.branches.map();step++){
      int shift=GrowthBranches.offset(r.v.west.sample());
      if(shift<0)break;
      int x=centers[index]-shift;
      if(x>=82&&x<=1180){
        r.v.west.click(a,x,331,1010);
        g.check(node()==lv,"未确认 "+lv+" 级考核节点");
        return;
      }
      r.listDrag(()->a.title("器者考核")&&node()==0&&!a.text("解锁条件"),x>1180?930:346,426,x>1180?346:930,426,1000);
      r.sleep(970);r.shot();
    }
    for(int page=0;page<10;page++){
      g.check(a.title("器者考核")&&!a.text("库存")&&node()==0,"未确认考核图");
      Set<Integer> tried=new HashSet<>();
      for(Point p:candidates(lv)){
        if(!tried.add(p.x/30))continue;
        if(!a.title("器者考核")||node()!=0||a.text("解锁条件"))break;
        a.click(p.x,p.y,830);
        if(node()==lv)return;
        if(a.text("解锁条件")||node()!=0)r.v.middle.click(a,1218,193,530);
        if(node()!=0&&node()!=60)r.v.west.click(a,380,660,580);
      }
      g.check(a.title("器者考核")&&node()==0&&!a.text("解锁条件"),"未确认返回考核图");
      boolean reverse=page>=5;
      r.listDrag(()->a.title("器者考核")&&node()==0&&!a.text("解锁条件"),reverse?425:905,420,reverse?905:425,420,810);
      r.sleep(940);r.shot();
    }
    throw new Exception("未找到 "+lv+" 级节点");
  }
  boolean precisionMet(int y)throws Exception{
    if(node()!=60)return false;
    // The game stamps fulfilled conditions in red. Detect the stamp even
    // when its tiny white text is omitted by full-screen OCR.
    int ink=0;
    for(int j=y-13;j<=y+13;j++)for(int x=1044;x<1127;x++){
      int c=r.v.middle.pixel(x,j);
      if(Color.red(c)>99&&Color.red(c)>Color.green(c)*1.7&&Color.red(c)>Color.blue(c)*1.8)ink++;
    }
    return ink>780;
  }
  void readPath()throws Exception{readPath(false);}
  void readPath(boolean update)throws Exception{
    if(g.mode!=0||g.level>g.goal)return;
    List<Integer> want=new ArrayList<>();
    for(int lv:GrowthData.MAIN){
      JSONObject row=GrowthProject.actorNode(g.d,g.name,lv);
      if(update?row==null&&(lv==60?!g.studied:lv>=g.level):
          lv==60?g.precisionPending():lv>=g.cap&&GrowthBranches.breakNeeded(lv,g.goal))want.add(lv);
    }
    g.actor();
    g.check(a.exact("考核",978,203,48,24)!=null,"未确认考核入口");
    a.press("考核",978,203,48,24,1150);
    g.check(g.branches.map(),"未进入考核图");
    // Scan the attribute/skill row from left to right. A target beyond the
    // current level cannot already be unlocked. Only missing data needs a popup.
    g.branches.read(update);
    for(int lv:want){
      JSONObject row=GrowthProject.actorNode(g.d,g.name,lv);
      if(row==null||lv==60&&!update){
        r.progress(g.name+" · 复核 "+lv+" 级");
        locate(lv);
        if(lv==60&&!update)g.check(precisionMet(315),"精研品级条件尚未确认，请先检查焕彰进修");
        if(row==null||!GrowthData.agrees(row,costs(lv,false))){
          row=capture(lv);
          GrowthData.remember(g,"m"+lv,row);
        }
        (lv==60?r.v.middle:r.v.west).click(a,lv==60?1225:382,lv==60?221:657,690);
        g.check(g.branches.map(),"未返回考核图");
      }
      g.liveCosts.append(lv).append(lv==60?" 级精研":" 级考核").append("　").append(GrowthProject.materials(row)).append("\n");
    }
    if(update){
      new FavorBook(r).back();
      g.check(a.title("器者")&&a.guest(g.name),"补录后未返回原器者");
    }else r.home();
  }
}
