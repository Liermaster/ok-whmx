package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;
import org.json.*;

/** Identify the activity category and read the live stage title, never a fixed event name. */
final class DemoSight {
  final Vision v;
  final TrialScreen marks,battle;
  final Map<String,String> names=new HashMap<>();
  DemoSight(Runner r)throws Exception{
    v=r.v;marks=new TrialScreen(v,r.store,"trial/demo.json");battle=new TrialScreen(r);
    JSONArray people=new GameData(r.store).people;
    for(int i=0;i<people.length();i++){
      String s=people.optJSONObject(i).optString("name");
      names.put(key(s),s);
    }
  }
  static String key(String label){
    return RoleLabel.key(label).replace('紗','纱').replace('單','单').replace('銀','银').replace('煥','焕')
      .replace('爐','炉').replace('試','试').replace('備','备').replace('紋','纹').replace('頌','颂')
      .replace('劍','剑').replace('畫','画').replace('書','书').replace('圖','图').replace('戰','战')
      .replace('說','说').replace('馬','马').replace('館','馆').replace('陣','阵').replace('領','领').replace('優','优').replace('無','无');
  }
  String name(String raw){return names.getOrDefault(key(raw),raw.trim());}
  static boolean same(String a,String b){return !key(a).isEmpty()&&key(a).equals(key(b));}
  List<Ocr.Word> words()throws Exception{return v.words(Runner.ALL);}
  static int x(Ocr.Word w){return w.box.centerX();}
  static int y(Ocr.Word w){return w.box.centerY();}
  Point near(String word,int cx,int cy,int rx,int ry)throws Exception{
    for(Ocr.Word w:words())if(Math.abs(x(w)-cx)<=rx&&Math.abs(y(w)-cy)<=ry&&key(w.text).contains(word))return new Point(x(w),y(w));
    return null;
  }
  boolean page(String s)throws Exception{return near(s,v.leftX(132),Math.round(33*v.unitY()),Math.round(115*v.unitX()),27)!=null;}
  boolean event()throws Exception{return JourneyRun.page(v);}
  static class Entry {
    final String name;final Point pt;
    Entry(String n,int x,int y){name=n;pt=new Point(x,y);}
    public String toString(){return name+"@"+pt.y;}
  }
  List<Entry> entries(int type)throws Exception{
    List<Entry> rows=new ArrayList<>();
    if(!event())return rows;
    float ux=v.unitX(),uy=v.unitY();
    for(Ocr.Word head:words()){
      int ix=x(head),iy=y(head);
      if(ix<v.leftX(61)||ix>v.leftX(201)+14||iy<61*uy||iy>680)continue;
      String label=key(head.text);
      if(type==1){
        if(label.matches("[备各俻]物焕[彰章]|焕[彰章]试用"))rows.add(new Entry("备物焕彰",ix,iy));
        continue;
      }
      if(!label.matches("奇[技枝校]初[试式]|[奇寄]技初试"))continue;
      Ocr.Word guest=null;
      for(Ocr.Word row:words()){
        int diff=y(row)-iy;
        if(diff>=14*uy&&diff<=43*uy&&Math.abs(x(row)-ix)<59*ux&&PublicUpdates.name(row.text.trim())){
          if(guest==null||Math.abs(diff-26*uy)<Math.abs(y(guest)-iy-26*uy))guest=row;
        }
      }
      if(guest!=null)rows.add(new Entry(name(guest.text),ix,y(guest)));
    }
    rows.sort(Comparator.comparingInt(a->a.pt.y));return rows;
  }
  String rail()throws Exception{
    StringBuilder b=new StringBuilder();
    for(Ocr.Word w:words())if(x(w)<v.leftX(202)&&x(w)>v.leftX(69)&&y(w)>63)b.append(key(w.text));
    return b.toString();
  }
  boolean promo()throws Exception{
    return event()&&trialButton(true)!=null&&(near("本期新增",1040,161,259,65)!=null||
       near("焕彰详情",885,623,234,72)!=null||near("物焕彰",1087,94,235,61)!=null);
  }
  List<Entry> promoCards()throws Exception{
    List<Entry> out=new ArrayList<>();
    if(!promo())return out;
    for(Ocr.Word w:words())if(x(w)>588&&y(w)>365&&y(w)<523&&PublicUpdates.name(w.text.trim()))
      out.add(new Entry(name(w.text),x(w),y(w)-Math.round(100*v.unitY())));
    out.sort(Comparator.comparingInt(e->e.pt.x));return out;
  }
  // The sub-100 preview puts both controls BELOW the art on the right.
  // The normal and post-awakening pages keep them on the left.
  private Point previewTrial()throws Exception{
    if(!page("焕彰"))return null;
    Point button=null;
    boolean details=false,preview=false;
    int y0=v.footer.y(626);
    for(Ocr.Word w:words()){
      String t=key(w.text).replace("焕章","焕彰");
      if(x(w)<v.rightX(720)||x(w)>v.rightX(1245))continue;
      if((t.contains("预览")||t.contains("等级达到"))&&y(w)<y0&&y(w)>y0-164*v.unitY())preview=true;
      if(Math.abs(y(w)-y0)>41*v.unitY())continue;
      if(t.contains("焕彰详情"))details=true;
      if(t.contains("焕彰试用")&&x(w)>v.rightX(953))button=ScreenGeometry.inside(w.box);
    }
    if(button!=null&&(details||preview))return button;
    if(!preview||!details)return null;
    Point p=new Point(v.rightX(1082),y0);
    String text=RoleLabel.at(v,p.x,p.y,150,37);
    return key(text).replace("焕章","焕彰").contains("焕彰试用")?p:null;
  }
  Point trialButton(boolean promo)throws Exception{
    if(!promo){
      Point preview=previewTrial();
      if(preview!=null)return preview;
    }
    int cx=promo?1077:565;
    Point p=near("焕彰试用",cx,648,promo?223:168,73);
    if(p==null)p=near("焕章试用",cx,648,promo?223:168,73);
    if(!promo&&p==null&&page("焕彰")&&marks.error("hEntry",0,0)<16)p=v.anchored(566,659,0,720);
    return p;
  }
  Point go()throws Exception{
    if(!event()||near("奖励预览",949,244,212,77)==null)return null;
    Point p=near("立即前往",1116,564,167,107);
    if(p==null&&marks.error("qGo",0,0)<15)p=v.anchored(1102,557,1280,720);
    return p;
  }
  String detailName()throws Exception{
    for(Ocr.Word w:words())if(x(w)>=143*v.unitX()&&x(w)<528&&Math.abs(y(w)-620)<29&&PublicUpdates.name(w.text.trim()))return name(w.text);
    return "";
  }
  boolean detail()throws Exception{
    return page("器者")&&!page("器者列表")&&near("器者档案",830,489,225,103)!=null;
  }
  Point openAwake()throws Exception{
    if(!detail())return null;
    return near("焕彰",1068,532,139,63);
  }
  boolean awarded()throws Exception{
    if(!page("焕彰"))return false;
    Point p=trialButton(false);
    if(p==null)return false;
    if(p.x<v.middleX(813))return marks.error("awarded",0,0)<12||marks.error("earned",0,0)<11;
    // The red 首次 tab is present before and after the trial. Match the
    // actual tick inside the gift, relative to the observed trial caption.
    int dx=Math.round((p.x-v.margin())/v.unitX())+123-544;
    int dy=Math.round((p.y-720)/v.unitY())+720-5-648;
    for(int i=-9;i<=9;i+=3)for(int j=-4;j<=4;j+=4)
      if(marks.error("awarded",dx+i,dy+j)<12||marks.error("earned",dx-26+i,dy+30+j)<11)return true;
    return false;
  }
  boolean roster()throws Exception{return new GameReader.Screen(words()).roster();}
  Point filter()throws Exception{return near("焕彰",940,32,154,28);}
  boolean filtered()throws Exception{
    Point p=filter();if(p==null)return false;
    int n=0,yes=0;
    for(int i=-43;i<25;i+=2)for(int j=-14;j<14;j+=3){
      int x=p.x+Math.round(i*v.unitX()),y=p.y+Math.round(j*v.unitY());
      if(!Vision.ALL.contains(x,y))return false;
      int c=v.pixels[y*1280+x];n++;
      if(DemoField.green(c)>DemoField.red(c)+27&&DemoField.blue(c)>DemoField.red(c)+14)yes++;
    }
    return yes*4>n;
  }
  List<Entry> rosterCards()throws Exception{
    List<Entry> a=new ArrayList<>();
    for(Ocr.Word w:new GameReader.Screen(words()).cards()){
      if(x(w)<50*v.unitX()||x(w)>1280-50*v.unitX())continue;
      a.add(new Entry(name(w.text),x(w),y(w)-Math.round(105*v.unitY())));
    }
    a.sort(Comparator.comparingInt(e->e.pt.x/25*2+(e.pt.y<360?0:1)));return a;
  }
  static final class Prep {
    final String guest;final int state;final Point start;
    Prep(String n,int s,Point p){guest=n;state=s;start=p;}
    public String toString(){return guest+" "+DemoProject.STATES[state]+" "+start;}
  }
  boolean prepared()throws Exception{return page("战前准备")&&near("胜利条件",1050,235,134,72)!=null;}
  // The cost badge also contains a diamond. OCR can return D0 for zero. Always check
  // the actual digit and empty padding in the badge independently of that OCR string.
  boolean free()throws Exception{
    // Resampling a small digit on a wide display increases the patch error.
    // The patch locates the badge. A single closed zero is required below.
    if(marks.error("prepFree",0,0)>25)return false;
    for(Ocr.Word w:words())if(x(w)>=v.rightX(955)&&x(w)<=v.rightX(1045)&&Math.abs(y(w)-v.footer.y(655))<30&&
        key(w.text).matches(".*[1-9].*"))return false;
    int left=1280,right=-1,top=720,bottom=-1;
    // Include the padding on both sides so an adjacent digit widens the
    // bounds and fails the single-digit test, even if OCR missed the price.
    for(int y=v.footer.y(646);y<=v.footer.y(670);y++)
      for(int x=v.rightX(999);x<=v.rightX(1033);x++){
        if(!digit(x,y))continue;
        left=Math.min(left,x);right=Math.max(right,x);
        top=Math.min(top,y);bottom=Math.max(bottom,y);
      }
    int width=right-left+1,height=bottom-top+1;
    float ux=v.unitX(),uy=v.unitY();
    if(width<5||height<9||width<6*ux||width>10*ux+1||height<10*uy||height>15*uy+1||
        Math.abs((left+right)/2f-v.rightX(1007))>4||
        Math.abs((top+bottom)/2f-v.footer.y(658))>3)return false;

    int mid=(left+right)/2,other=(left+right+1)/2;
    boolean cap=false,base=false;
    for(int y=top;y<=bottom;y++){
      boolean center=digit(mid,y)||digit(other,y);
      if(y<top+height/4){cap|=center;continue;}
      if(y>bottom-height/4){base|=center;continue;}
      if(center)return false; // 8, 6, 9, or a solid mark
      boolean a=false,b=false;
      for(int x=left;x<mid;x++)a|=digit(x,y);
      for(int x=other+1;x<=right;x++)b|=digit(x,y);
      if(!a||!b)return false;
    }
    return cap&&base;
  }
  boolean digit(int x,int y){return DemoField.green(v.pixels[y*1280+x])>=138;}
  Prep prep(int type)throws Exception{
    if(!prepared())return null;
    String title=DemoProject.NAMES[type],text="",guest="";
    boolean first=false,witness=false,taken=false,rate=false,blank=false,locked=false;
    Point start=null;
    for(Ocr.Word w:words()){
      String k=key(w.text);int x=x(w),y=y(w);
      if(x>=v.leftX(105)&&x<v.middleX(705)&&Math.abs(y-v.middleY(115))<37)text+=k;
      if(x>v.rightX(1074)&&Math.abs(y-v.middleY(99))<43){
        if(k.matches("优|良|中|合格|完美|通过"))rate=true;
        if(k.equals("无"))blank=true;
      }
      if(x>v.rightX(953)&&y>v.footer.y(481)&&y<v.footer.y(606)){
        if(k.contains("已领")||k.contains("已获"))taken=true;
        if(k.contains("首次"))first=true;
      }
      if(x>=v.rightX(700)&&x<v.rightX(1000)&&y>v.footer.y(595)&&k.contains("指定阵容"))locked=true;
      if(x>v.rightX(1000)&&x<v.rightX(1217)&&y>v.footer.y(588)&&k.equals("开始"))start=new Point(x,y);
      if(x<v.leftX(168)&&Math.abs(y-v.middleY(500))<34&&PublicUpdates.name(w.text))guest=w.text;
      if(x<v.leftX(245)&&y>v.footer.y(582)&&k.contains("已锁定"))witness=true;
    }
    text=text.replace("焕章","焕彰").replace("奇枝","奇技");
    int j=text.indexOf(title);
    if(j<0||!locked&&!witness)return null;
    String printed=text.substring(j+title.length()).replaceAll("^[.、/]+","");
    if(printed.isEmpty())printed=key(guest);
    if(printed.isEmpty())return null;
    if(!guest.isEmpty()&&same(printed,guest))printed=guest;
    blank|=marks.error("unrated",0,0)<=8;
    first|=marks.error("first",0,0)<=15;
    taken|=marks.error("cleared",0,0)<=15;
    int state=DemoProject.UNKNOWN;
    if((taken||rate)&&!first)state=DemoProject.DONE;
    if(first&&blank&&!taken&&!rate)state=DemoProject.READY;
    if(state!=DemoProject.READY||!free()||!locked)start=null;
    return new Prep(name(printed),state,start);
  }
  boolean victory(){
    return battle.error("eventOK",0,0)<19&&
        (battle.error("eventLoot",0,0)<18||battle.error("eventWin",0,0)<18);
  }
  boolean defeat(){return marks.error("failed",0,0)<20&&marks.error("retry",0,0)<22;}
  boolean imperfect(){return marks.error("imperfect",0,0)<17&&marks.error("accept",0,0)<19;}
}
