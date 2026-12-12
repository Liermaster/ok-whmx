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
      int v=StockShelf.light(r.v.pixels[1280*y+x]);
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
    int[] out=new int[xs.length+1];
    for(int i=0;i<xs.length;i++){
      int y=lv==60?456:502;
      int[] pair=null;
      for(Ocr.Word w:r.v.words(Runner.ALL)){
        if(Math.abs(w.box.centerX()-xs[i])>32||Math.abs(w.box.centerY()-y)>12)continue;
        pair=GrowthRun.ratio(RoleLabel.key(w.text));
        if(pair!=null)break;
      }
      if(pair==null)pair=GrowthRun.ratio(RoleLabel.at(r.v,xs[i],y,79,26));
      g.check(pair!=null&&pair[1]>0&&pair[1]<100,"未读清 "+stage+"第 "+(i+1)+" 项用量");
      if(enough)g.check(pair[0]>=pair[1],lv+" 级材料不足");
      out[i]=pair[1];
    }
    String price=lv==60?a.label(863,546,39,14):a.label(1125,560,38,12);
    g.check(price.matches("[1-9][0-9]{3,5}"),"未确认考核费用");
    out[xs.length]=Integer.parseInt(price);
    return out;
  }
  String material()throws Exception{
    if(!a.text("库存"))return "";
    Set<String> pool=new LinkedHashSet<>();
    JSONObject recipes=g.d.getJSONObject("recipes");
    for(Iterator<String> keys=recipes.keys();keys.hasNext();){
      String n=keys.next();pool.add(n);
      for(Iterator<String> it=recipes.getJSONObject(n).keys();it.hasNext();)pool.add(it.next());
    }
    pool.add("建立档案");
    for(String j:Professions.JOBS)for(String t:new String[]{"I","II","III","IV","V"})pool.add(j+"核定牌"+t);
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<315||x>705||y<100||y>345)continue;
      for(String k:pool)if(GrowthStock.key(k).equals(GrowthStock.key(w.text)))return k;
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
      a.click(xs[i],lv==60?400:446,625);
      String key=material();
      g.check(!key.isEmpty()&&!data.has(key),"未读清 "+(lv==0?"技能或属性":lv+" 级")+"第 "+(i+1)+" 项材料名");
      data.put(key,q[i]);
      a.click(1237,228,600);
    }
    g.check(Arrays.equals(q,costs(lv,false,xs)),"材料用量发生变化");
    data.put("冬谷币",q[q.length-1]);
    return data;
  }
  void verify(int lv)throws Exception{
    JSONObject expected=lv==60?g.d.getJSONObject("precision").getJSONObject(g.name)
        :g.d.getJSONObject("roles").getJSONArray(g.name).getJSONObject(index(lv));
    int[] amounts=costs(lv,true);
    g.check(amounts.length==expected.length(),"材料种类数不符");
    int i=0;
    for(Iterator<String> it=expected.keys();it.hasNext();){
      String key=it.next();
      g.check(amounts[i++]==expected.getInt(key),lv+" 级 "+key+" 用量有变化，未提交");
    }
  }
  List<Point> candidates(int wanted)throws Exception{
    List<Point> options=new ArrayList<>();
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<45||x>1235)continue;
      if(wanted==60){
        if(Math.abs(y-372)<22&&w.text.contains("精研"))options.add(new Point(x,331));
        continue;
      }
      if(Math.abs(y-333)<22&&w.text.trim().equals(""+wanted))options.add(0,new Point(x,331));
      if(Math.abs(y-273)<19&&w.text.contains("待考"))options.add(0,new Point(x-52,331));
      if(Math.abs(y-388)<14&&w.text.contains("突破上限"))options.add(new Point(x,331));
    }
    if(wanted!=60)options.add(new Point(502,331));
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
      int shift=GrowthBranches.offset(r.v.pixels);
      if(shift<0)break;
      int x=centers[index]-shift;
      if(x>=82&&x<=1180){
        a.click(x,331,1010);
        g.check(node()==lv,"未确认 "+lv+" 级考核节点");
        return;
      }
      r.drag(x>1180?930:346,426,x>1180?346:930,426,1000);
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
        if(a.text("解锁条件")||node()!=0)a.click(1218,193,530);
        if(node()!=0&&node()!=60)a.click(380,660,580);
      }
      g.check(a.title("器者考核")&&node()==0&&!a.text("解锁条件"),"未确认返回考核图");
      boolean reverse=page>=5;
      r.drag(reverse?425:905,420,reverse?905:425,420,810);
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
      int c=r.v.pixels[1280*j+x];
      if(Color.red(c)>99&&Color.red(c)>Color.green(c)*1.7&&Color.red(c)>Color.blue(c)*1.8)ink++;
    }
    return ink>780;
  }
  void readPath()throws Exception{
    if(g.mode!=0||g.level>g.goal)return;
    JSONObject roles=g.d.getJSONObject("roles"),precision=g.d.getJSONObject("precision");
    JSONArray steps=roles.optJSONArray(g.name);
    if(steps==null){steps=new JSONArray();roles.put(g.name,steps);}
    List<Integer> want=new ArrayList<>();
    for(int lv:GrowthPlan.HERO){
      if(lv==70&&g.precisionPending())want.add(60);
      if(lv>=g.cap&&GrowthBranches.breakNeeded(lv,g.goal))want.add(lv);
    }
    g.actor();
    g.check(a.exact("考核",978,203,48,24)!=null,"未确认考核入口");
    a.click(978,203,1240);
    for(int lv:want){
      r.progress(g.name+" · 读取 "+lv+" 级材料");
      locate(lv);
      if(lv==60)g.check(precisionMet(315),"精研品级条件尚未确认，请先检查焕彰进修");
      JSONObject row=capture(lv);
      String step=lv+(lv==60?" 级精研":" 级考核")+"　"+GrowthProject.materials(row);
      g.liveCosts.append(step).append("\n");
      r.log(g.name+" · "+step);
      if(lv==60)precision.put(g.name,row);else steps.put(index(lv),row);
      a.click(lv==60?1225:382,lv==60?221:657,690);
    }
    g.branches.read();
    r.home();
  }
}
