package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Color;
import java.util.*;
import java.util.regex.Pattern;

/** A season is discovered from the category and its notification, never from the poster or title. */
final class JourneyRun {
  final Runner r;
  final Vision v;
  final Set<String> checked=new HashSet<>();
  JourneyRun(Runner r){this.r=r;v=r.v;}
  static final Pattern DAY=Pattern.compile(".*第[0-9一二三四五六七八九十]{1,3}天.*");
  static boolean page(Vision v)throws Exception{
    for(Ocr.Word w:v.words(Vision.ALL))if(w.box.centerY()<75&&w.box.centerX()<245&&w.text.contains("运营活动"))return true;
    return false;
  }
  static boolean dot(Vision v,int x,int y){
    int red=0,bright=0;
    for(int i=Math.max(0,y-11);i<=Math.min(719,y+11);i++)for(int j=Math.max(0,x-11);j<=Math.min(1279,x+11);j++){
      int rgb=v.pixels[i*1280+j],a=Color.red(rgb),b=Color.green(rgb),c=Color.blue(rgb);
      if(a>172&&a>b*1.6&&a>c*1.45)red++;
      if(a>230&&b>185&&c>166)bright++;
    }
    return red>=25&&bright>=9;
  }
  static final Pattern CATEGORY=Pattern.compile(".*(旅程将启|累计登录|累计登陆|登录签到|签到活动|登录有礼|每日签到|七日签到|签到福利).*");
  static boolean badge(Vision v,int y){
    int x=Math.round(235*v.unitX());
    for(int off=15;off<=36;off+=4)if(dot(v,x,y-Math.round(off*v.unitY())))return true;
    return false;
  }
  static Map<String,Point> entries(Vision v,boolean notified)throws Exception{
    Map<String,Point> out=new LinkedHashMap<>();
    if(!page(v))return out;
    List<Ocr.Word> words=v.words(Vision.ALL);
    for(Ocr.Word w:words){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x>201*v.unitX()||x<64*v.unitX()||y<60||y>668)continue;
      boolean marked=badge(v,y);
      if(notified&&!marked)continue;
      if(!CATEGORY.matcher(w.text).matches()){
        // Some festivals show just a name. Inspect only notification tabs, never a
        // promotion or challenge button. Their contents still have to prove a calendar.
        if(w.text.length()<2||w.text.matches(".*(初试|备物|備物|[焕煥]彰|金匮|礼包|商店|充值|付费|购买|兑换|快讯|任务|试炼|试用|挑战|日积月累|补给|招集|通行|限时购).*"))continue;
        boolean paired=false;
        for(Ocr.Word l:words)if(l!=w&&Math.abs(l.box.centerX()-x)<55&&Math.abs(l.box.centerY()-y)<39*v.unitY()&&l.text.length()>=2)paired=true;
        Point pos=new Point(x,y);
        if(!paired&&(marked||selected(v,pos)&&calendar(v)))out.put(w.text,pos);
        continue;
      }
      String title="";
      for(Ocr.Word l:words)if(Math.abs(l.box.centerX()-x)<71&&l.box.centerY()>y+10*v.unitY()&&l.box.centerY()<y+43*v.unitY()&&l.text.length()>=2)title=l.text;
      if(!title.isEmpty())out.put(title,new Point(x,y+Math.round(20*v.unitY())));
    }
    return out;
  }
  static boolean calendar(Vision v)throws Exception{
    int days=0,numerals=0;
    for(Ocr.Word w:v.words(Vision.ALL)){
      if(w.box.centerX()<242*v.unitX())continue;
      if(w.text.matches(".*(补签|充值|购买|支付|解锁高级|消耗|兑换|付费|前往|元购).*"))return false;
      if(DAY.matcher(w.text).matches()&&w.box.centerY()>252)days++;
      if(w.box.centerY()>260&&w.text.matches("[壹贰叁肆伍陆柒捌玖拾]{1,2}"))numerals++;
    }
    return days>=2||numerals>=3;
  }
  static Point free(Vision v)throws Exception{
    if(!page(v)||!calendar(v))return null;
    for(Ocr.Word w:v.words(Vision.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<262*v.unitX()||y<225)continue;
      if(w.text.matches("免费领取|点击领取|领取奖励|可领取|一键领取|领取|签到领取|立即签到"))return new Point(x,y);
    }
    return null;
  }
  static final Pattern DAY_VALUE=Pattern.compile("第([0-9]{1,2})天");
  static boolean selected(Vision v,Point entry){
    int light=0;
    for(int i=45;i<209;i+=5){
      int pixel=v.pixels[entry.y*1280+Math.round(i*v.unitX())];
      if(Color.red(pixel)>183&&Color.green(pixel)>159&&Color.blue(pixel)>125)light++;
    }
    return light>10;
  }
  static int brightness(Vision v,int cx,int cy){
    int sum=0,n=0;
    for(int y=cy-15;y<=cy+5;y+=2)for(int x=cx-32;x<=cx+32;x+=3){
      if(y<0||x<0||x>=1280||y>=720)continue;
      int rgb=v.pixels[y*1280+x];sum+=Color.red(rgb)+Color.green(rgb)+Color.blue(rgb);n+=3;
    }
    return sum/Math.max(1,n);
  }
  static Point target(Vision v,String title)throws Exception{
    Point active=entries(v,false).get(title);
    if(active==null||!selected(v,active)||!calendar(v))return null;
    boolean notified=entries(v,true).containsKey(title);
    Point control=free(v);
    if(control!=null)return control;
    TreeMap<Integer,Point> days=new TreeMap<>();
    for(Ocr.Word w:v.words(Vision.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<260*v.unitX()||y<292||y>605)continue;
      java.util.regex.Matcher match=DAY_VALUE.matcher(w.text);
      if(match.find())days.put(Integer.parseInt(match.group(1)),new Point(x,y));
    }
    for(Ocr.Word w:v.words(Vision.ALL)){
      if(w.box.centerX()<269||w.box.centerY()<325||!w.text.matches("0[1-9]|[12][0-9]|3[01]"))continue;
      int n=Integer.parseInt(w.text);
      Point near=days.get(n+1);
      if(near==null)near=days.get(n-1);
      if(near!=null&&!days.containsKey(n)&&Math.abs(near.y-w.box.centerY())<79&&Math.abs(near.x-w.box.centerX())<187)
         days.put(n,new Point(w.box.centerX(),near.y));
    }
    if(days.size()<2)return null;
    for(int day:days.keySet()){
      Point p=days.get(day),prev=days.get(day-1),next=days.get(day+1);
      Point adj=next!=null?next:prev;
      if(adj==null||Math.abs(adj.y-p.y)>15)continue;
      int width=Math.abs(adj.x-p.x);
      if(width<71*v.unitX()||width>193*v.unitX())continue;
      boolean claimed=false;
      for(Ocr.Word w:v.words(Vision.ALL))if(Math.abs(w.box.centerX()-p.x)<width/2&&w.box.centerY()>=p.y-78&&w.text.matches(".*(已领|补签|未达|明日|未解锁|已签).*"))claimed=true;
      if(claimed)continue;
      int top=p.y-Math.round(92*v.unitY());
      // A badge on this date is independent of the badge on the left navigation.
      int xx=p.x+Math.round(.39f*width);
      boolean tagged=false;
      for(int dy=-16;dy<=20;dy+=4)if(dot(v,xx,top+dy)){tagged=true;break;}
      // Bright cards include future days. Only follow a verified notification on the selected
      // activity, and only at the boundary after darkened claimed cards.
      boolean boundary=false;
      if(notified&&prev!=null&&prev.x<p.x&&Math.abs(prev.y-p.y)<14){
        int here=brightness(v,p.x,p.y),before=brightness(v,prev.x,prev.y);
        boundary=here>115&&here-before>=42&&(next==null||brightness(v,next.x,next.y)>before+31);
      }
      if(tagged||boundary)return new Point(p.x,p.y);
    }
    return null;
  }
  boolean reward()throws Exception{
    for(int i=0;i<3;i++){
      if(r.rewardVisible()){r.dismissReward();r.sleep(460);r.watch();return true;}
      r.sleep(358);r.watch();
    }
    return false;
  }
  boolean claim(String name,Point position)throws Exception{
    r.progress("旅程签到 · "+name);
    if(!selected(v,position)||!calendar(v)){r.touch(position);r.sleep(820);r.watch();}
    if(reward())return true;
    if(!calendar(v))return false;
    for(int col=0;col<4;col++){
      Point p=target(v,name);
      if(p!=null){
        r.sleep(250);r.watch();Point again=target(v,name);
        if(again==null||Math.abs(p.x-again.x)>5||Math.abs(p.y-again.y)>5)return false;
        r.submit(again);r.sleep(750);r.watch();
        if(reward())return true;
        return calendar(v)&&entries(v,false).containsKey(name)&&!entries(v,true).containsKey(name)&&target(v,name)==null;
      }
      if(!calendar(v)||!entries(v,true).containsKey(name))return false;
      Point start=v.anchored(1090,523,640,360),end=v.anchored(510,523,640,360);
      r.drag(start.x,start.y,end.x,end.y,651);r.sleep(730);r.watch();
    }
    return false;
  }
  String run()throws Exception{
    r.stage("活动签到","检查各期旅程");r.home();
    r.openPage("运营活动",()->r.homeScreen()?v.anchored(38,420,0,360):null,()->page(v)?new Point():null,17000);
    int claimed=0,uncertain=0;
    String last="";
    for(int i=0;i<15;i++){
      if(!page(v))throw new Exception("未确认运营活动页，已停止领取");
      Map<String,Point> rows=entries(v,false);
      Map<String,Point> marks=entries(v,true);
      for(String label:rows.keySet())if(!marks.containsKey(label)&&target(v,label)!=null)marks.put(label,rows.get(label));
      marks.keySet().removeAll(checked);
      if(!marks.isEmpty()){
        String name=marks.keySet().iterator().next();checked.add(name);
        boolean success=claim(name,marks.get(name));
        if(success){claimed++;r.log("活动签到 · 已领 "+name);}
        else{uncertain++;r.log("活动签到 · 未确认免费领取 "+name);}
        last="";continue;
      }
      StringBuilder labels=new StringBuilder();
      for(Ocr.Word w:v.words(Vision.ALL))if(w.box.centerX()<221*v.unitX()&&w.box.centerY()>61)labels.append(w.text);
      if(labels.toString().equals(last))break;last=labels.toString();
      int x=Math.round(135*v.unitX());r.drag(x,568,x,197,634);r.sleep(750);r.watch();
    }
    String result="检查完成 · 领取 "+claimed+" 期"+(uncertain>0?" · 待核对 "+uncertain+" 期":"");
    TradeBook book=new TradeBook(r.store,r.p);Store.put(book.data,"journey",TradeBook.stamp(System.currentTimeMillis())+" · "+result);book.save();
    r.home();return result;
  }
}
