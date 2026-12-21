package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import static cn.wuhua.daybook.SeasonBook.*;

final class SeasonSight {
  final Vision v;
  SeasonSight(Vision v){this.v=v;}
  List<Ocr.Word> all()throws Exception{
    FrameAnalysis f=v.analyze();
    return f.signs.isEmpty()?v.words(Vision.ALL):f.text;
  }
  String title()throws Exception{return new GameReader.Screen(all()).title();}
  static String clean(String s){return EventLayout.clean(s.replace("ⅢⅢ","Ⅲ")).replaceAll("\\s+","").replace('・','·');}
  static int x(Ocr.Word w){return w.box.centerX();}
  static int y(Ocr.Word w){return w.box.centerY();}
  static Point at(Ocr.Word w){return new Point(x(w),y(w));}
  static boolean in(Ocr.Word w,int a,int b,int c,int d){return GameReader.Screen.inside(w,a,b,c,d);}
  static final Pattern TIME=Pattern.compile("(?:(\\d{1,3})天)?(?:(\\d{1,2})(?:小时|时))?(\\d{1,2})分");
  static long end(String text,long now){
    if(!text.matches(".*(?:剩余|倒计时|活动.余时间).*"))return 0;
    String line=clean(text).replaceAll("(\\d{1,2})[:：](\\d{2})(?:[:：]\\d{2})?(?!\\d)","$1时$2分");
    Matcher m=TIME.matcher(line);if(!m.find())return 0;
    int d=m.group(1)==null?0:Integer.parseInt(m.group(1)),h=m.group(2)==null?0:Integer.parseInt(m.group(2)),min=Integer.parseInt(m.group(3));
    return d>180||h>23||min>59||d+h+min==0?0:now-now%60000+((d*24L+h)*60+min)*60000;
  }
  static long dateEnd(String title,String line,long now)throws JSONException{
    JSONObject range=PublicUpdates.period(title,line,java.time.Instant.ofEpochMilli(now).atOffset(PublicUpdates.CHINA).toLocalDate(),"游戏内活动时间");
    if(range==null)return 0;
    long start=java.time.Instant.parse(range.getString("startsAt")).toEpochMilli(),end=java.time.Instant.parse(range.getString("endsAt")).toEpochMilli();
    return now>=start&&now<end?end:0;
  }
  long until()throws Exception{
    for(Ocr.Word w:all())if(w.text.contains("剩余")||w.text.contains("倒计时")||w.text.contains("活动时间")||w.text.matches(".*活动.余时间.*")){
      String line=w.text;
      for(Ocr.Word a:all())if(a!=w&&Math.abs(y(a)-y(w))<12&&a.box.left>w.box.right-5&&a.box.left<w.box.right+245)line+=a.text;
      long now=System.currentTimeMillis();
      long t=line.contains("活动时间")&&!line.contains("剩余")?dateEnd(title(),line,now):end(line,now);if(t>0)return t;
    }
    return 0;
  }
  Point wallet()throws Exception{
    for(Ocr.Word w:all())if(in(w,994,9,1250,55)&&w.text.matches("[0-9,.，]+万?"))
      return new Point(w.box.left-Math.round(20*v.unitX()),y(w));
    return null;
  }
  static class Token{
    String name="",branch="";int n=-1;
    boolean matches(Token b){
      return b!=null&&n==b.n&&name.equals(b.name)
          &&(branch.isEmpty()||b.branch.isEmpty()||branch.equals(b.branch));
    }
  }
  // The small counter in the corner can be rounded. Only the inventory
  // heading and integer on the same line in the token detail give a receipt.
  static int fullBalance(String raw){
    String s=java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFKC).trim();
    if(!s.matches("(?:[0-9]{1,9}|[0-9]{1,3}(?:,[0-9]{3}){1,2})"))return -1;
    return Integer.parseInt(s.replace(",",""));
  }
  List<Ocr.Word> detailWords()throws Exception{
    return v.words(v.anchored(new Rect(368,202,938,434),640,360));
  }
  boolean dialog()throws Exception{
    for(Ocr.Word w:detailWords())
      if(clean(w.text).matches(".*(?:库存|持有|最小|最大|确认兑换|兑换所需).*"))return true;
    return false;
  }
  Token token()throws Exception{
    Token a=new Token();
    StringBuilder description=new StringBuilder();
    List<Ocr.Word> words=detailWords();
    Ocr.Word label=null;
    for(Ocr.Word w:words){
      int x=640+Math.round((x(w)-640)/v.unitX()),y=360+Math.round((y(w)-360)/v.unitY());
      String s=clean(w.text);
      if(x>721&&y>=219&&y<298&&s.startsWith("库存")){
        if(label!=null)return null;
        label=w;
        String value=s.replaceFirst("^库存:?","");
        if(!value.isEmpty()){
          a.n=fullBalance(value);
          if(a.n<0)return null;
        }
      }else if(x>503&&x<787&&y>=269&&y<=326&&s.matches("[\\p{IsHan}A-Za-z0-9·]{2,13}")&&!s.matches("[0-9]+")){
        if(!a.name.isEmpty()&&!a.name.equals(s))return null;
        a.name=s;
      }
      if(y>325&&x>482)description.append(s);
    }
    if(label==null||a.name.isEmpty())return null;
    for(Ocr.Word w:words){
      if(w==label||Math.abs(y(w)-y(label))>13*v.unitY()||x(w)<=x(label))continue;
      if(a.n>=0||w.box.left<label.box.right-10*v.unitX()||w.box.left>label.box.right+42*v.unitX())return null;
      a.n=fullBalance(w.text);
      if(a.n<0)return null;
    }
    a.branch=exchangeAt(description.toString());
    return a.n>=0?a:null;
  }
  static String exchangeAt(String text){
    String line=clean(text).replaceAll("[「」『』【】《》“”]","");
    Matcher m=Pattern.compile("(?:前往|可在|可于|在|于)([\\p{IsHan}A-Za-z0-9·]{2,13}?)(?:中|内|处)?(?:进行)?(?:兑换|换取)").matcher(line);
    return m.find()?m.group(1):"";
  }
  static final Pattern STORY=Pattern.compile(".*(?:剧情|故事|纪事|纪闻|记事|物语|追忆|剧场|正篇|主线|纪行|往事|篇章|见闻|游记|纪传|绘卷|志异|札记|手记|纪要|回忆|逸闻|轶事|追叙|传记|纪实|异闻|追溯|纪略|幕间|巡礼|记忆|逸事|纪游).*");
  static final Pattern SHOP=Pattern.compile(".*(?:庐舍|商店|商铺|商行|市集|集市|兑换所|易市|兑换|货铺|货栈|杂货|酒垆|商会|小铺|宝库|商亭|珍坊|商栈|珍阁|货行|集铺|商号|商社|小店|货郎|珍铺|易所).*");
  static class Entry {
    final String name;final Point p;
    Entry(String s,Point p){name=s;this.p=p;}
  }
  static boolean navigationLabel(String s){
    return PublicUpdates.name(s)&&s.length()<=12&&!s.matches(".*(?:领取|购买|付费|消耗|免费|兑换码|充值|收集|解锁|礼包|次数|奖励|倒计时|预览|前往|获得|剩余|补签|招集|抽取|抽奖|分享|立即|使用|确定|确认|开始|重置|限时|已完成|已结束).*");
  }
  // Probe only named navigation entries in a repeated menu, never arbitrary text on the artwork.
  List<Entry> sections()throws Exception{
    List<Entry> found=new ArrayList<>();
    FrameAnalysis f=v.analyze();
    if(f.pass||f.puzzle)return found;
    if(!f.signs.isEmpty()){
      for(Ocr.Word w:f.signs)found.add(new Entry(w.text,at(w)));
      return found;
    }
    for(boolean mirror:new boolean[]{false,true}){
      ArrayList<Ocr.Word> menu=new ArrayList<>();
      for(Ocr.Word w:all()){
        if(!navigationLabel(clean(w.text)))continue;
        Rect a=w.box;
        menu.add(!mirror?w:new Ocr.Word(w.text,new Rect(1280-a.right,a.top,1280-a.left,a.bottom)));
      }
      for(Ocr.Word w:EventLayout.rightEntries(new GameReader.Screen(menu)))
        found.add(new Entry(clean(w.text),new Point(mirror?1280-x(w):x(w),y(w))));
    }
    return found;
  }
  Entry branch(String wanted,boolean story)throws Exception{
    FrameAnalysis f=v.analyze();
    if(f.puzzle||f.pass)return null;
    if(!f.signs.isEmpty()){
      Entry result=null;
      for(Ocr.Word w:f.signs){
        if(!wanted.isEmpty()?!wanted.equals(w.text):!(story?STORY:SHOP).matcher(w.text).matches())continue;
        if(result!=null)return null;
        result=new Entry(w.text,at(w));
      }
      return result;
    }
    List<Ocr.Word> words=new ArrayList<>();
    words.addAll(v.words(v.anchored(new Rect(0,196,430,700),0,720)));
    words.addAll(v.words(v.anchored(new Rect(877,200,1280,692),1280,720)));
    words.addAll(all());
    Entry best=null;
    for(Ocr.Word w:words){
      String s=clean(w.text);
      if(!in(w,55,94,1234,684)||!navigationLabel(s))continue;
      if(!wanted.isEmpty()&&s.equals(wanted))return new Entry(s,at(w));
      if(!story&&!wanted.isEmpty()&&s.length()>=3&&wanted.startsWith(s))best=new Entry(wanted,at(w));
      if(best==null&&(story?STORY:SHOP).matcher(s).matches())best=new Entry(s,at(w));
    }
    return best;
  }

  static class Card{
    final Item item;final Point p;
    final int margin;
    final int[] icon;
    Card(Item item,Point p,int margin,int[] icon){this.item=item;this.p=p;this.margin=margin;this.icon=icon;}
    // Compare the same slot across consecutive upward swipes. Never join by price alone.
    boolean overlaps(Card next){
      if(item.price!=next.item.price||item.limit!=next.item.limit||Math.abs(p.x-next.p.x)>23||
          p.y<next.p.y-6||p.y-next.p.y>384)return false;
      int sum=0;
      for(int i=0;i<icon.length;i++){
        int c=icon[i],d=next.icon[i];
        sum+=Math.abs(Color.red(c)-Color.red(d))+Math.abs(Color.green(c)-Color.green(d))+Math.abs(Color.blue(c)-Color.blue(d));
      }
      return sum<icon.length*3*16;
    }
  }
  int[] samples(int x,int y){
    int[] a=new int[121];int i=0;
    for(int dy=-35;dy<=35;dy+=7)for(int dx=-35;dx<=35;dx+=7){
      int col=Math.max(0,Math.min(1279,x+Math.round(dx*v.unitX())));
      int row=Math.max(0,Math.min(719,y+Math.round((dy-77)*v.unitY())));
      a[i++]=v.pixels[row*1280+col];
    }
    return a;
  }
  static final Pattern QUOTA=Pattern.compile("(?:剩余|限购)[:：]?(\\d{1,5})/(\\d{1,5})");
  LinkedHashMap<String,Card> cards()throws Exception{
    Rect area=v.anchored(new Rect(42,58,860,658),0,360);
    List<Ocr.Word> words=v.words(area);
    LinkedHashMap<String,Card> out=parse(words);
    if(out.isEmpty())out=parse(all());
    return out;
  }
  LinkedHashMap<String,Card> parse(List<Ocr.Word> words){
    float u=v.unitX(),h=v.unitY();
    ArrayList<Card> list=new ArrayList<>();
    for(Ocr.Word w:words){
      String s=clean(w.text);
      if(!s.contains("限购")&&!s.contains("剩余"))continue;
      int cx=x(w),cy=y(w),left=MAX,limit=0;
      if(!s.equals("不限购")){
        if(!s.contains("/"))for(Ocr.Word a:words){
          if(Math.abs(y(a)-cy)<10*h&&x(a)>cx&&x(a)-cx<97*u&&a.text.matches("\\d+/\\d+")){
            s+=a.text;cx=(w.box.left+a.box.right)/2;break;
          }
        }
        Matcher m=QUOTA.matcher(s);if(!m.matches())continue;
        left=Integer.parseInt(m.group(1));limit=Integer.parseInt(m.group(2));
        if(limit<1||left>limit)continue;
      }
      Ocr.Word title=null,cost=null;
      for(Ocr.Word t:words){
        if(Math.abs(x(t)-cx)>68*u)continue;
        float offset=(y(t)-cy)/h;
        if(offset>=-188&&offset<=-137){
          // Filigree above a greyed-out card can OCR as a single "小".
          // Filter it before choosing the closest title, especially on 0/1.
          String label=clean(t.text);
          if(label.length()>=2&&label.length()<=26&&label.matches(".*\\p{IsHan}.*")
              &&!label.matches(".*(?:限购|库存|购买|赠送|售罄|持有).*")
              &&(title==null||Math.abs(offset+163)<Math.abs((y(title)-cy)/h+163)))title=t;
        }
        if(offset>=19&&offset<=52&&TradeRun.number(t.text)>0&&Math.abs(x(t)-cx-23*u)<37*u)cost=t;
      }
      if(title==null||cost==null)continue;
      String name=TradeBook.productName(clean(title.text));int price=TradeRun.number(cost.text);
      if((cy-y(title))*1.0/h<137||price>9999999)continue;
      // The top and bottom filigree mask partial labels even inside the OCR crop.
      int top=360+Math.round((y(title)-360)/h),bottom=360+Math.round((y(cost)-360)/h);
      if(top<87||bottom>637)continue;
      list.add(new Card(new Item(name,price,left,limit),at(cost),Math.min(top-67,653-bottom),samples(cx,cy)));
    }
    list.sort(Comparator.comparingInt((Card c)->c.p.y));
    for(int i=0;i<list.size();){
      int j=i+1;
      while(j<list.size()&&list.get(j).p.y-list.get(i).p.y<22*h)j++;
      list.subList(i,j).sort(Comparator.comparingInt(c->c.p.x));i=j;
    }
    LinkedHashMap<String,Card> ans=new LinkedHashMap<>();
    for(Card c:list)ans.put(c.item.id,c);
    return ans;
  }
  static String signature(Map<String,Card> rows){
    StringBuilder s=new StringBuilder();
    for(Card a:rows.values())s.append(a.item.id).append(':').append(a.item.left).append(';');
    return s.toString();
  }
  boolean order(Item o,int q)throws Exception{
    if(q<1||q>MAX||(long)o.price*q>Integer.MAX_VALUE)return false;
    boolean title=false,held=false,min=false,max=false,quantity=false,cost=false,confirm=false;
    for(Ocr.Word w:v.words(v.anchored(new Rect(373,169,914,521),640,360))){
      int x=640+Math.round((x(w)-640)/v.unitX()),y=360+Math.round((y(w)-360)/v.unitY());
      String s=clean(w.text);
      if(y>181&&y<224){
        if(x<674&&TradeBook.key(s).equals(TradeBook.key(o.name)))title=true;
        if(x>698&&s.contains("持有"))held=true;
      }
      if(y>363&&y<403){
        if(x>425&&x<495&&s.equals("最小"))min=true;
        if(x>793&&x<854&&s.equals("最大"))max=true;
        if(x>589&&x<696&&TradeRun.number(s)==q)quantity=true;
      }
      if(y>408&&y<447&&x>585&&x<751&&TradeRun.number(s)==q*o.price)cost=true;
      if(y>451&&y<494&&x>587&&x<704&&s.equals("确认"))confirm=true;
    }
    Point p=v.anchored(709,470,640,360);int c=v.pixels[p.y*1280+p.x];
    return held&&min&&max&&quantity&&cost&&confirm&&Color.red(c)>100&&Color.red(c)>Color.green(c)*1.55
        &&(title||TradeRun.exactTitle(v,o.name));
  }
  Point enterStory()throws Exception{
    for(Ocr.Word w:all())if(y(w)>434&&clean(w.text).matches("(?:进入|观看|开始|阅读|播放|回看|回顾|继续)(?:剧情|故事|章节)|剧情回顾|开始阅读|继续阅读"))return at(w);
    return null;
  }
  LinkedHashMap<String,Point> chapters()throws Exception{
    if(v.analyze().puzzle||v.analyze().pass)return new LinkedHashMap<>();
    ArrayList<Ocr.Word> words=new ArrayList<>();
    for(Ocr.Word w:all()){
      String s=clean(w.text);
      if(!in(w,51,111,1239,553)||!s.matches("(?=.*\\p{IsHan})[\\p{IsHan}A-Za-z0-9·\\-]{2,15}")||
          s.matches(".*(?:当前|活动|前往|开始|进入|奖励|跳过|点击|消耗|收集|剩余|条件|查看|领取|敬请|挑战|时间|提示|未解锁|通关|未开启|已阅读|未阅读).*"))continue;
      words.add(w);
    }
    words.sort(Comparator.comparingInt(SeasonSight::x).thenComparingInt(SeasonSight::y));
    LinkedHashMap<String,Point> out=new LinkedHashMap<>();
    for(Ocr.Word w:words)out.put(clean(w.text),at(w));
    return out;
  }
  int bright(Point p,int radius){
    int n=0;
    for(int i=Math.max(0,p.x-radius);i<=Math.min(1279,p.x+radius);i++)for(int j=Math.max(0,p.y-radius);j<=Math.min(719,p.y+radius);j++){
      int c=v.pixels[j*1280+i];if(Color.red(c)>139&&Color.green(c)>139&&Color.blue(c)>139)n++;
    }
    return n;
  }
  boolean selected(Point p){
    // A glyph can move a pixel or two when a chapter is highlighted.
    // Measure the background across the whole label and both sides of its text.
    int total=0,lit=0,left=0,right=0,side=0;
    float u=v.unitX(),h=v.unitY();
    for(int dy=-11;dy<=11;dy+=2)for(int dx=-58;dx<=58;dx+=2){
      int x=p.x+Math.round(dx*u),y=p.y+Math.round(dy*h);
      if(x<0||x>=1280||y<0||y>=720)return false;
      int c=v.pixels[y*1280+x];
      total++;if(dx<-14)side++;
      if(Color.red(c)>139&&Color.green(c)>139&&Color.blue(c)>139){
        lit++;if(dx<-14)left++;if(dx>14)right++;
      }
    }
    return lit*100>total*46&&lit*100<total*97&&Math.min(left,right)*100>side*35;
  }
  int background(Point p){
    int[] red=new int[81],green=new int[81],blue=new int[81];
    int i=0;
    float u=v.unitX(),h=v.unitY();
    for(int x=-56;x<=56;x+=14)for(int y=-12;y<=12;y+=3){
      int col=p.x+Math.round(x*u),row=p.y+Math.round(y*h);
      if(col<0||col>=1280||row<0||row>=720)return 0;
      int c=v.pixels[row*1280+col];
      red[i]=Color.red(c);green[i]=Color.green(c);blue[i++]=Color.blue(c);
    }
    Arrays.sort(red);Arrays.sort(green);Arrays.sort(blue);
    return Color.rgb(red[40],green[40],blue[40]);
  }
  static int contrast(int a,int b){
    return Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))+Math.abs(Color.blue(a)-Color.blue(b));
  }
  static boolean distinct(int selected,List<Integer> others){
    if(selected==0||others.size()<2)return false;
    for(int sample:others){
      if(sample==0||contrast(sample,selected)<187)return false;
      for(int other:others)if(contrast(sample,other)>106)return false;
    }
    return true;
  }
  boolean chosen(String name,Point prior)throws Exception{
    Map<String,Point> page=chapters();
    Point current=page.get(name);
    if(current==null||Math.abs(current.x-prior.x)>22||Math.abs(current.y-prior.y)>14)return false;
    boolean bright=selected(current);
    List<Integer> rest=new ArrayList<>();
    for(Point other:page.values())if(other!=current){
      if(selected(other))bright=false;
      rest.add(background(other));
    }
    return bright||distinct(background(current),rest);
  }
  Point skip()throws Exception{
    for(Ocr.Word w:v.words(v.anchored(new Rect(907,0,1280,116),1280,0)))
      if(clean(w.text).matches("跳过|跳过剧情|SKIP"))return at(w);
    // The same toolbar appears over video, dialogue, and black transitions.
    // Match the four controls together and the right vertical bar of the skip glyph.
    int[] centers={1009,1079,1150,1219};
    float u=Math.min(v.unitX(),v.unitY());
    for(int i=0;i<4;i++){
      int n=bright(v.anchored(centers[i],38,1280,0),Math.round(17*u));
      if(n<(i==3?48:92)*u*u||n>345*u*u)return null;
    }
    int segments=0;
    for(int y=31;y<=45;y+=2){
      Point a=v.anchored(1228,y,1280,0);
      int g=0;
      for(int dx=-1;dx<=1;dx++)g=Math.max(g,Color.green(v.pixels[a.y*1280+a.x+dx]));
      if(g>=76&&g-Color.green(v.pixels[a.y*1280+a.x-3])>28)segments++;
    }
    return segments>=5?v.anchored(1219,38,1280,0):null;
  }
}
