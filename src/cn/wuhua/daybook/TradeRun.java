package cn.wuhua.daybook;

import android.graphics.*;
import org.json.*;
import java.util.*;
import java.util.regex.*;
import static cn.wuhua.daybook.TradeBook.*;

final class TradeRun {
  final Runner r;
  final Vision v;
  final TradeBook book;
  TradeRun(Runner r){this.r=r;v=r.v;book=new TradeBook(r.store,r.p);}
  void require(boolean ok,String reason)throws Exception{if(!ok)throw new Exception(reason);}
  static int number(String raw){
    String s=GrowthPlan.normal(raw).replace(",","").replace("，","");
    return s.matches("[0-9]{1,9}")?Integer.parseInt(s):-1;
  }
  // Use the header only to corroborate a receipt. A rounded display is
  // never converted to an inventory count. Read the detail for the last item.
  static String header(Vision v,int center)throws Exception{
    String result="";
    for(Ocr.Word w:v.words(Vision.ALL)){
      if(w.box.centerY()<8||w.box.centerY()>52||Math.abs(w.box.centerX()-center)>52*v.unitX())continue;
      String s=java.text.Normalizer.normalize(w.text,java.text.Normalizer.Form.NFKC).trim();
      if(!s.matches("[0-9,.]+万?"))continue;
      if(!result.isEmpty())return "";
      result=s;
    }
    return result;
  }
  static boolean agrees(String raw,int expected){
    if(expected<0||raw.isEmpty())return false;
    if(!raw.endsWith("万"))return SeasonSight.fullBalance(raw)==expected;
    if(!raw.matches("[0-9]{1,5}([.][0-9]{1,2})?万"))return false;
    String digits=raw.substring(0,raw.length()-1);
    int places=digits.contains(".")?digits.length()-digits.indexOf('.')-1:0;
    int unit=places==2?100:places==1?1000:10000;
    return Integer.parseInt(digits.replace(".",""))==expected/unit;
  }
  static int counterX(Vision v,int s){
    return v.anchored(s<4?new int[]{730,883,1031,1181}[s]:1181,28,1280,0).x;
  }
  static final Pattern QUOTA=Pattern.compile("(?:月?限购)?[:：]?(\\d{1,5})/(\\d{1,5})");
  static int remaining(String raw,int limit){
    Matcher m=QUOTA.matcher(GrowthPlan.normal(raw));
    if(!m.matches())return -1;
    int used=number(m.group(1)),total=number(m.group(2));
    return total==limit&&used<=total?total-used:-1;
  }
  static String clean(String raw){return key(raw).replace("堑银","錾银");}
  static Ocr.Word stockLabel(Vision v,int shelf)throws Exception{
    List<Ocr.Word> words=v.words(Vision.ALL);
    String wanted=key(COINS[shelf]);
    for(Ocr.Word head:words){
      String name=key(head.text);
      if(!name.equals(wanted)&&!(shelf<=2&&name.equals(wanted.substring(0,5))))continue;
      if(head.box.centerX()<300||head.box.centerX()>726||head.box.centerY()<112||head.box.centerY()>363)continue;
      for(Ocr.Word label:words){
        if(!key(label.text).startsWith("库存"))continue;
        int dy=head.box.centerY()-label.box.centerY();
        if(dy>=27*v.unitY()&&dy<=73&&label.box.centerX()>=685&&label.box.centerX()<954)return label;
      }
    }
    return null;
  }
  static int stockNumber(List<Ocr.Word> words,Ocr.Word label){
    String rest=GrowthPlan.normal(label.text).replaceFirst("^库存[:：]?","");
    if(!rest.isEmpty())return SeasonSight.fullBalance(rest);
    for(Ocr.Word count:words)if(Math.abs(label.box.centerY()-count.box.centerY())<=7&&
        count.box.centerX()>label.box.centerX()+18&&count.box.centerX()<label.box.centerX()+121)
      return SeasonSight.fullBalance(count.text);
    return -1;
  }
  static int cash(Vision v,int shelf)throws Exception{
    Ocr.Word label=stockLabel(v,shelf);
    if(label==null)return -1;
    int n=stockNumber(v.words(Vision.ALL),label);
    if(n>=0)return n;
    // A lone zero sometimes reads as the letter O. Require a numeric reading in a tighter crop.
    int y=label.box.centerY();
    Rect rect=v.anchored(new Rect(712,202,941,315),640,360);
    rect.offset(0,y-v.anchored(0,262,0,360).y);
    List<Ocr.Word> local=v.words(rect);
    for(Ocr.Word w:local)if(key(w.text).startsWith("库存")&&Math.abs(w.box.centerY()-y)<=9)
      return stockNumber(local,w);
    return -1;
  }
  static Point menu(Vision v,String title)throws Exception{
    for(Ocr.Word word:v.words(Vision.ALL)){
      int x=word.box.centerX(),y=word.box.centerY();
      if(x>=v.leftX(45)&&x<=v.leftX(185)&&y>112&&y<688&&key(word.text).equals(key(title)))return new Point(x,y);
    }
    return null;
  }
  static boolean atShop(Vision v)throws Exception{
    for(Ocr.Word w:v.words(Vision.ALL))if(w.box.centerX()<v.leftX(202)&&w.box.centerY()<68&&
      ("易物所".equals(w.text)||Arrays.asList(SHOPS).contains(w.text)))
        return menu(v,SHOPS[0])!=null||menu(v,SHOPS[1])!=null||menu(v,SHOPS[2])!=null||menu(v,SHOPS[3])!=null||menu(v,SHELVES[0])!=null;
    return false;
  }
  static boolean selected(Vision v,int shelf)throws Exception{
    Point p=menu(v,SHELVES[shelf]);if(p==null)return false;
    int pale=0,n=0;
    for(int x=v.leftX(37);x<v.leftX(177);x+=4){
      int rgb=v.pixels[p.y*1280+x];n++;
      if(Color.red(rgb)>180&&Color.green(rgb)>166&&Color.blue(rgb)>127)pale++;
    }
    return n>0&&pale*3>n;
  }
  void tap(Point pt,long wait)throws Exception{
    require(pt!=null,"未识别易物所入口");r.touch(pt);r.sleep(wait);r.watch();
  }
  void open()throws Exception{
    r.home();
    r.openPage("易物所",()->r.homeScreen()?r.exact("易物所",v.anchored(new Rect(1060,509,1277,659),1280,720)):null,
      ()->atShop(v)?new Point():null,22000);
  }
  void locate(String label)throws Exception{
    for(int i=0;i<5;i++){
      require(atShop(v),"未确认易物所菜单");
      Point p=menu(v,label);
      if(p!=null){tap(p,720);return;}
      boolean down=label.equals("资源仓库")||label.endsWith("货架")||menu(v,"随机易市")!=null||i>=2;
      r.scrollList(()->atShop(v)&&!new SeasonSight(v).dialog(),()->{
        int x=v.leftX(124);
        r.drag(x,down?588:198,x,down?199:591,517);
      });r.sleep(690);r.watch();
    }
    throw new Exception("未找到 "+label);
  }
  void select(int shelf)throws Exception{
    if(shelf>=4&&menu(v,SHELVES[shelf])==null&&menu(v,SHOPS[0])!=null&&menu(v,SHELVES[0])!=null)locate(SHOPS[0]);
    if(shelf<4&&menu(v,SHELVES[0])==null&&menu(v,SHELVES[1])==null&&menu(v,SHELVES[2])==null)
      locate(SHOPS[0]);
    if(!selected(v,shelf))locate(SHELVES[shelf]);
    require(selected(v,shelf),"未确认当前货架 · "+SHELVES[shelf]);
  }
  int readCash(int s)throws Exception{return readCash(s,false);}
  int readCash(int s,boolean inventory)throws Exception{
    require(selected(v,s),"易物所货架发生变化");
    Point button=new Point(counterX(v,s),v.anchored(0,28,1280,0).y);
    tap(button,530);
    int n=-1;
    boolean stable=false;
    for(int frame=0;frame<7;frame++){
      if(frame>0){r.sleep(n<0?310:195);r.watch();}
      if(frame==3&&n<0&&stockLabel(v,s)==null&&selected(v,s)
          &&!r.rewardVisible()&&!cards(v,s).isEmpty()&&!new SeasonSight(v).dialog()){
        tap(button,535);
      }
      int next=cash(v,s);
      if(n>=0&&n==next){stable=true;break;}
      n=next;
    }
    require(stable||inventory&&stockLabel(v,s)!=null,"未读清 "+COINS[s]+" 的精确库存");
    tap(v.anchored(179,601,0,720),530);
    require(selected(v,s)&&stockLabel(v,s)==null,"未回到 "+SHELVES[s]);
    if(!stable){
      book.data.remove("now"+s);book.data.remove("time"+s);
      r.log("易物所 · "+COINS[s]+" 库存待核对，该货架暂停兑换，继续读取其他货架");
      return -1;
    }
    if(inventory||book.pending()==null)book.read(s,n);
    r.log("易物所 · "+COINS[s]+" "+n);
    return n;
  }
  static final class Card {
    final Offer offer;
    final Point point;
    final int left;
    Card(Offer o,Point p,int left){offer=o;point=p;this.left=left;}
  }
  // A dimmed title can disappear from full-screen OCR. A quota supplies the
  // crop location only. Still require the exact title and the matching quota.
  static List<Ocr.Word> recoverTitles(Vision v,List<Ocr.Word> words)throws Exception{
    for(Ocr.Word w:words)if(clean(w.text).equals("绝密制造申请"))return words;
    for(Ocr.Word w:words){
      if(w.box.centerX()<v.leftX(250)||remaining(w.text,10)<0)continue;
      int cx=cardAxis(v,words,w.box.centerX(),w.box.centerY()-Math.round(24*v.unitY()));
      int y=w.box.centerY()-Math.round(24*v.unitY());
      if(y<83||y>641-102*v.unitY())continue;
      String title=clean(RoleLabel.at(v,cx,y,191,25));
      if(!title.equals("绝密制造申请"))continue;
      List<Ocr.Word> extra=new ArrayList<>(words);
      extra.add(new Ocr.Word(title,new Rect(cx-80,y-10,cx+80,y+10)));
      return extra;
    }
    return words;
  }
  // Quota lines are centred even when the name is clipped by an emblem.
  // Anchor the card to its own text and neighbours, without a maximum column.
  static int cardAxis(Vision v,List<Ocr.Word> words,int x,int y){
    int cx=x,best=Math.round(76*v.unitX());
    for(Ocr.Word w:words){
      int d=Math.abs(w.box.centerX()-x);
      if(d>best||Math.abs(w.box.centerY()-y-24*v.unitY())>14*v.unitY())continue;
      if(!w.text.contains("限购")&&!w.text.contains("剩余")&&!w.text.contains("/"))continue;
      cx=w.box.centerX();best=d;
    }
    return cx;
  }
  static Map<String,Card> cards(Vision v,int shelf)throws Exception{
    Map<String,Card> out=new LinkedHashMap<>();
    if(!selected(v,shelf))return out;
    java.util.List<Ocr.Word> words=v.words(Vision.ALL);
    if(shelf==0)words=recoverTitles(v,words);
    float u=v.unitX(),h=v.unitY();
    for(Ocr.Word w:words){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<v.leftX(251)||y<83||y>641-102*h)continue;
      Offer item=offers.get(shelf+"/"+clean(w.text));
      if(item==null&&w.text.startsWith("级")&&(shelf==6||shelf==1||shelf==0)){
        // An emblem occasionally covers the first character. Re-read the complete heading.
        int cx=cardAxis(v,words,x,y);
        item=offers.get(shelf+"/"+clean(RoleLabel.at(v,cx,y,191,24)));
        if(item==null&&w.text.equals("级社会指南")&&shelf==6&&cx<505)item=offers.get("6/中级社会指南");
        if(item==null&&w.text.equals("级制造申请")&&shelf<=1)item=offers.get(shelf+"/高级制造申请");
      }
      if(item==null&&shelf==0&&w.text.matches(".*(密制造|绝密制|制造申请).*")){
        int cx=cardAxis(v,words,x,y);
        String retry=clean(RoleLabel.at(v,cx,y,193,26));
        if(retry.equals("绝密制造申请")||retry.equals("高级制造申请"))item=offers.get("0/"+retry);
      }
      if(item==null&&shelf==2&&w.text.matches(".*彩描金.*(合同|徽章)"))item=offers.get("2/广彩描金壶"+(w.text.endsWith("合同")?"合同":"徽章"));
      if(shelf==0&&clean(w.text).matches("核定牌自选包[il1]{0,2}")){
        // The I can touch the card border. These two offers have distinct monthly caps.
        for(Ocr.Word near:words)if(Math.abs(near.box.centerX()-x)<65*u&&near.box.centerY()-y>=12*h&&near.box.centerY()-y<=42*h){
          if(remaining(near.text,40)>=0)item=offers.get("0/核定牌自选包i");
          if(remaining(near.text,20)>=0)item=offers.get("0/核定牌自选包ii");
        }
      }
      if(item==null&&shelf==2&&clean(w.text).matches("资质证明[ivl1]{0,2}")){
        for(Ocr.Word near:words)if(Math.abs(near.box.centerX()-x)<65*u&&near.box.centerY()-y>=12*h&&near.box.centerY()-y<=42*h&&remaining(near.text,10)>=0)
          item=offers.get("2/资质证明iv");
      }
      if(item==null&&(shelf==2||shelf==5)&&w.text.matches(".*(装备匣|级装备|装备.*(轻锐|远击|构术|战略|宿卫)).*")){
        int cx=cardAxis(v,words,x,y);
        String retry=clean(RoleLabel.at(v,cx,y,190,26));
        if(retry.startsWith("盈级装备匣"))item=offers.get(shelf+"/"+retry);
      }
      if(item==null&&shelf==2&&w.text.equals("钻石墨条"))item=offers.get("2/鳞钻石墨条");
      if(item==null&&shelf==2&&w.text.equals("金石墨条"))item=offers.get("2/鎏金石墨条");
      if(item==null&&shelf==4&&w.text.contains("短途")){
        for(Offer o:offers.values())if(o.shelf==4&&key(o.name).startsWith(clean(w.text)))item=o;
      }
      if(item==null)continue;
      int available=item.limit==0?MAX:-1;
      boolean sold=false;
      for(Ocr.Word line:words){
        int dy=line.box.centerY()-y;
        if(Math.abs(line.box.centerX()-x)>78*u)continue;
        if(dy>=12*h&&dy<=42*h&&item.limit>0){
          int a=remaining(line.text,item.limit);if(a>=0)available=a;
        }
        if(dy>50*h&&dy<163*h&&(line.text.contains("售罄")||line.text.contains("已拥有")))sold=true;
      }
      int cy=y+Math.round(101*h);
      int light=0;
      int axis=cardAxis(v,words,x,y);
      for(int z=-1;z<=1;z+=2)for(int dy=52;dy<128;dy+=10){
        int offset=axis+Math.round(z*71*u);
        if(offset<0||offset>=1280)continue;
        int c=v.pixels[(y+Math.round(dy*h))*1280+offset];
        if(Color.red(c)>175&&Color.green(c)>165)light++;
      }
      if(!sold&&available<0&&item.limit>0){
        int qy=y+Math.round(25*h);
        available=remaining(RoleLabel.at(v,axis,qy,156,24),item.limit);
        if(available<0)available=remaining(RoleLabel.at(v,axis,qy,131,23),item.limit);
      }
      if(sold||light<3&&available>=0)available=0;
      else if(light<6&&available>0)available=-1;
      if(available>=0)out.put(item.id,new Card(item,new Point(axis,cy),available));
    }
    return out;
  }
  static long content(Vision v){
    long sig=0;
    for(int y=165;y<603;y+=12)for(int x=310;x<=1130;x+=45)sig=sig*37+((v.pixels[1280*y+x]>>13)&7);
    return sig;
  }
  void scroll(int shelf,boolean down)throws Exception{
    r.scrollList(()->selected(v,shelf)&&!new SeasonSight(v).dialog(),()->{
      Point p=v.anchored(772,down?578:182,640,360),end=v.anchored(772,down?204:562,640,360);
      r.drag(p.x,p.y,end.x,end.y,710);
    });r.sleep(620);r.watch();
  }
  void readShelf(int s)throws Exception{
    long last=-1;
    Set<String> seen=new HashSet<>();
    int total=0;
    for(Offer o:offers.values())if(o.shelf==s)total++;
    for(int i=0;i<10;i++){
      require(selected(v,s),"翻页后货架未确认");
      Map<String,Card> visible=cards(v,s);
      for(Card c:visible.values()){
        book.quota(c.offer,c.left);
      }
      seen.addAll(visible.keySet());
      if(s==6||s==3||seen.size()==total)break;
      long sig=content(v);if(i>0&&sig==last)break;last=sig;
      scroll(s,true);
    }
    if(seen.size()<total){
      // Inertia can skip a row or leave its name behind the top/bottom mask.
      // Take overlapping, shorter steps on the way back. Never infer a quota from a missing card.
      r.progress(SHELVES[s]+" · 回看未读清的 "+(total-seen.size())+" 项");
      int still=0;
      for(int i=0;i<10&&seen.size()<total;i++){
        long before=content(v);
        if(s==3||s==6){r.sleep(480);r.watch();}
        else{
          r.scrollList(()->selected(v,s)&&!new SeasonSight(v).dialog(),()->{
            Point a=v.anchored(780,242,640,360),b=v.anchored(780,455,640,360);
            r.drag(a.x,a.y,b.x,b.y,640);
          });r.sleep(720);r.watch();
        }
        require(selected(v,s),"回看货架失败");
        for(Card c:cards(v,s).values()){
          if(!seen.add(c.offer.id))continue;
          book.quota(c.offer,c.left);
        }
        still=before==content(v)?still+1:0;
        if(s==3||s==6||still>=2)break;
      }
      if(seen.size()<total){
        List<String> missed=new ArrayList<>();
        for(Offer o:offers.values())if(o.shelf==s&&!seen.contains(o.id))missed.add(o.name);
        r.log(SHELVES[s]+" · 已核实 "+seen.size()+"/"+total+" 项，暂停兑换 "+String.join("、",missed));
      }
    }
  }
  // Shared by the two different checkout layouts. Re-read only the title:
  // the description, owned count and the underlying shelf can mention other items.
  static boolean exactTitle(Vision v,String expected)throws Exception{
    Rect crop=v.anchored(new Rect(376,183,684,226),640,360);
    List<Ocr.Word> labels=v.words(crop);
    String target=key(expected);
    if(target.isEmpty())return false;
    if(labels.size()==1&&clean(labels.get(0).text).equals(target))return true;
    return clean(RoleLabel.line(v,crop)).equals(target);
  }
  static boolean verify(Vision v,Offer o,int qty)throws Exception{
    if(qty<1||qty>MAX)return false;
    boolean name=false,total=false,count=false,owned=false,plus=false,min=false;
    for(Ocr.Word w:v.words(Vision.ALL)){
      int x=Math.round(640+(w.box.centerX()-640)/v.unitX());
      int y=Math.round(360+(w.box.centerY()-360)/v.unitY());
      if(y>=188&&y<221){
        if(x>=374&&x<686&&clean(w.text).equals(key(o.name)))name=true;
        if(x>=700&&x<890&&w.text.contains("持有"))owned=true;
      }
      if(y>=368&&y<401){
        if(x>=592&&x<=690&&number(w.text)==qty)count=true;
        if(x>=797&&x<857&&w.text.contains("最大"))plus=true;
        if(x>=429&&x<493&&w.text.contains("最小"))min=true;
      }
      if(x>592&&x<719&&y>=454&&y<487&&number(w.text)==o.price*qty)total=true;
    }
    Point red=v.anchored(714,472,640,360);int color=v.pixels[red.y*1280+red.x];
    return total&&count&&owned&&plus&&min&&Color.red(color)>106&&Color.red(color)>Color.green(color)*1.6
        &&(name||exactTitle(v,o.name));
  }
  boolean orderReady(Offer item,int n)throws Exception{
    for(int i=0;i<3;i++){
      if(i>0){r.sleep(225);r.watch();}
      if(verify(v,item,n))return true;
    }
    return false;
  }
  // Stay on this shelf. After each order, re-locate the next visible approved
  // card. The game can move exhausted items to the end immediately.
  Card nextCard(int s,Set<String> wanted)throws Exception{
    long last=Long.MIN_VALUE;
    boolean reverse=false;
    for(int i=0;i<22;i++){
      require(selected(v,s),"货架发生变化，未继续兑换");
      Map<String,Card> page=cards(v,s);
      for(Card c:page.values())if(wanted.contains(c.offer.id))return c;
      long sig=content(v);
      if(s==6||s==3||sig==last||i==10){
        if(reverse)break;
        reverse=true;
      }
      last=sig;
      if(s==6||s==3){r.sleep(470);r.watch();}
      else scroll(s,!reverse);
    }
    throw new Exception("未定位商品 · "+offers.get(wanted.iterator().next()).name);
  }

  void buy(Card c,int n,boolean growth,boolean last,long epoch,int period)throws Exception{
    Offer item=c.offer;
    int s=item.shelf,before=book.balance(s);
    int reserve=growth?book.plan().optInt(item.id):0;
    require(epoch==r.svc.focusEpoch&&period==epoch(item)&&selected(v,s),"易物所货架、窗口或周期有变化");
    require(c.left>=n+reserve&&book.left(item)==c.left,item.name+" 可兑次数有变化，请刷新货架");
    tap(c.point,590);
    require(orderReady(item,1),"未核实兑换商品、单价和数量 · "+item.name);
    if(n>1){
      if(n==c.left||n==before/item.price){
        tap(v.anchored(825,382,640,360),400);
      }else{
        for(int i=1;i<n;i++){
          tap(v.anchored(768,383,640,360),205);
          require(orderReady(item,i+1),"兑换数量未确认，未提交");
        }
      }
    }
    require(orderReady(item,n),"兑换合计未确认");
    r.sleep(210);r.watch();
    require(verify(v,item,n)&&r.svc.focusEpoch==epoch&&period==epoch(item),"兑换弹窗或周期已变化");
    Map<String,Integer> incoming=new LinkedHashMap<>();
    if(growth||!GrowthPlan.boxFor(item.name).isEmpty()||item.name.contains("自选包"))incoming.put(item.name,n);
    MaterialLedger receipt=r.change(v.middle.at(644,471),"易物所兑换",incoming,()->{
          book.begin(item,n,growth);
          r.onUnsent(()->{book.data.remove("receipt");book.save();});
        },
        v.middle.at(640,384),v.middle.at(671,471),v.middle.at(455,204),v.middle.at(511,204));
    int seen=0,stable=0,exact=0;
    for(int i=0;i<14;i++){
      r.sleep(i==0?535:315);r.watch();
      require(r.svc.focusEpoch==epoch&&period==epoch(item),"窗口或刷新周期已变化，扣款待核对");
      if(r.rewardVisible()){r.dismissReward();seen=stable=exact=0;continue;}
      if(!selected(v,s)||verify(v,item,n)){seen=stable=exact=0;continue;}
      Map<String,Card> page=cards(v,s);
      if(page.isEmpty()){seen=stable=exact=0;continue;}
      Card row=page.get(item.id);
      if(item.limit>0&&row!=null&&row.left!=c.left&&row.left!=c.left-n)
        throw new Exception(item.name+" 限购变化与数量不符，扣款待核对");
      String displayed=header(v,counterX(v,s));
      int expected=before-item.price*n;
      exact=SeasonSight.fullBalance(displayed)==expected?exact+1:0;
      stable=item.limit>0&&row!=null&&row.left==c.left-n&&
          (displayed.isEmpty()||agrees(displayed,expected))?stable+1:0;
      if(++seen<2)continue;
      if(!last&&exact>=2){
        book.finish(expected);
      }else if(!last&&stable>=2){
        book.finishQuota(item,row.left);
      }else{
        if(!last&&item.limit>0&&seen<4&&i<13)continue;
        int after=readCash(s);
        if(after==before){r.sleep(620);r.watch();after=readCash(s);}
        require(r.svc.focusEpoch==epoch&&period==epoch(item),"易物所已切换，扣款待核对");
        book.finish(after);
      }
      receipt.confirmed();
      r.log("已兑换 · "+item.name+" ×"+n+" · "+COINS[s]+" −"+(n*item.price)+" · 余额 "+book.balanceText(s));
      return;
    }
    throw new Exception("未确认扣款，暂停兑换 · "+item.name);
  }
  void leave()throws Exception{
    require(atShop(v),"未确认易物所");
    Point home=r.first(Runner.TOP,"@stockHome","@zhuye","@zhuye1","@zhuye2");
    tap(home!=null?home:r.pageBack(),1120);r.home();
  }
  void spend(JSONObject items,boolean growth)throws Exception{
    String issue=book.issue(items,growth);
    require(issue==null,issue);
    open();
    final long focus=r.svc.focusEpoch;
    for(int s=0;s<SHELVES.length;s++){
      Set<String> todo=new LinkedHashSet<>();
      for(Offer o:offers.values())if(o.shelf==s&&items.has(o.id))todo.add(o.id);
      if(todo.isEmpty())continue;
      Offer first=offers.get(todo.iterator().next());
      int period=epoch(first);
      select(s);
      int before=readCash(s);book.save();
      long total=cost(items,s);
      require(before>=total+(growth?cost(book.plan(),s):0),COINS[s]+"余额不足");
      int size=todo.size();
      while(!todo.isEmpty()){
        Card c=nextCard(s,todo);
        Offer o=c.offer;
        r.stage(growth?"武器突破 · 易物所":"物资兑换",SHELVES[s]+" "+(size-todo.size()+1)+"/"+size+" · "+o.name+" ×"+items.optInt(o.id));
        buy(c,items.optInt(o.id),growth,todo.size()==1,focus,period);
        todo.remove(o.id);
      }
      require(book.balance(s)==before-total&&!book.data.optBoolean("estimate"+s),COINS[s]+"整批扣款未核实");
    }
    if(items.has("4/"+key("石墨纪念币"))&&cost(items,5)==0){select(5);readCash(5);book.save();}
    leave();
  }
  String run(String mode)throws Exception{
    if(mode.equals("marketBuy")){
      JSONObject items=new JSONObject(book.plan().toString());
      require(items.toString().equals(r.p.optString("approvedTrade")),"兑换清单已变化，请重新确认");
      spend(items,false);return "已兑换 "+items.length()+" 项 · "+totals(items);
    }
    require(mode.equals("marketRead"),"未知兑换操作");
    r.stage("读取兑换库存","打开易物所");
    open();
    int read=0,balances=0;
    List<String> missing=new ArrayList<>();
    for(int i=0;i<7;i++){
      r.stage("读取兑换库存 · "+(i+1)+"/7",SHELVES[i]+" · "+COINS[i]);
      select(i);
      boolean verified=readCash(i,true)>=0;
      if(verified)balances++;else missing.add(COINS[i]);
      for(Offer o:offers.values())if(o.shelf==i)book.data.remove("left"+o.id);
      book.save();
      readShelf(i);
      for(Offer o:offers.values())if(o.shelf==i&&book.left(o)>=0)read++;
      book.refreshReceipt(i,verified);
      book.save();
    }
    leave();
    return "已读取 "+balances+"/7 种代币 · 已核实 "+read+" 项可兑次数"+(missing.isEmpty()?"":" · 库存待核对 "+String.join("、",missing));
  }
}
