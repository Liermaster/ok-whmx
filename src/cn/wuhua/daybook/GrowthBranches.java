package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;
import org.json.*;

/** The map scrolls horizontally. Fit the diamond row, then verify each opened
 * panel by branch, required level and state before reading or submitting it. */
final class GrowthBranches {
  static final int[] LEVEL={1,10,15,20,30,40,50,60,70,90,100,110};
  static final int[] UP={205,392,578,765,953,1148,1344,1635,1948,2224};
  static final int[] DOWN={175,361,547,734,925,1138,1326,1597,1905,2203,2501,2799};
  static final String[] ATTR={"攻击","生命","物防","素防","攻击","生命","物防","素防","攻击","生命","攻击","生命"};
  final GrowthRun g;
  final WeeklyActions a;
  final Runner r;
  final Map<Integer,JSONObject> pending=new LinkedHashMap<>();

  GrowthBranches(GrowthRun g){this.g=g;a=g.a;r=g.r;}
  static boolean breakNeeded(int lv,int target){
    return lv<target||lv==target&&(lv==15||lv==30||lv==50||lv==70||lv==90);
  }
  static String choice(JSONObject p,int target){
    if(target>=111)return " · 最后一格"+(p.optBoolean("growLife120")?"点亮":"跳过");
    if(target>=90&&target<=100)return " · 90 级生命"+(p.optBoolean("growLife90")?"点亮":"跳过");
    return "";
  }
  static List<Integer> selected(JSONObject p,int target){
    List<Integer> nodes=new ArrayList<>();
    for(int i=0;i<LEVEL.length&&LEVEL[i]<=target;i++){
      if(i<UP.length)nodes.add(i*2);
      if(i==9&&target<=100&&!p.optBoolean("growLife90"))continue;
      if(i==10&&target<=100)continue;
      if(i==11&&(target<=110||!p.optBoolean("growLife120")))continue;
      nodes.add(i*2+1);
    }
    return nodes;
  }
  static String label(int id){
    return LEVEL[id/2]+" 级"+(id%2==0?"技能":ATTR[id/2]+"强化");
  }
  static int x(int id){return (id%2==0?UP:DOWN)[id/2];}
  static int offset(int[] p){
    // Sample both sloping edges below the centre. No dependency on the icon,
    // lock, portrait, current level or the animated notification above it.
    int[] score=new int[1280];
    for(int x=50;x<1230;x++){
      int s=0;
      for(int h=10;h<=34;h+=6){
        int pos=(508+h)*1280+x;
        s+=StockShelf.light(p[pos+57-h])+StockShelf.light(p[pos-57+h])
           -StockShelf.light(p[pos+41-h])-StockShelf.light(p[pos-41+h]);
      }
      score[x]=Math.min(1100,s);
    }
    int fit=0,shift=-1;
    for(int i=0;i<=1968;i++){
      int n=0,value=0;
      for(int at:DOWN){
        int x=at-i;
        if(x<50||x>=1230)continue;
        int peak=0;
        for(int j=x-6;j<=x+6;j++)peak=Math.max(peak,score[j]);
        if(peak>=535){n++;value+=peak;}else value-=1060;
      }
      // The final four diamonds have the same spacing. The top row ends
      // at 90 and disambiguates views where the leftmost diamond is cropped.
      if(n>=3){
        for(int top:UP){
          int x=top-i;
          if(x<57||x>=1223)continue;
          int dark=0;
          for(int y=146;y<=190;y+=6)for(int dx=-35;dx<=35;dx+=5)
            if(StockShelf.light(p[1280*y+x+dx])<138)dark++;
          value+=dark>17?95:-480;
        }
      }
      if(n>=3&&value>fit){fit=value;shift=i;}
    }
    return fit>=1870?shift:-1;
  }
  boolean map()throws Exception{
    return a.title("器者考核")&&!a.text("解锁条件")&&!a.text("库存");
  }
  void open(int id)throws Exception{
    for(int step=0;step<10;step++){
      g.check(map(),"未确认考核图");
      int shift=offset(r.v.pixels);
      if(shift<0){r.sleep(700);r.shot();shift=offset(r.v.pixels);}
      g.check(shift>=0&&map(),"未识别考核图的属性行");
      int x=x(id)-shift;
      if(x>=75&&x<=1180){
        a.click(x,id%2==0?169:508,1030);
        verifyPanel(id);
        return;
      }
      boolean left=x>1180;
      r.drag(left?930:346,426,left?346:930,426,1000);
      r.sleep(980);r.shot();
    }
    throw new Exception("未定位 "+label(id));
  }
  String area(int x,int y,int dx,int dy)throws Exception{
    StringBuilder result=new StringBuilder();
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(Math.abs(w.box.centerX()-x)<dx&&Math.abs(w.box.centerY()-y)<dy)
        result.append(RoleLabel.key(w.text));
    }
    return result.toString().replace("強化","强化");
  }
  void verifyPanel(int id)throws Exception{
    String title=area(1100,94,145,18);
    boolean branch=id%2==0?(title.contains("被动")||title.contains("绝技")||title.contains("职业")||title.contains("普攻")):
        title.equals(ATTR[id/2]+"强化");
    String level=area(1010,292,87,15);
    if(!level.matches(".*等级达到[0-9]+$"))level=RoleLabel.at(r.v,1010,293,138,30);
    g.check(a.title("器者考核")&&a.text("解锁条件")&&!a.text("库存")&&branch&&
        level.equals("等级达到"+LEVEL[id/2]),"未确认 "+label(id)+" · "+title+" "+level);
  }
  boolean passed()throws Exception{
    String stamp=area(1100,522,85,64);
    return stamp.contains("通过")&&!a.text("未解锁")&&a.exact("考核",1105,604,73,19)==null;
  }
  int[] columns()throws Exception{
    // The first material may be a card, a badge or an archive. Locate it
    // from the left, avoiding a neighbouring icon if OCR missed a ratio.
    for(int count=4;count>0;count--){
      int[] xs=count==4?GrowthAudit.centers(90):new int[count];
      if(count<4)for(int j=0;j<count;j++)xs[j]=1098+41*(2*j-count+1);
      int lit=0;
      for(int y=419;y<477;y++)for(int x=xs[0]-17;x<xs[0]+4;x++)
        if(StockShelf.light(r.v.pixels[y*1280+x])>93)lit++;
      if(lit>172)return xs;
    }
    throw new Exception("未读出材料栏");
  }
  boolean ready()throws Exception{
    int red=0;
    for(int y=590;y<=618;y+=3)for(int x=985;x<1227;x+=5){
      int c=r.v.pixels[y*1280+x];
      if(android.graphics.Color.red(c)>100&&android.graphics.Color.red(c)>android.graphics.Color.green(c)*1.65)red++;
    }
    return red>250&&!a.text("未达成")&&!a.text("未解锁")&&a.exact("考核",1105,606,71,20)!=null;
  }
  void read()throws Exception{
    pending.clear();
    for(int id:selected(r.p,g.goal)){
      r.progress(g.name+" · 核算 "+label(id));
      open(id);
      if(!passed()){
        JSONObject row=g.audit.capture(0,columns());
        verifyPanel(id);
        pending.put(id,row);
        g.liveCosts.append(label(id)).append("　").append(GrowthProject.materials(row)).append("\n");
      }
      a.click(310,653,660);
    }
  }
  void include(GrowthPlan plan)throws Exception{
    for(JSONObject row:pending.values())for(Iterator<String> it=row.keys();it.hasNext();){
      String key=it.next();GrowthPlan.add(plan.need,key,row.getInt(key));
    }
  }
  void apply()throws Exception{
    if(pending.isEmpty())return;
    g.actor();
    g.check(a.exact("考核",978,203,48,24)!=null,"未确认考核入口");
    a.click(978,203,1240);
    for(Map.Entry<Integer,JSONObject> item:pending.entrySet()){
      int id=item.getKey();
      r.progress(g.name+" · 点亮 "+label(id));
      open(id);
      if(!passed()){
        JSONObject planned=item.getValue();
        int[] xs=columns();
        JSONObject actual=g.audit.capture(0,xs);
        verifyPanel(id);
        g.check(planned.length()==actual.length(),"材料栏已变化");
        for(Iterator<String> it=planned.keys();it.hasNext();){
          String key=it.next();
          g.check(planned.getInt(key)==actual.optInt(key,-1),label(id)+" 所需材料已变化");
        }
        g.audit.costs(0,true,xs);
        g.check(ready(),label(id)+" 前置未完成");
        Point confirm=a.exact("考核",1105,606,71,20);
        g.check(confirm!=null,"未找到考核按钮");
        a.submit(confirm);
        a.afterUpgrade(false);
        if(!map())a.click(310,653,660);
        open(id);
        g.check(passed(),label(id)+" 结果未确认，未重复提交");
      }
      a.click(310,653,660);
    }
    r.home();
  }
}
