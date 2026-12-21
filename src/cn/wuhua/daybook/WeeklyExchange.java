package cn.wuhua.daybook;

import android.graphics.*;
import java.text.Normalizer;
import java.util.*;

final class WeeklyExchange {
  final WeeklyActions a;
  final Runner r;
  WeeklyExchange(WeeklyActions a){this.a=a;r=a.r;}
  // The exchange has a back arrow but no home icon. Its title and tab
  // remain visible behind the material picker, so reject that overlay.
  static Point returnButton(Runner r)throws Exception{
    WeeklyActions page=new WeeklyActions(r);
    if(!page.title("物质交换机")||page.exact("道具分页",287,103,49,20)==null
        ||page.text("本次合成所需材料"))return null;
    if(page.exact("合成",878,667,44,18)==null&&page.exact("合成",1049,667,44,18)==null
        &&!page.text("请添加材料"))return null;
    return r.pageBack();
  }
  static String recipe(String s){
    return Vision.norm(Normalizer.normalize(s,Normalizer.Form.NFKC)).replace('l','i').replace('×','*');
  }
  int row(String name)throws Exception{
    String expected=recipe(name)+"*1";
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x>=r.v.leftX(135)&&x<r.v.leftX(350)&&y>r.v.middleY(148)&&y<r.v.middleY(685)&&recipe(w.text).equals(expected))return y;
    }
    return -1;
  }
  boolean active(String name)throws Exception{
    if(!a.title("物质交换机"))return false;
    int y=row(name);
    if(y<0)return false;
    int pixel=r.v.pixels[(y+Math.round(9*r.v.unitY()))*1280+r.v.leftX(384)];
    return Color.red(pixel)>165&&Color.green(pixel)>151&&Color.blue(pixel)>120;
  }
  int[] amount()throws Exception{
    String t=a.label(878,599,40,19);
    if(!t.matches("[0-9]{1,4}/[0-9]{1,5}"))return null;
    String[] n=t.split("/");
    return new int[]{Integer.parseInt(n[0]),Integer.parseInt(n[1])};
  }
  // The material picker adds a separate reset button. OCR alone also finds
  // the disabled button beneath that dialog, so verify both sides of the fill.
  boolean enabled(int cx,int cy){
    for(int sign:new int[]{-1,1}){
      int red=0;
      for(int i=42;i<=105;i+=7)for(int j=-15;j<=15;j+=5){
        int X=cx+Math.round(sign*i*r.v.unitX()),Y=cy+Math.round(j*r.v.unitY());
        if(!Vision.ALL.contains(X,Y))return false;
        int c=r.v.pixels[Y*1280+X];
        if(Color.red(c)>105&&Color.red(c)-Color.green(c)>55&&Color.red(c)-Color.blue(c)>50)red++;
      }
      if(red<44)return false;
    }
    return true;
  }
  Point action()throws Exception{
    if(!a.title("物质交换机")||a.text("请添加材料")||a.text("本次合成所需材料"))return null;
    Point found=null;
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(!"合成".equals(RoleLabel.key(w.text)))continue;
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<r.v.middleX(828)||Math.abs(y-r.v.footer.y(667))>24||!enabled(x,y))continue;
      if(found!=null)return null;
      found=new Point(x,y);
    }
    if(found!=null)return found;
    for(int cx:new int[]{878,1049}){
      Point p=r.v.footer.at(cx,667);
      if(!enabled(p.x,p.y)||!"合成".equals(RoleLabel.at(r.v,p.x,p.y,100,35)))continue;
      if(found!=null)return null;
      found=p;
    }
    return found;
  }
  Point confirmed(String name,int need)throws Exception{
    int[] n=amount();
    a.require(active(name)&&n!=null&&need>0&&n[0]==need&&n[1]>=need,"合成件数或配方不符");
    return action();
  }
  static final class Option {
    final int x,stock,cost;
    final String label;
    Option(int x,int stock,int cost,String label){this.x=x;this.stock=stock;this.cost=cost;this.label=label;}
  }
  final List<Option> chosen=new ArrayList<>();
  Point option(String name,int x)throws Exception{
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(Math.abs(w.box.centerX()-x)<42*r.v.unitX()&&Math.abs(w.box.centerY()-r.v.middleY(439))<19*r.v.unitY()
          &&name.equals(RoleLabel.key(w.text)))return new Point(w.box.centerX(),w.box.centerY());
    }
    return null;
  }
  void chooseMaterials(int need)throws Exception{
    r.v.east.click(a,706,403,760);
    a.require(a.text("本次合成所需材料")&&a.text("0/2"),"未确认合成材料列表");
    List<Option> options=new ArrayList<>();
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(!RoleLabel.key(w.text).equals("选择")||Math.abs(w.box.centerY()-r.v.middleY(439))>19)continue;
      int x=w.box.centerX(),y=w.box.centerY();
      int idx=Math.round((r.v.middle.localX(x)-250)/156f);
      int slot=r.v.middleX(250+156*idx);
      if(Math.abs(slot-x)<=3)x=slot;
      String s="",label="";
      for(Ocr.Word near:r.v.words(Runner.ALL)){
        if(Math.abs(x-near.box.centerX())>60*r.v.unitX())continue;
        int gap=y-near.box.centerY();
        if(Math.abs(gap-52*r.v.unitY())<20&&near.text.contains("/"))s=RoleLabel.key(near.text);
        if(Math.abs(gap-214*r.v.unitY())<18)label=RoleLabel.key(near.text);
      }
      if(!s.matches("[0-9]{1,6}/[0-9]{1,3}"))continue;
      String[] pair=s.split("/");
      int stock=Integer.parseInt(pair[0]),cost=Integer.parseInt(pair[1]);
      if(cost>0&&stock>=cost*need)options.add(new Option(x,stock,cost,label));
    }
    a.require(options.size()>=2,"可用材料不足");
    options.sort((x,y)->Integer.compare(y.stock/y.cost,x.stock/x.cost));
    for(int i=0;i<2;i++){
      Option selected=options.get(i);
      int x=selected.x;
      a.require(option("选择",x)!=null,"材料选项变动");
      a.click(x,r.v.middleY(439),430);
      a.require(a.text("本次合成所需材料")&&a.text((i+1)+"/2")&&option("取消",x)!=null,"未确认已选材料");
      chosen.add(selected);
    }
    r.v.middle.click(a,858,562,750);
  }
  void ingredients(String key,int cost,int need,Map<String,Integer> delta)throws Exception{
    String[] possible=GrowthPlan.alternatives(key);
    Map<String,Integer> observed=new LinkedHashMap<>();
    for(Option selected:chosen){
      a.require(selected.cost==cost,"可选材料需求变化，未合成");
      for(String item:possible)if(recipe(item).equals(recipe(selected.label)))observed.put(item,selected.stock);
    }
    if(observed.size()!=2){
      for(String item:possible)delta.put(item,0);
      return;
    }
    // Either order is valid. The chosen stocks and the displayed total costs
    // must agree before recording a precise deduction.
    List<String> expected=new ArrayList<>();
    for(int stock:observed.values())expected.add(stock+"/"+(cost*need));
    for(int x:new int[]{710,1043}){
      String amount=a.label(x,454,55,19);
      if(!amount.matches("[0-9]{1,6}/[0-9]{1,5}")){
        for(String item:possible)delta.put(item,0);
        return;
      }
      a.require(expected.remove(amount),"所选材料库存或合成消耗有变化，未合成");
    }
    MaterialLedger.observe(MaterialLedger.stock(r),observed);
    for(String item:observed.keySet())delta.put(item,-cost*need);
  }
  MaterialLedger make(String name,int need)throws Exception{
    chosen.clear();
    a.require(need>0&&need<=20,"合成件数超出本批范围");
    a.require(a.title("物质交换机")&&a.text("道具分页"),"未确认物质交换机");
    String group=name.contains("核定牌")?"核定牌":"材料";
    if(a.exact(group,132,102,45,19)==null){
      a.press("道具分页",287,103,49,20,480);
      Point type=a.exact(group,288,group.equals("材料")?200:151,48,20);
      a.require(type!=null,"未找到 "+group+" 分类");
      a.click(type.x,type.y,730);
    }
    for(int i=0;i<16;i++){
      a.require(a.title("物质交换机")&&a.exact(group,132,102,45,19)!=null,"合成分类已变化");
      int y=row(name);
      if(y>=0){
        if(!active(name))a.require(ViewEntry.open(r,"合成配方 · "+name,new Point(r.v.leftX(220),y),570,()->{
          if(!a.title("物质交换机")||a.exact(group,132,102,45,19)==null||!a.text("道具分页"))return null;
          int at=row(name);
          return at<0?null:new Point(r.v.leftX(220),at);
        },()->active(name),false),"未能打开配方 "+name);
        break;
      }
      r.listDrag(()->a.title("物质交换机")&&a.text("道具分页"),r.v.leftX(270),r.v.middleY(590),r.v.leftX(270),r.v.middleY(234),715);r.sleep(860);r.shot();
    }
    a.require(active(name),"未确认已选配方 "+name);
    if(a.text("请添加材料"))chooseMaterials(need);
    int expected=1;
    for(int i=0;i<=20;i++){
      int[] n=amount();
      a.require(active(name)&&n!=null&&n[0]==expected&&n[1]>=need,"合成配方、可用数量或材料不符");
      r.progress(name+" · 合成数量 "+n[0]+"/"+need);
      if(n[0]==need)break;
      int inc=need-expected>=10?10:1;
      expected+=inc;
      r.v.east.click(a,inc==10?1068:1008,599,390);
    }
    Point go=null,last=null;
    String primary=a.label(878,147,55,19);
    for(int attempt=0;attempt<3;attempt++){
      r.sleep(attempt==0?300:220);r.shot();
      Point next=confirmed(name,need);
      if(next!=null&&last!=null&&Math.abs(next.x-last.x)<=12&&Math.abs(next.y-last.y)<=8){go=next;break;}
      last=next;
    }
    a.require(go!=null,"未确认可用的合成按钮，未提交");
    Map<String,Integer> delta=new LinkedHashMap<>();
    delta.put(name,need);
    org.json.JSONObject cost=r.store.asset("growth.json").getJSONObject("recipes").optJSONObject(name);
    if(cost!=null)for(Iterator<String> it=cost.keys();it.hasNext();){
      String k=it.next();
      if(k.startsWith("任意考核素材")){
        ingredients(k,cost.getInt(k),need,delta);
      }else{
        int total=need*cost.getInt(k);
        if(name.startsWith("资质证明")&&k.startsWith("资质证明")&&primary.matches("[0-9]{1,6}/[0-9]{1,4}")
            &&primary.equals(a.label(878,147,55,19))){
          String[] q=primary.split("/");
          int stock=Integer.parseInt(q[0]);
          a.require(stock>=total&&Integer.parseInt(q[1])==total,"资质证明材料数量与配方不符，未提交");
          MaterialLedger.observe(MaterialLedger.stock(r),Collections.singletonMap(k,stock));
        }
        delta.put(k,-total);
      }
    }
    r.log("合成 · "+name+" ×"+need+" · 已核对配方与件数");
    r.progress(name+" · 提交合成，等待结果");
    MaterialLedger receipt=r.change(go,"合成",delta,null);
    for(int wait=0;wait<8;wait++){
      r.sleep(wait==0?890:330);r.shot();
      if(r.rewardVisible()){
        receipt.confirmed();r.dismissReward();return null;
      }
    }
    // Never retry a spending click. Weekly progress is checked separately.
    r.log("合成 · 未见物资回执，保留待核对记录，本批不重复提交");
    return receipt;
  }
}
