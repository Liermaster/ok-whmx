package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

final class WeeklyEquipment {
  final WeeklyActions a;
  final Runner r;
  WeeklyEquipment(WeeklyActions a){this.a=a;r=a.r;}
  boolean inventory()throws Exception{
    return a.title("物资库")&&(a.text("装备筛选")||a.exact("装备",145,98,40,23)!=null)&&!a.text("装备分解")&&a.exact("分解",1213,85,33,16)!=null;
  }
  boolean choosing()throws Exception{
    return a.title("物资库")&&a.text("装备分解")&&a.text("快速选择")&&a.text("凌级装备");
  }
  boolean selected(int x,int y){
    return border(x,y,57,198);
  }
  boolean border(int x,int y,int dx,int threshold){
    for(int side:new int[]{-1,1}){
      int cnt=0;
      for(int j=-18;j<=18;j+=3){
        int Y=y+Math.round(j*r.v.unitY());
        for(int i=dx-3;i<=dx+3;i++){
          int X=x+Math.round(side*i*r.v.unitX());
          if(!Vision.ALL.contains(X,Y))return false;
          int c=r.v.pixels[Y*1280+X],g=Color.green(c),b=Color.blue(c);
          if(Color.red(c)<90&&Math.min(g,b)>=threshold&&Math.min(g,b)-Color.red(c)>65&&Math.abs(g-b)<40){cnt++;break;}
        }
      }
      if(cnt<9)return false;
    }
    return true;
  }
  boolean blue(int x,int y){
    return border(x,y,51,113)&&!selected(x,y);
  }
  boolean fresh(int x,int y)throws Exception{
    String lv=RoleLabel.at(r.v,x+Math.round(33*r.v.unitX()),y-Math.round(41*r.v.unitY()),53,25);
    return lv.matches("lv\\.?1");
  }
  List<Point> candidates()throws Exception{
    List<Point> safe=new ArrayList<>();
    if(!choosing())return safe;
    // Crop out the selection bar before detecting rows. Its shadow can
    // otherwise merge with the last row and move the level crop off the card.
    int bottom=0;
    for(Ocr.Word w:r.v.words(Vision.ALL))if(w.text.contains("快速选择")){
      if(bottom!=0)return safe;
      bottom=r.v.middle.localY(w.box.centerY())-20;
    }
    if(bottom<200||bottom>690)return safe;
    StockShelf.Page grid=new StockShelf(r.svc).page(r.v,-1,Collections.emptyList(),bottom);
    for(List<StockShelf.Cell> row:grid.rows)for(StockShelf.Cell c:row){
      int x=c.x,y=r.v.middleY(c.y);
      if(c.y+32>=bottom)continue;
      if(selected(x,y))return Collections.emptyList();
      if(blue(x,y)&&fresh(x,y))safe.add(new Point(x,y));
    }
    return safe;
  }
  int total()throws Exception{
    String s=a.label(161,673,60,20);
    if(s.isEmpty()&&!a.text("已选"))return 0;
    if(!s.matches("已选[0-9]{1,3}/100"))return -1;
    return WeeklyActions.integer(s.substring(2,s.indexOf('/')));
  }
  boolean disassemble(int need)throws Exception{
    a.require(need>0&&need<=20&&inventory(),"未确认装备库");
    a.require(ViewEntry.open(r,"装备分解列表",a.exact("分解",1213,85,33,16),850,
        ()->inventory()?a.exact("分解",1213,85,33,16):null,this::choosing,false),
        "未进入装备分解列表，未选择装备");
    a.require(choosing()&&total()==0,"分解页非空或无法确认");
    List<Point> safe=candidates();
    if(safe.size()<need){
      r.v.footer.click(a,991,680,800);
      r.log("周常 · 可确认的 1 级蓝装 "+safe.size()+" 件，不足 "+need+" 件，已取消分解");
      return false;
    }
    for(int i=0;i<need;i++){
      Point p=safe.get(i);
      a.require(choosing()&&total()==i&&blue(p.x,p.y)&&fresh(p.x,p.y),"蓝装、等级或件数发生变化");
      r.progress("选择蓝装 · 第 "+(i+1)+"/"+need+" 件");
      a.click(p.x,p.y,330);
      a.require(selected(p.x,p.y),"未确认所选蓝装");
    }
    r.sleep(340);r.shot();
    a.require(choosing()&&total()==need,"分解件数不符");
    for(Point p:safe.subList(0,need))a.require(selected(p.x,p.y),"装备选中状态不符");
    Point dismantle=a.exact("分解",1148,680,64,23);
    if(dismantle==null)dismantle=a.exact("确认分解",1148,680,64,23);
    r.progress("提交分解 "+need+" 件，等待结果");
    a.submit(dismantle);
    return true;
  }

  boolean sameGear(String name)throws Exception{
    return a.title("装备养成")&&a.exact(name,918,100,75,20)!=null;
  }
  int bottles()throws Exception{
    if("0".equals(a.label(1009,603,20,14)))return 0;
    int value=WeeklyActions.integer(r.v.east.line(822,564,34,21));
    int onItem=WeeklyActions.integer(r.v.west.line(345,243,34,22));
    return value==onItem?value:-1;
  }
  void detail(Point pos,int delay)throws Exception{
    a.require(new Rect(32,32,1248,688).contains(pos.x,pos.y),"装备卡片不完整");
    GrowthStock.Tile tile=new GrowthStock.Tile(r.v,pos.x,pos.y);
    boolean opened=ViewEntry.open(r,"装备详情",pos,delay,()->
        inventory()?tile.relocate(r.v):null,()->a.exact("强化",907,574,45,24)!=null,false);
    if(!opened)throw new Exception("未确认装备详情 "+pos.x+","+pos.y+"，未选择升级材料");
  }
  void enhance(String name,Point button,int wait)throws Exception{
    a.require(ViewEntry.open(r,"装备养成 · "+name,button,wait,()->{
      if(a.exact(name,541,157,72,21)==null)return null;
      return a.exact("强化",907,574,45,24);
    },()->sameGear(name),false),"未核实装备养成页，未升级");
  }
  void upgrade(String name,int need)throws Exception{
    a.require(inventory(),"未确认装备库");
    String prev="";
    for(int screen=0;screen<115;screen++){
      List<Point> cards=new ArrayList<>();
      StringBuilder sig=new StringBuilder();
      for(Ocr.Word w:r.v.words(Runner.ALL)){
        String text=Vision.norm(w.text);
        int x=w.box.centerX(),y=w.box.centerY();
        if(x<r.v.leftX(362)||y<r.v.middleY(120)||y>r.v.middleY(623)||!text.matches("lv\\.?[0-9]{1,2}"))continue;
        sig.append(text).append(x).append(y);
        if(!text.matches("lv\\.?60"))cards.add(new Point(x-Math.round(30*r.v.unitX()),y+Math.round(40*r.v.unitY())));
      }
      for(int y=150;y<620;y+=29)for(int x=369;x<1240;x+=41)
        sig.append((char)(r.v.pixels[1280*y+x]&0xffff));
      if(screen>0&&prev.equals(sig.toString()))break;
      prev=sig.toString();
      for(Point pos:cards){
        a.require(inventory(),"装备列表已变化");
        detail(pos,540);
        Point enhance=a.exact("强化",907,574,38,24);
        a.require(enhance!=null,"未确认装备详情");
        if(a.exact(name,541,157,65,18)!=null){
          enhance(name,enhance,1000);
          for(int i=0;i<=need;i++){
            a.require(sameGear(name)&&bottles()==i,"装备或升级物资数量不符");
            r.progress(name+" · 已选涂料 "+i+"/"+need);
            if(i<need)r.v.west.click(a,345,243,420);
          }
          r.sleep(240);r.shot();
          a.require(sameGear(name)&&bottles()==need,"升级前装备或件数发生变化");
          a.submit(a.exact("升级",954,651,44,19));
          return;
        }
        r.v.middle.click(a,1190,360,430);
      }
      r.progress("查找 "+name+" · 第 "+(screen+1)+" 屏");
      r.listDrag(this::inventory,815,602,815,166,760);r.sleep(910);r.shot();
    }
    throw new Exception("未找到可升级的 "+name);
  }
}
