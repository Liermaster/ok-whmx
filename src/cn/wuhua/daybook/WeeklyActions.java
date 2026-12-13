package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Known weekly menus. Read all labels from the same captured frame. */
final class WeeklyActions {
  final Runner r;
  WeeklyActions(Runner r){this.r=r;}
  void require(boolean ok,String message)throws Exception{
    if(!ok)throw new Exception("周常 · "+message);
  }
  void click(int x,int y,int wait)throws Exception{
    r.navigate(new Point(x,y));r.sleep(wait);r.shot();
  }
  String label(int x,int y,int dx,int dy)throws Exception{
    for(Ocr.Word w:r.v.words(Runner.ALL))
      if(Math.abs(w.box.centerX()-x)<=dx&&Math.abs(w.box.centerY()-y)<=dy)return RoleLabel.key(w.text);
    return "";
  }
  Point exact(String expected,int x,int y,int dx,int dy)throws Exception{
    for(Ocr.Word w:r.v.words(Runner.ALL))
      if(Math.abs(w.box.centerX()-x)<=dx&&Math.abs(w.box.centerY()-y)<=dy&&
          RoleLabel.key(expected).equals(RoleLabel.key(w.text).replace("強化","强化")))return new Point(w.box.centerX(),w.box.centerY());
    return null;
  }
  boolean title(String value)throws Exception{return exact(value,123,33,51,19)!=null;}
  boolean text(String value)throws Exception{
    for(Ocr.Word w:r.v.words(Runner.ALL))if(w.text.contains(value))return true;
    return false;
  }
  void submit(Point target)throws Exception{
    require(target!=null,"未确认提交按钮");
    r.submit(target);
    r.sleep(1850);r.shot();
    if(r.rewardVisible())r.dismissReward();
  }
  static int integer(String t){
    return t.matches("[0-9]{1,6}")?Integer.parseInt(t):-1;
  }
  boolean teal(int x,int y,int radius,int minimum){
    int n=0;
    for(int dy=-18;dy<=18;dy+=3){
      for(int dx=-radius;dx<=radius;dx++){
        int c=r.v.pixels[(y+dy)*1280+x+dx];
        int red=Color.red(c),green=Color.green(c),blue=Color.blue(c);
        if(red<90&&green>=minimum&&blue>=minimum&&Math.min(blue,green)-red>65&&Math.abs(blue-green)<40){
          n++;break;
        }
      }
    }
    return n>=9;
  }
  boolean guest(String name)throws Exception{
    return exact(name,336,622,85,17)!=null;
  }
  void actor(String name)throws Exception{actor(name,null);}
  void actor(String name,FavorBook favor)throws Exception{
    actor(Collections.singleton(name),favor);
  }
  String actor(Set<String> wanted,FavorBook favor)throws Exception{
    Map<String,String> names=new LinkedHashMap<>();
    for(String n:wanted)names.put(RoleLabel.key(n),n);
    String targets=String.join("、",wanted);
    for(int direction=0;direction<2;direction++){
      String last="";
      for(int page=0;page<45;page++){
        if(favor!=null){
          if(!favor.roster()||new FavorOrder(this).dialog())throw new FavorBook.Unconfirmed("未确认器者列表");
        }else require(title("器者列表")&&text("稀有度"),"未确认器者列表");
        StringBuilder s=new StringBuilder();
        for(Ocr.Word w:r.v.words(Runner.ALL)){
          int x=w.box.centerX(),y=w.box.centerY();
          if(x<46||x>1235||Math.min(Math.abs(y-342),Math.abs(y-655))>20)continue;
          s.append(w.text);
          String name=names.get(RoleLabel.key(w.text));
          if(name==null&&favor!=null&&!favor.names.containsKey(RoleLabel.key(w.text))
              &&x>=67&&x<=1212)name=names.get(RoleLabel.at(r.v,x,y,137,29));
          if(name!=null){
            click(x,y-95,1250);
            if(favor!=null)favor.requireDetail(name);
            else require(title("器者")&&guest(name),"未确认器者 "+name);
            return name;
          }
        }
        if(!last.isEmpty()&&last.equals(s.toString()))break;
        last=s.toString();
        r.progress("查找 "+(wanted.size()>1?"剩余 "+wanted.size()+" 位器者":targets)+" · 第 "+(page+1)+" 屏");
        r.drag(direction==0?1090:295,437,direction==0?295:1090,437,570);
        r.sleep(860);r.shot();
      }
    }
    throw new Exception("未找到器者 "+targets);
  }

  int books()throws Exception{
    String s=label(767,340,43,16);
    return s.startsWith("已选择")?integer(s.substring(3)):-1;
  }
  void level(String name,int need)throws Exception{
    actor(name);
    require(!text("已满级")&&(exact("+",1213,109,22,20)!=null||exact("十",1213,109,22,20)!=null),"未确认器者还能升级");
    click(1213,109,900);
    for(int i=0;i<=need;i++){
      require(title("器者升级")&&guest(name)&&books()==i,"器者或等级物资数量不符");
      if(i==need)break;
      click(779,446,400);
    }
    r.sleep(250);r.shot();
    require(title("器者升级")&&guest(name)&&books()==need,"升级确认页变化");
    submit(exact("等级提升",1141,667,43,21));
    afterUpgrade(false);
  }
  // Only called from a successful upgrade or a submitted examination.
  static boolean earned(String words){
    String s=RoleLabel.key(words);
    if(s.contains("解锁条件")||s.contains("未解锁")||s.contains("购买")||s.contains("商亭")||s.contains("衣装情报"))return false;
    return (s.contains("衣装")||s.contains("写照")||s.contains("服装"))
        &&(s.contains("获得")||s.contains("获取")||s.contains("解锁")||s.contains("精研完成")||s.contains("立即穿戴")||s.contains("立即更换"));
  }
  void afterUpgrade(boolean expectDress)throws Exception{
    int taps=0,stable=0;
    for(int frame=0;frame<16;frame++){
      r.sleep(frame==0?970:550);r.shot();
      StringBuilder words=new StringBuilder();
      Point later=null,prompt=null;
      for(Ocr.Word word:r.v.words(Runner.ALL)){
        String t=RoleLabel.key(word.text);
        words.append(t);
        if(word.box.centerY()<348)continue;
        if(t.matches("暂不(穿戴|使用|更换|换装)?|稍后(穿戴|更换|再说)?|关闭|取消|返回|我知道了"))later=new Point(word.box.centerX(),word.box.centerY());
        if(t.matches(".*(点击|轻触|点按)(任意|空白|屏幕).*"))prompt=new Point(word.box.centerX(),word.box.centerY());
      }
      boolean dress=earned(words.toString())&&!title("衣装");
      if(dress||prompt!=null||r.rewardVisible()){
        stable=0;
        if(++taps>4)break;
        if(dress)r.progress("精研 · 已识别衣装解锁，保留当前穿着");
        if(dress&&later!=null)r.navigate(later);
        else if(prompt!=null)r.navigate(prompt);
        else if(dress)r.navigate(r.v.anchored(636,574,640,720));
        else r.dismissReward();
        r.sleep(840);
        continue;
      }
      if(title("器者升级")||title("器者考核")||title("器者")||title("装备养成")){
        if(++stable>=(expectDress?3:2))return;
      }else stable=0;
    }
    throw new Exception("未确认升级或衣装展示结束，未重复提交");
  }
  int[] giftExp()throws Exception{
    FavorBook.Progress value=FavorBook.progress(this);
    return value==null?null:new int[]{value.current,value.limit};
  }
  boolean sharePage()throws Exception{
    return title("感应")&&exact("同享",1107,639,50,24)!=null;
  }
  FavorBook.Progress giftResult;
  int gift(String name,int need)throws Exception{
    giftResult=null;
    actor(name);
    if(FavorBook.badge(this)==10){
      r.sleep(240);r.shot();
      require(FavorBook.detailPage(this)&&guest(name),"同享前器者已变化");
      if(FavorBook.badge(this)==10)return 0;
    }
    click(54,197,1050);
    require(sharePage(),"未确认感应页");
    if(text("感应进度已达上限"))return 0;
    FavorBook.Progress start=FavorBook.progress(this);
    require(start!=null&&text("一键选择"),"未确认初始感应进度");
    if(start.capped())return 0;
    int x=0;
    for(int col:new int[]{1057,1159})
      if(teal(col-38,428,2,115)&&teal(col+38,428,2,115)){x=col;break;}
    if(x==0)return 0;
    int count=0,previous=start.current,step=0;
    while(count<need&&previous<start.limit){
      click(x,429,415);
      require(sharePage(),"同享页面变化");
      int[] after=giftExp();
      require(after!=null&&after[1]==start.limit,"未读到感应变化");
      if(after[0]==previous&&text("感应进度已达上限"))break;
      if(count==0)step=after[0]-previous;
      require(step>0&&after[0]-previous==step&&text("全部清空"),"无法确认单件感应物资增量");
      previous=after[0];count++;
    }
    if(count==0)return 0;
    r.sleep(320);r.shot();
    FavorBook.Progress end=FavorBook.progress(this);
    require(sharePage()&&text("全部清空")&&end!=null&&end.level==start.level
        &&end.current==start.current+count*step&&end.limit==start.limit&&teal(x+41,429,2,195),"未确认同享数量");
    submit(exact("同享",1107,639,50,24));
    giftResult=end;
    return count;
  }
}
