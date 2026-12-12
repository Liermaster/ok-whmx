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
    return a.teal(x-57,y,2,198)&&a.teal(x+57,y,2,198);
  }
  boolean blue(int x,int y){
    return a.teal(x-51,y,2,113)&&a.teal(x+51,y,2,113)&&!selected(x,y);
  }
  boolean fresh(int x,int y)throws Exception{
    String lv=RoleLabel.at(r.v,x+33,y-41,53,25);
    return lv.matches("lv\\.?1");
  }
  List<Point> candidates()throws Exception{
    List<Point> safe=new ArrayList<>();
    if(!choosing())return safe;
    for(int row=0;row<4;row++)for(int col=0;col<6;col++){
      int x=414+150*col,y=180+128*row;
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
    a.click(1213,85,850);
    a.require(choosing()&&total()==0,"分解页非空或无法确认");
    List<Point> safe=candidates();
    if(safe.size()<need){
      a.click(991,680,800);
      r.log("周常 · 可确认的 1 级蓝装 "+safe.size()+" 件，不足 "+need+" 件，已取消分解");
      return false;
    }
    for(int i=0;i<need;i++){
      Point p=safe.get(i);
      a.require(choosing()&&total()==i&&blue(p.x,p.y)&&fresh(p.x,p.y),"蓝装、等级或件数发生变化");
      a.click(p.x,p.y,330);
      a.require(selected(p.x,p.y),"未确认所选蓝装");
    }
    r.sleep(340);r.shot();
    a.require(choosing()&&total()==need,"分解件数不符");
    for(Point p:safe.subList(0,need))a.require(selected(p.x,p.y),"装备选中状态不符");
    a.submit(new Point(1148,680));
    return true;
  }

  boolean sameGear(String name)throws Exception{
    return a.title("装备养成")&&a.exact(name,918,100,75,20)!=null;
  }
  int bottles()throws Exception{
    if("0".equals(a.label(1009,603,20,14)))return 0;
    int value=WeeklyActions.integer(RoleLabel.at(r.v,822,564,34,21));
    int onItem=WeeklyActions.integer(RoleLabel.at(r.v,345,243,34,22));
    return value==onItem?value:-1;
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
        if(x<362||y<120||y>623||!text.matches("lv\\.?[0-9]{1,2}"))continue;
        sig.append(text).append(x).append(y);
        if(!text.matches("lv\\.?60"))cards.add(new Point(x-30,y+40));
      }
      for(int y=150;y<620;y+=29)for(int x=369;x<1240;x+=41)
        sig.append((char)(r.v.pixels[1280*y+x]&0xffff));
      if(screen>0&&prev.equals(sig.toString()))break;
      prev=sig.toString();
      for(Point pos:cards){
        a.require(inventory(),"装备列表已变化");
        a.click(pos.x,pos.y,540);
        Point enhance=a.exact("强化",907,574,38,24);
        a.require(enhance!=null,"未确认装备详情");
        if(a.exact(name,541,157,65,18)!=null){
          a.click(enhance.x,enhance.y,1000);
          for(int i=0;i<=need;i++){
            a.require(sameGear(name)&&bottles()==i,"装备或升级物资数量不符");
            if(i<need)a.click(345,243,420);
          }
          r.sleep(240);r.shot();
          a.require(sameGear(name)&&bottles()==need,"升级前装备或件数发生变化");
          a.submit(a.exact("升级",954,651,44,19));
          return;
        }
        a.click(1190,360,430);
      }
      r.progress("查找 "+name+" · 第 "+(screen+1)+" 屏");
      r.drag(815,602,815,166,760);r.sleep(910);r.shot();
    }
    throw new Exception("未找到可升级的 "+name);
  }
}
