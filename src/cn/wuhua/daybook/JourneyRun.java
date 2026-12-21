package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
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
    return v.analyze().calendar;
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
    int x=v.leftX(235);
    for(int off=9;off<=36;off+=4)if(dot(v,x,y-Math.round(off*v.unitY())))return true;
    return false;
  }
  static Map<String,Point> entries(Vision v,boolean notified)throws Exception{
    Map<String,Point> out=new LinkedHashMap<>();
    if(!page(v))return out;
    List<Ocr.Word> words=v.words(Vision.ALL);
    for(Ocr.Word w:words){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x>v.leftX(201)||x<v.leftX(64)||y<60||y>668)continue;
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
      if(!title.isEmpty()&&y+Math.round(20*v.unitY())<=661)out.put(title,new Point(x,y+Math.round(20*v.unitY())));
    }
    return out;
  }
  static boolean calendar(Vision v)throws Exception{
    int days=0,numerals=0;
    for(Ocr.Word w:v.words(Vision.ALL)){
      if(w.box.centerX()<v.leftX(242))continue;
      if(w.text.matches(".*(补签|充值|购买|支付|解锁高级|消耗|兑换|付费|前往|元购).*"))return false;
      if(DAY.matcher(w.text).matches()&&w.box.centerY()>252)days++;
      if(w.box.centerY()>260&&w.text.matches("[壹贰叁肆伍陆柒捌玖拾]{1,2}"))numerals++;
    }
    return days>=2||numerals>=3;
  }
  static Point free(Vision v)throws Exception{
    if(!page(v)||!calendar(v))return null;
    Point earliest=null;
    int best=32;
    for(Ocr.Word w:v.words(Vision.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<v.leftX(262)||y<225)continue;
      if(!w.text.matches("免费领取|点击领取|领取奖励|可领取|一键领取|领取|签到领取|立即签到"))continue;
      Point aim=ScreenGeometry.inside(w.box);
      if(aim==null)continue;
      int day=dayAt(v,aim);
      if(day==0){
        if(!w.text.equals("领取")&&earliest==null)earliest=aim;
        continue;
      }
      if(day>=best)continue;
      // The tilted badge floats near the right edge of the card. Hit its
      // stationary date strip, only when the badge belongs to that date.
      if(w.text.equals("可领取")){
        for(Ocr.Word date:v.words(Vision.ALL)){
          java.util.regex.Matcher m=DAY_VALUE.matcher(date.text);
          if(!m.find()||Integer.parseInt(m.group(1))!=day)continue;
          int dx=x-date.box.centerX(),dy=date.box.centerY()-y;
          if(dx>=-10*v.unitX()&&dx<70*v.unitX()&&dy>30*v.unitY()&&dy<127*v.unitY()){
            Point center=ScreenGeometry.inside(date.box);
            if(center!=null)aim=center;
          }
        }
      }
      best=day;earliest=aim;
    }
    return earliest;
  }
  static final Pattern DAY_VALUE=Pattern.compile("第([0-9]{1,2})天");
  static boolean selected(Vision v,Point entry){
    int light=0;
    for(int i=45;i<209;i+=5){
      int pixel=v.pixels[entry.y*1280+v.leftX(i)];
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
      if(x<v.leftX(260)||y<292||y>605)continue;
      java.util.regex.Matcher match=DAY_VALUE.matcher(w.text);
      if(match.find())days.put(Integer.parseInt(match.group(1)),new Point(x,y));
    }
    for(Ocr.Word w:v.words(Vision.ALL)){
      if(w.box.centerX()<v.leftX(269)||w.box.centerY()<v.middleY(325)||!w.text.matches("0[1-9]|[12][0-9]|3[01]"))continue;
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
    for(int i=0;i<=3;i++){
      if(i>0){r.sleep(358);r.watch();}
      if(r.rewardVisible()){r.dismissReward();r.sleep(460);r.watch();return true;}
    }
    return false;
  }
  // Measure only the list. The animated poster can change while the rail is stationary.
  static int[] rail(Vision v){
    int[] samples=new int[24*120];
    int i=0;
    for(int y=0;y<120;y++)for(int x=0;x<24;x++)
      samples[i++]=Color.green(v.pixels[v.middleY(76+5*y)*1280+v.leftX(90+5*x)]);
    return samples;
  }
  static boolean moved(int[] a,int[] b){
    // A flashing dot or a moving decoration in one cell is not a page turn.
    if(a.length!=b.length||a.length!=24*120)return false;
    int bands=0,delta=0;
    for(int row=0;row<6;row++){
      int changed=0;
      for(int i=row*480;i<(row+1)*480;i++)if(Math.abs(a[i]-b[i])>32)changed++;
      delta+=changed;
      if(changed>=11)bands++;
    }
    return bands>=3&&delta>a.length/40;
  }
  boolean scroll(boolean down,boolean retry)throws Exception{
    if(!page(v))throw new Exception("未确认运营活动，已停止翻页");
    int[] before=rail(v);
    r.progress((down?"向下查找活动":"返回活动列表顶部")+(retry?" · 重试":""));
    r.scrollList(()->page(v),()->{
      int x=v.leftX(retry?184:135),low=v.middleY(retry?505:550),high=v.middleY(retry?340:330);
      r.drag(x,down?low:high,x,down?high:low,retry?816:730);
    });
    r.sleep(960);r.watch();
    if(!page(v)){r.sleep(460);r.watch();}
    if(!page(v))throw new Exception("翻页后未确认运营活动，已停止领取");
    boolean changed=moved(before,rail(v));
    r.log("活动签到 · "+(down?"下翻":"上翻")+(changed?"已移动":retry?"列表未变 · 已复核":"列表未变 · 将重试"));
    return changed;
  }

  // Re-read the selected row and the date after each award. Repeated "可领取"
  // on the same card is not permission to submit it twice.
  static int dayAt(Vision v,Point p)throws Exception{
    int best=84,day=0;
    for(Ocr.Word w:v.words(Vision.ALL)){
      int dx=Math.abs(w.box.centerX()-p.x),dy=w.box.centerY()-p.y;
      if(dx>=best||dy< -18||dy>130||w.box.centerX()<v.leftX(260))continue;
      java.util.regex.Matcher m=DAY_VALUE.matcher(w.text);
      if(m.find()){day=Integer.parseInt(m.group(1));best=dx;}
    }
    return day;
  }
  boolean claim(String name,Point position)throws Exception{
    r.progress("旅程签到 · "+name);
    boolean received=false;
    if(!selected(v,position)||!calendar(v)){
      long epoch=r.svc.focusEpoch,layout=v.layoutVersion;
      Point prior=position;
      int presses=0;
      for(int probe=0;probe<12;probe++){
        r.sleep(265);r.watch();
        if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
        if(!page(v)){
          if(presses>0&&r.rewardVisible())received=reward()||received;
          prior=null;continue;
        }
        Point row=entries(v,false).get(name);
        if(row!=null&&selected(v,row)&&calendar(v))break;
        Point marked=entries(v,true).get(name);
        if(layout!=v.layoutVersion||!ScreenGeometry.close(prior,marked,5)){
          if(prior!=null&&marked!=null)r.log("活动签到 · "+name+" 重新定位 "+prior.y+" → "+marked.y);
          prior=marked;layout=v.layoutVersion;continue;
        }
        if(marked==null||presses>=3)break;
        if(selected(v,marked)){
          // The correct tab is already highlighted. Let its poster finish.
          prior=null;continue;
        }
        r.progress("打开签到活动 · "+name);
        try{r.checkedTouch(marked);}
        catch(FrameGuard.NotSent veto){prior=null;continue;}
        presses++;prior=null;
        r.sleep(955);r.watch();
        received=reward()||received;
        Point active=entries(v,false).get(name);
        if(active!=null&&selected(v,active)&&calendar(v))break;
      }
    }
    Set<Integer> sent=new HashSet<>();
    int drags=0;
    for(int i=0;i<36;i++){
      Point active=entries(v,false).get(name);
      if(active==null||!selected(v,active)||!calendar(v)){
        if(i<4&&page(v)){r.sleep(365);r.watch();continue;}
        return false;
      }
      boolean badge=entries(v,true).containsKey(name);
      Point p=target(v,name);
      if(p!=null){
        int day=dayAt(v,p);
        if(sent.contains(day)||(!sent.isEmpty()&&(day==0||sent.contains(0))))return false;
        r.sleep(285);r.watch();Point again=target(v,name);
        if(again==null||Math.abs(p.x-again.x)>5||Math.abs(p.y-again.y)>5||day!=dayAt(v,again)){
          r.progress("等待签到卡停稳 · "+name);
          continue;
        }
        r.progress(name+" · "+(day>0?"领取第 "+day+" 天":"核对免费领取"));
        try{r.submit(again);}
        catch(FrameGuard.NotSent veto){
          r.progress("日期卡仍在移动，重新核对可领日期");r.sleep(340);r.watch();continue;
        }
        sent.add(day);
        r.sleep(750);r.watch();
        boolean popup=reward();
        if(!popup){
          // Some skins update the date strip without leaving a reward dialog.
          int stable=0,previous=-1;
          for(int wait=0;wait<5;wait++){
            if(wait>0){r.sleep(340);r.watch();}
            if(r.rewardVisible()&&reward()){stable=2;break;}
            Point row=entries(v,false).get(name);
            if(row==null||!selected(v,row)||!calendar(v)){stable=0;continue;}
            Point next=target(v,name);
            int fresh=next==null?0:dayAt(v,next);
            if(next==null&&!entries(v,true).containsKey(name)||day>0&&fresh>day){
              stable=previous==fresh?stable+1:1;
              if(stable==2)break;
            }else stable=0;
            previous=fresh;
          }
          if(stable<2)return false;
        }
        received=true;
        if(day>0)r.log("活动签到 · "+name+" 第 "+day+" 天"+(popup?"已见奖励":"已核对日期更新"));
        if(!entries(v,true).containsKey(name)){
          r.sleep(310);r.watch();
          Point row=entries(v,false).get(name);
          if(row==null||!selected(v,row)||!calendar(v))return false;
          if(!entries(v,true).containsKey(name)&&target(v,name)==null)return true;
        }
        continue;
      }
      if(!badge)return received;
      if(++drags>4)return false;
      Point start=v.anchored(1090,523,640,360),end=v.anchored(510,523,640,360);
      r.listDrag(()->{Point row=entries(v,false).get(name);return row!=null&&selected(v,row)&&calendar(v);},start.x,start.y,end.x,end.y,651);r.sleep(820);r.watch();
    }
    return false;
  }
  // The standard rail ends with a teal knot below the last ticket. A failed
  // swipe or a still image alone cannot prove the end of the list.
  static boolean railEnd(Vision v)throws Exception{
    boolean last=false;
    int bottom=720-Math.round(56*v.unitY());
    for(Ocr.Word w:v.words(Vision.ALL)){
      if(w.box.centerX()<v.leftX(65)||w.box.centerX()>v.leftX(215)||w.text.length()<2)continue;
      int gap=bottom-w.box.centerY();
      if(gap<10*v.unitY())return false;
      if(gap>=18*v.unitY()&&gap<=59*v.unitY())last=true;
    }
    if(!last)return false;
    int colored=0,tail=0,dark=0;
    for(int yy=0;yy<44;yy++)for(int x=7;x<=50;x++){
      int c=v.pixels[(bottom+Math.round(yy*v.unitY()))*1280+v.leftX(x)];
      if(Color.green(c)>Color.red(c)+10&&Color.blue(c)>Color.red(c)+7){
        if(yy<29)colored++;else tail++;
      }
      if(yy>=29&&Color.green(c)<86)dark++;
    }
    return colored>=51&&tail<=25&&dark>610;
  }
  static String summary(int claimed,int uncertain,boolean found,boolean moved,boolean end){
    String done="已领取 "+claimed+" 期"+(uncertain>0?" · 待核对 "+uncertain+" 期":"");
    if(!end)return "待核对 · "+(moved?"已检查可见活动，未确认列表底部":"活动列表未确认下翻")+" · "+done;
    if(!found)return "未找到签到活动，请核对左侧列表";
    return (uncertain==0?"检查完成 · ":"待核对 · ")+done;
  }
  String scan()throws Exception{
    int claimed=0,uncertain=0,stuck=0;
    r.progress("从顶部检查签到活动");
    boolean found=false,movedDown=false;
    for(int i=0;i<32;i++){
      if(!page(v))throw new Exception("未确认运营活动页，已停止领取");
      Map<String,Point> rows=entries(v,false);
      Map<String,Point> marks=entries(v,true);
      found|=!rows.isEmpty();
      for(String label:rows.keySet())if(!marks.containsKey(label)&&target(v,label)!=null)marks.put(label,rows.get(label));
      marks.keySet().removeAll(checked);
      if(!marks.isEmpty()){
        String name=marks.keySet().iterator().next();
        boolean success=claim(name,marks.get(name));
        checked.add(name);
        if(success){claimed++;r.log("活动签到 · 已领 "+name);}
        else{uncertain++;r.log("活动签到 · 未确认免费领取 "+name);}
        stuck=0;continue;
      }
      if(scroll(true,stuck>0)){stuck=0;movedDown=true;}
      else if(++stuck==2){
        boolean end=railEnd(v)||r.first(v.anchored(new Rect(0,530,252,718),0,720),
            "=没有更多了","=已到底部","=已到底")!=null;
        return summary(claimed,uncertain,found,movedDown,end);
      }
    }
    return "活动列表未查完 · 已领 "+claimed+" 期，请核对";
  }
  String run()throws Exception{
    boolean here="journeyHere".equals(r.p.optString("tradeAction"));
    r.stage("活动签到","检查各期旅程");
    if(here){
      r.watch();
      if(!page(v)&&!r.homeScreen())throw new Exception("请在当前游戏主页或运营活动页启动");
    }else r.home();
    if(!here||!page(v))
      r.openPage("运营活动",()->r.homeScreen()?v.anchored(38,420,0,360):null,()->page(v)?new Point():null,17000);
    // The game remembers the last selected tab. Start above it, including after a mid-list launch.
    for(int i=0;i<12;i++){
      if(!page(v))throw new Exception("未确认运营活动，已停止领取");
      boolean top=false;
      for(Ocr.Word word:v.words(Vision.ALL))
        if(word.box.centerX()<v.leftX(216)&&word.box.centerY()<185&&word.text.contains("来古快讯"))top=true;
      if(top||!scroll(false,false)&&!scroll(false,true))break;
    }
    String result=scan();
    if(!here){
      TradeBook book=new TradeBook(r.store,r.p);Store.put(book.data,"journey",TradeBook.stamp(System.currentTimeMillis())+" · "+result);book.save();
      r.home();
    }
    return result;
  }
}
