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
  int visible(int id)throws Exception{
    for(int step=0;step<10;step++){
      g.check(map(),"未确认考核图");
      int shift=offset(r.v.west.sample());
      if(shift<0){r.sleep(700);r.shot();shift=offset(r.v.west.sample());}
      g.check(shift>=0&&map(),"未识别考核图的属性行");
      int x=x(id)-shift;
      if(x>=75&&x<=1180){
        return x;
      }
      boolean left=x>1180;
      r.listDrag(this::map,left?930:346,426,left?346:930,426,1000);
      r.sleep(980);r.shot();
    }
    throw new Exception("未定位 "+label(id));
  }
  void open(int id)throws Exception{
    int x=visible(id);
    r.v.west.click(a,x,id%2==0?169:508,910);
    verifyPanel(id);
  }
  // Bright teal active badges and dim locked badges use the same backgrounds
  // across skills. Read the panel if the colour or map alignment is ambiguous.
  static int state(int[] pixels,int x,int y){
    int teal=0,light=0,dark=0;
    for(int j=-24;j<=24;j+=2)for(int i=-24;i<=24;i+=2){
      if(Math.abs(i)+Math.abs(j)>29)continue;
      int c=pixels[(y+j)*1280+x+i],r=c>>16&255,g=c>>8&255,b=c&255;
      if(g>=74&&b>68&&g>r+23)teal++;
      if(Math.min(r,Math.min(g,b))>195)light++;
      if(Math.max(r,Math.max(g,b))<125)dark++;
    }
    if(teal>57&&light>=20&&dark>=28&&dark<300)return 1;
    if(teal<12&&light<9&&dark>144||dark>336&&teal<55)return 0;
    return -1;
  }
  String area(int x,int y,int dx,int dy)throws Exception{
    StringBuilder result=new StringBuilder();
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(r.v.east.near(w,x,y,dx-1,dy-1))
        result.append(RoleLabel.key(w.text));
    }
    return result.toString().replace("強化","强化");
  }
  void verifyPanel(int id)throws Exception{
    String title=area(1100,94,145,18);
    boolean branch=id%2==0?(title.contains("被动")||title.contains("绝技")||title.contains("职业")||title.contains("普攻")||title.contains("常击")):
        title.equals(ATTR[id/2]+"强化");
    String level=area(1010,292,87,15);
    if(!level.matches(".*等级达到[0-9]+$"))level=r.v.east.line(1010,293,138,30);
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
        if(StockShelf.light(r.v.east.pixel(x,y))>93)lit++;
      if(lit>172)return xs;
    }
    throw new Exception("未读出材料栏");
  }
  boolean ready()throws Exception{
    int red=0;
    for(int y=590;y<=618;y+=3)for(int x=985;x<1227;x+=5){
      int c=r.v.east.pixel(x,y);
      if(android.graphics.Color.red(c)>100&&android.graphics.Color.red(c)>android.graphics.Color.green(c)*1.65)red++;
    }
    return red>250&&!a.text("未达成")&&!a.text("未解锁")&&a.exact("考核",1105,606,71,20)!=null;
  }
  void read()throws Exception{read(false);}
  void read(boolean update)throws Exception{
    pending.clear();
    int shift=-1;
    List<Integer> ids=selected(r.p,g.goal);
    if(update&&!ids.contains(23))ids.add(23);
    for(int id:ids){
      JSONObject row=GrowthData.branch(g.d,g.name,id);
      if(update&&row!=null)continue;
      boolean open=row==null,passed=false;
      if(LEVEL[id/2]<=g.level||update){
        if(shift<0||x(id)-shift<75||x(id)-shift>1180){
          int center=visible(id);shift=x(id)-center;
        }
        int status=state(r.v.west.sample(),x(id)-shift,id%2==0?169:508);
        if(status==1)continue;
        open|=status<0;
      }
      if(open){
        r.progress(g.name+" · "+(row==null?"补录 ":"确认 ")+label(id));
        open(id);
        passed=passed();
        if(!passed){
          int[] xs=columns();
          if(!GrowthData.agrees(row,g.audit.costs(0,false,xs))){
            row=g.audit.capture(0,xs);
            verifyPanel(id);
            GrowthData.remember(g,"b"+id,row);
          }
        }
        r.v.west.click(a,310,653,660);
        g.check(map(),"未返回考核图");shift=-1;
      }
      if(!passed&&!update){
        pending.put(id,row);
        g.liveCosts.append(label(id)).append("　").append(GrowthProject.materials(row)).append("\n");
      }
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
    a.press("考核",978,203,48,24,1240);
    for(Map.Entry<Integer,JSONObject> item:pending.entrySet()){
      int id=item.getKey();
      r.progress(g.name+" · 点亮 "+label(id));
      open(id);
      if(!passed()){
        JSONObject planned=item.getValue();
        int[] xs=columns();
        int[] amounts=g.audit.costs(0,true,xs);
        if(!GrowthData.agrees(planned,amounts)){
          JSONObject actual=g.audit.capture(0,xs);
          verifyPanel(id);
          GrowthData.remember(g,"b"+id,actual);
          throw new Exception(label(id)+" 用量有变化，已更新材料资料，请重新核算");
        }
        g.check(ready(),label(id)+" 前置未完成");
        Point confirm=a.exact("考核",1105,606,71,20);
        g.check(confirm!=null,"未找到考核按钮");
        MaterialLedger receipt=a.change(confirm,label(id),MaterialLedger.cost(planned));
        a.afterUpgrade(false);
        if(!map())r.v.west.click(a,310,653,660);
        open(id);
        g.check(passed(),label(id)+" 结果未确认，未重复提交");
        receipt.confirmed();
      }
      r.v.west.click(a,310,653,660);
    }
    r.home();
  }
}
