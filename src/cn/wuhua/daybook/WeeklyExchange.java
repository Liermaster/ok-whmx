package cn.wuhua.daybook;

import android.graphics.*;
import java.text.Normalizer;
import java.util.*;

final class WeeklyExchange {
  final WeeklyActions a;
  final Runner r;
  WeeklyExchange(WeeklyActions a){this.a=a;r=a.r;}
  static String recipe(String s){
    return Vision.norm(Normalizer.normalize(s,Normalizer.Form.NFKC)).replace('l','i').replace('×','*');
  }
  int row(String name)throws Exception{
    String expected=recipe(name)+"*1";
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x>=135&&x<350&&y>148&&y<685&&recipe(w.text).equals(expected))return y;
    }
    return -1;
  }
  boolean active(String name)throws Exception{
    if(!a.title("物质交换机"))return false;
    int y=row(name);
    if(y<0)return false;
    int pixel=r.v.pixels[(y+9)*1280+384];
    return Color.red(pixel)>165&&Color.green(pixel)>151&&Color.blue(pixel)>120;
  }
  int[] amount()throws Exception{
    String t=a.label(878,599,40,19);
    if(!t.matches("[0-9]{1,4}/[0-9]{1,5}"))return null;
    String[] n=t.split("/");
    return new int[]{Integer.parseInt(n[0]),Integer.parseInt(n[1])};
  }
  void chooseMaterials(int need)throws Exception{
    a.click(706,403,760);
    a.require(a.text("本次合成所需材料")&&a.text("0/2"),"未确认合成材料列表");
    List<Point> options=new ArrayList<>();
    for(int i=0;i<6;i++){
      int x=250+156*i;
      String s=a.label(x,387,44,20);
      if(!s.matches("[0-9]{1,6}/[0-9]{1,3}")||a.exact("选择",x,439,44,19)==null)continue;
      String[] pair=s.split("/");
      int stock=Integer.parseInt(pair[0]),cost=Integer.parseInt(pair[1]);
      if(cost>0&&stock>=cost*need)options.add(new Point(x,stock/cost));
    }
    a.require(options.size()>=2,"可用材料不足");
    options.sort((x,y)->Integer.compare(y.y,x.y));
    for(int i=0;i<2;i++){
      int x=options.get(i).x;
      a.require(a.exact("选择",x,439,45,19)!=null,"材料选项变动");
      a.click(x,439,430);
      a.require(a.text("本次合成所需材料")&&a.text((i+1)+"/2"),"未确认已选材料");
    }
    a.click(858,562,750);
  }
  void make(String name,int need)throws Exception{
    a.require(a.title("物质交换机")&&a.text("道具分页"),"未确认物质交换机");
    String group=name.contains("核定牌")?"核定牌":"材料";
    if(a.exact(group,132,102,45,19)==null){
      a.click(287,103,480);
      Point type=a.exact(group,288,group.equals("材料")?200:151,48,20);
      a.require(type!=null,"未找到 "+group+" 分类");
      a.click(type.x,type.y,730);
    }
    for(int i=0;i<16;i++){
      a.require(a.title("物质交换机")&&a.exact(group,132,102,45,19)!=null,"合成分类已变化");
      int y=row(name);
      if(y>=0){
        if(!active(name))a.click(220,y,570);
        break;
      }
      r.drag(270,590,270,234,715);r.sleep(860);r.shot();
    }
    a.require(active(name),"未确认已选配方 "+name);
    if(a.text("请添加材料"))chooseMaterials(need);
    int expected=1;
    for(int i=0;i<=20;i++){
      int[] n=amount();
      a.require(active(name)&&n!=null&&n[0]==expected&&n[1]>=need,"合成配方、可用数量或材料不符");
      if(n[0]==need)break;
      int inc=need-expected>=10?10:1;
      expected+=inc;
      a.click(inc==10?1068:1008,599,390);
    }
    r.sleep(350);r.shot();
    int[] count=amount();
    a.require(active(name)&&count!=null&&count[0]==need&&count[1]>=need,"合成件数不符");
    a.submit(a.exact("合成",878,667,68,23));
  }
}
