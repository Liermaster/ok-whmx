package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Signed contrast of the four brackets and chevron beside a roster nameplate. */
final class AwakeningBadge {
  final Vision v;
  final float sx,sy;
  AwakeningBadge(Vision v){this.v=v;sx=v.unitX();sy=v.unitY();}
  private int gray(int x,int y){
    int c=v.pixels[y*1280+x];
    return (Color.red(c)*3+Color.green(c)*6+Color.blue(c))/10;
  }
  private int score(int x,int y){
    int light=0,dark=0,edges=0;
    for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2){
      int rim=0,inside=0;
      for(int k=6;k<=10;k++){
        int px=x+Math.round(i*k*sx),py=y+Math.round(j*k*sy);
        int h=gray(px,y+Math.round(j*9*sy)),v0=gray(x+Math.round(i*9*sx),py);
        int a=gray(px,y+Math.round(j*12*sy)),b=gray(x+Math.round(i*12*sx),py);
        for(int z=11;z<=13;z+=2){
          int c=gray(px,y+Math.round(j*z*sy)),d=gray(x+Math.round(i*z*sx),py);
          if(Math.abs(c-h)>Math.abs(a-h))a=c;
          if(Math.abs(d-v0)>Math.abs(b-v0))b=d;
        }
        rim+=a+b;
        inside+=h+v0;
      }
      edges+=(rim-inside)/10;
      if(rim>1510&&rim-inside>180)light++;
      if(rim<1280&&inside-rim>180)dark++;
    }
    if(Math.max(light,dark)<3)return 0;
    int arrow=0,base=0;
    for(int dx=-5;dx<=5;dx++){
      int px=x+Math.round(sx*dx),py=y+Math.round(sy*(Math.abs(dx)-5));
      arrow+=gray(px,py);
      base+=gray(px,py-Math.round(4*sy));
    }
    int delta=(arrow-base)/11;
    if(light>=3&&delta>23&&arrow>1580&&edges>105)return edges+delta*2;
    if(dark>=3&&delta< -20&&arrow<1410&&edges< -95)return edges+delta*2;
    return 0;
  }
  int read(int nameX,int nameY){
    int x=nameX+Math.round(41*sx),y=nameY-Math.round(41*sy);
    if(x<23||x>=1257||y<23||y>=697||Math.min(sx,sy)<.58f)return 0;
    int hi=0,lo=0;
    for(int yy=y-6;yy<=y+6;yy++)for(int xx=x-7;xx<=x+7;xx++){
      int value=score(xx,yy);
      hi=Math.max(hi,value);
      lo=Math.min(lo,value);
    }
    // A bright frame also has a dark drop shadow slightly offset from it.
    // Compare the best complete glyphs, ignoring a weaker opposite edge.
    return hi>=260&&hi*2> -lo*3?1:lo<=-245&&-lo*2>hi*3?-1:0;
  }
  static final class Card {
    final int x,y,flag;
    Card(int x,int y,int flag){this.x=x;this.y=y;this.flag=flag;}
    boolean same(Card b){return b!=null&&flag==b.flag&&Math.abs(x-b.x)<=4&&Math.abs(y-b.y)<=4;}
  }
  Map<String,Card> visible(WardrobeScan scan)throws Exception{
    if(!scan.book.roster()||!scan.filter()||new FavorOrder(scan.a).dialog())
      throw new Exception("焕彰筛选已变化，保留已确认记录");
    Map<String,Card> result=new LinkedHashMap<>();
    for(Ocr.Word w:v.words(Runner.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<60*sx||x>1280-60*sx||Math.min(Math.abs(y-v.middleY(342)),Math.abs(y-v.middleY(655)))>17*sy)continue;
      String key=RoleLabel.key(w.text);
      String name=scan.known.get(key);
      if(name==null)name=scan.known.get(RoleLabel.at(v,x,y,137,30));
      if(name==null)continue;
      result.put(name,result.containsKey(name)?null:new Card(x,y,read(x,y)));
    }
    return result;
  }
  static String sync(WardrobeScan scan)throws Exception{
    Runner r=scan.r;
    Map<String,Integer> seen=new LinkedHashMap<>();
    Set<String> undecided=new HashSet<>();
    for(int direction=0;direction<2;direction++){
      String last="";
      int repeated=0;
      for(int page=0;page<45;page++){
        r.progress("器者列表 · "+(direction==0?"向右":"向左")+"第 "+(page+1)+" 屏 · 已核实 "+seen.size()+" 位");
        long epoch=r.svc.focusEpoch,layout=r.v.layoutVersion;
        Map<String,Card> one=new AwakeningBadge(r.v).visible(scan);
        r.sleep(280);r.watch();
        if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
        Map<String,Card> two=new AwakeningBadge(r.v).visible(scan);
        if(layout!=r.v.layoutVersion||!one.keySet().equals(two.keySet())){repeated=0;continue;}
        StringBuilder sig=new StringBuilder();
        boolean moving=false;
        for(String n:one.keySet()){
          Card a=one.get(n),b=two.get(n);
          if(a!=null&&b!=null&&(Math.abs(a.x-b.x)>4||Math.abs(a.y-b.y)>4)){moving=true;break;}
          if(b!=null)sig.append(n).append('@').append(b.x/10).append('|');
        }
        if(moving)continue;
        for(String n:one.keySet()){
          Card a=one.get(n);
          if(a==null||!a.same(two.get(n))||a.flag==0){if(!seen.containsKey(n))undecided.add(n);continue;}
          int prior=seen.containsKey(n)?seen.get(n):a.flag;
          if(prior!=a.flag){seen.put(n,0);undecided.add(n);continue;}
          undecided.remove(n);
          seen.put(n,a.flag);
        }
        if(sig.length()==0)throw new Exception("未读清焕彰列表姓名，请核对画面");
        repeated=sig.toString().equals(last)?repeated+1:0;
        if(repeated>=2)break;
        last=sig.toString();
        if(page==44)throw new Exception("焕彰列表仍在移动，未覆盖原记录");
        r.listDrag(()->scan.book.roster()&&scan.filter(),direction==0?1090:295,438,direction==0?295:1090,438,580);
        r.sleep(900);r.watch();
      }
    }
    r.svc.check(r.token);
    int yes=0,no=0;
    for(Map.Entry<String,Integer> e:seen.entrySet()){
      int state=e.getValue();
      if(state==0)continue;
      Awakening.mark(r,e.getKey(),state>0);
      if(state>0)yes++;else no++;
    }
    if(yes+no==0)throw new Exception("未确认焕彰角标，保留原记录");
    return "本号已焕彰 "+yes+" 位 · 未焕彰 "+no+" 位 · 待核实 "+undecided.size()+" 位";
  }
}
