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
  GamePanel panel(int x){
    return x<445?r.v.west:x>710?r.v.east:r.v.middle;
  }
  String label(int x,int y,int dx,int dy)throws Exception{
    return panel(x).label(x,y,dx,dy);
  }
  Point exact(String expected,int x,int y,int dx,int dy)throws Exception{
    return GamePanel.exact(r.v,expected,x,y,dx,dy);
  }
  void press(String text,int x,int y,int dx,int dy,int wait)throws Exception{
    Point p=exact(text,x,y,dx,dy);
    require(p!=null,"未定位「"+text+"」");
    if(text.equals("考核")&&title("器者")){
      String name=new GameReader.Screen(r.v.words(Runner.ALL)).detailName();
      require(ViewEntry.open(r,"器者考核",p,wait,()->title("器者")&&!name.isEmpty()&&guest(name)?
          exact(text,x,y,dx,dy):null,()->title("器者考核"),false),"未能打开器者考核");
    }else click(p.x,p.y,wait);
  }
  void levelEntry(int wait)throws Exception{
    Point p=exact("+",1213,109,26,23);
    if(p==null)p=exact("十",1213,109,26,23);
    require(p!=null,"未定位升级入口");
    p=GamePanel.stable(p,r.v.header.at(1213,109));
    String name=new GameReader.Screen(r.v.words(Runner.ALL)).detailName();
    require(ViewEntry.open(r,"器者升级",p,wait,()->{
      if(!title("器者")||name.isEmpty()||!guest(name))return null;
      Point plus=exact("+",1213,109,26,23);
      return plus!=null?plus:exact("十",1213,109,26,23);
    },()->title("器者升级"),false),"未能打开器者升级");
  }
  boolean title(String value)throws Exception{return exact(value,123,33,51,19)!=null;}
  boolean text(String value)throws Exception{
    for(Ocr.Word w:r.v.words(Runner.ALL))if(w.text.contains(value))return true;
    return false;
  }
  void submit(Point target)throws Exception{
    require(target!=null,"未确认提交按钮");
    r.submit(target);
    afterSubmission();
  }
  MaterialLedger change(Point target,String source,Map<String,Integer> delta,Point... evidence)throws Exception{
    require(target!=null,"未确认提交按钮");
    MaterialLedger receipt=r.change(target,source,delta,null,evidence);
    afterSubmission();
    return receipt;
  }
  private void afterSubmission()throws Exception{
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
        int c=r.v.east.pixel(x+dx,y+dy);
        int red=Color.red(c),green=Color.green(c),blue=Color.blue(c);
        if(red<90&&green>=minimum&&blue>=minimum&&Math.min(blue,green)-red>65&&Math.abs(blue-green)<40){
          n++;break;
        }
      }
    }
    return n>=9;
  }
  boolean guest(String name)throws Exception{
    if(exact(name,336,622,85,17)!=null)return true;
    if(name.isEmpty()||!title("器者"))return false;
    return name.equals(new FavorBook(r).detail());
  }
  static final class RosterStalled extends Exception {
    RosterStalled(String name){super("仍在器者列表，未能打开「"+name+"」的详情");}
  }

  boolean rosterReady(FavorBook favor)throws Exception{
    boolean list=favor!=null?favor.roster():title("器者列表")&&text("稀有度");
    return list&&!new FavorOrder(this).dialog();
  }

  // The name and portrait scroll together. Resolve the chosen full name
  // again on the current frame, including after a rejected or missed tap.
  private String cardName(Ocr.Word w,Map<String,String> wanted,FavorBook favor)throws Exception{
    int x=w.box.centerX(),y=w.box.centerY();
    if(x<46||x>1235||Math.min(Math.abs(y-r.v.middleY(342)),Math.abs(y-r.v.middleY(655)))>20)return null;
    String key=RoleLabel.key(w.text),found=wanted.get(key);
    if(found==null&&favor!=null&&!favor.names.containsKey(key)&&x>=67&&x<=1212)
      found=wanted.get(RoleLabel.at(r.v,x,y,137,29));
    return found;
  }

  private Point currentCard(String name,FavorBook favor)throws Exception{
    if(!rosterReady(favor))return null;
    Map<String,String> only=Collections.singletonMap(RoleLabel.key(name),name);
    Point card=null;
    for(Ocr.Word word:r.v.words(Runner.ALL)){
      if(!name.equals(cardName(word,only,favor)))continue;
      Point center=ScreenGeometry.inside(word.box);
      if(center==null)return null;
      center.offset(0,-Math.round(95*r.v.unitY()));
      if(card!=null&&!card.equals(center))return null;
      card=center;
    }
    return card;
  }

  void openActor(String name,Point initial,FavorBook favor)throws Exception{
    boolean entered=ViewEntry.open(r,"器者详情 · "+name,initial,1250,
        ()->currentCard(name,favor),
        ()->favor!=null?name.equals(favor.detail()):title("器者")&&guest(name),true);
    if(entered)return;
    if(rosterReady(favor))throw new RosterStalled(name);
    String actual=favor==null?"":favor.detail();
    if(!actual.isEmpty()&&!name.equals(actual))
      throw new FavorBook.Unconfirmed("目标为 "+name+"，实际显示 "+actual+"，未继续操作");
    throw new FavorBook.Unconfirmed("未能核实「"+name+"」的详情或原列表，未继续操作");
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
          if(x<46||x>1235||Math.min(Math.abs(y-r.v.middleY(342)),Math.abs(y-r.v.middleY(655)))>20)continue;
          s.append(w.text);
          String name=cardName(w,names,favor);
          if(name!=null){
            openActor(name,new Point(x,y-Math.round(95*r.v.unitY())),favor);
            return name;
          }
        }
        if(!last.isEmpty()&&last.equals(s.toString()))break;
        last=s.toString();
        r.progress("查找 "+(wanted.size()>1?"剩余 "+wanted.size()+" 位器者":targets)+" · 第 "+(page+1)+" 屏");
        r.listDrag(()->favor==null?title("器者列表")&&text("稀有度"):favor.roster()&&!new FavorOrder(this).dialog(),direction==0?1090:295,437,direction==0?295:1090,437,570);
        r.sleep(860);r.shot();
      }
    }
    throw new Exception("未找到器者 "+targets);
  }

  int books()throws Exception{
    String s=label(767,340,43,16);
    if(!s.matches("已选择[0-9]{1,4}"))s=r.v.east.line(782,341,129,30);
    return s.matches("已选择[0-9]{1,4}")?integer(s.substring(3)):-1;
  }
  boolean upgradeName(String name)throws Exception{
    if(guest(name))return true;
    // Match the entire nameplate, not a prefix, portrait or skin label.
    return !name.isEmpty()&&RoleLabel.key(name).equals(r.v.west.line(335,623,298,44));
  }
  int basicStock()throws Exception{
    String s=label(779,505,33,13);
    return s.matches("拥有[0-9]{1,6}")?integer(s.substring(2)):-1;
  }
  // A tap can be followed by the old frame or a half-open panel. Advance
  // only on the expected selection. A retry here never sends another tap.
  void awaitBooks(String name,int count,long epoch,boolean weekly)throws Exception{
    verifyBooks(name,count,epoch,weekly,5);
  }
  private void verifyBooks(String name,int count,long epoch,boolean weekly,int frames)throws Exception{
    String reason="";
    for(int frame=0;frame<frames;frame++){
      if(frame>0){r.sleep(210);r.watch();}
      if(epoch!=r.svc.focusEpoch)throw new Exception("升级窗口已切换，未提交");
      if(!title("器者升级")){reason="未能确认器者升级页";continue;}
      if(!upgradeName(name)){reason="未能核对升级器者「"+name+"」";continue;}
      int shown=books();
      if(shown!=count){
        reason="等级物资应选 "+count+" 本，"+(shown<0?"未读清已选数量":"画面显示 "+shown+" 本");
        continue;
      }
      if(!weekly)return;
      if(exact("等级提升",1141,667,43,21)==null){
        reason=text("突破等级上限")?"器者已达等级上限":"未确认等级提升按钮";
        continue;
      }
      if(count==0)return;
      // The global total also includes higher grades. The basic card,
      // displayed XP and displayed coin debit must all agree.
      if(integer(r.v.east.line(780,392,38,30))!=count){
        reason="未确认初级社会指南已选 "+count+" 本";continue;
      }
      String xp="+"+(500*count);
      if(!xp.equals(label(1177,125,40,18))&&!xp.equals(r.v.east.line(1177,127,89,28))){
        reason="未确认本次经验 "+xp;continue;
      }
      int cost=250*count;
      if(integer(label(1087,623,36,15))!=cost&&integer(r.v.east.line(1081,625,52,26))!=cost){
        reason="未确认本次消耗 "+cost+" 冬谷币";continue;
      }
      return;
    }
    throw new Exception((weekly?"周常":"培养")+" · "+reason+"，未提交升级");
  }
  MaterialLedger level(String name,int need)throws Exception{
    require(need>0&&need<=WeeklyProject.GOAL[2],"升级物资数量超出本周范围");
    actor(name);
    return upgrade(name,need);
  }
  MaterialLedger upgrade(String name,int need)throws Exception{
    require(need>0&&need<=WeeklyProject.GOAL[2]&&title("器者")&&guest(name),"未确认升级目标");
    require(!text("已满级")&&(exact("+",1213,109,22,20)!=null||exact("十",1213,109,22,20)!=null),"未确认器者还能升级");
    long epoch=r.svc.focusEpoch;
    levelEntry(900);
    awaitBooks(name,0,epoch,true);
    int stock=basicStock();
    require(stock<0||stock>=need,"初级社会指南不足，未提交");
    for(int i=1;i<=need;i++){
      r.v.east.click(this,779,446,400);
      awaitBooks(name,i,epoch,true);
      r.progress(name+" · 升级材料已选 "+i+"/"+need);
    }
    // A changed final preview invalidates the previously confirmed batch.
    r.sleep(260);r.watch();
    verifyBooks(name,need,epoch,true,1);
    int last=basicStock();
    require(stock<0||last<0||stock==last,"初级社会指南库存有变化，未提交");
    Point go=exact("等级提升",1141,667,43,21);
    require(epoch==r.svc.focusEpoch&&go!=null,"未确认升级提交");
    if(stock>=need&&stock==last)
      MaterialLedger.observe(MaterialLedger.stock(r),Collections.singletonMap(GrowthPlan.BOOK[0],stock));
    Map<String,Integer> spent=new LinkedHashMap<>();
    spent.put(GrowthPlan.BOOK[0],-need);spent.put("冬谷币",-250*need);
    r.log("周常升级 · "+name+" · 初级社会指南 ×"+need+" · 经验 +"+(need*500)+" · 冬谷币 "+(250*need));
    r.progress(name+" · 提交升级，等待结果");
    MaterialLedger receipt=change(go,"周常升级",spent);
    afterUpgrade(false);
    if(stock>=need&&stock==last&&title("器者升级")&&upgradeName(name)&&books()==0&&basicStock()==stock-need){
      receipt.confirmed();return null;
    }
    // A cleared selection alone is not a transaction receipt.
    return receipt;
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
    FavorBook.Progress value=FavorGain.confirmed(FavorBook.progress(this));
    return value==null?null:new int[]{value.current,value.limit};
  }
  boolean sharePage()throws Exception{
    return title("感应")&&exact("同享",1107,639,50,24)!=null;
  }
  int giftCount(int x)throws Exception{
    if(!teal(x+41,429,2,195))return -1;
    // The diamond is the selected quantity. The number below it is stock.
    for(int width:new int[]{28,34,38}){
      int n=integer(r.v.east.line(x,429,width,22));
      if(n>0&&n<=WeeklyProject.GOAL[0])return n;
    }
    return -1;
  }
  int preview(int x,int count,FavorBook.Progress start,int step,long epoch)throws Exception{
    // Wait for the selected quantity AND the matching XP. Never tap again
    // to resolve a stale frame, a moving digit or an uncertain receipt.
    for(int frame=0;frame<5;frame++){
      if(frame>0){r.sleep(240);r.watch();}
      require(epoch==r.svc.focusEpoch,"同享页面变化");
      if(!FavorNode.undimmed(r.v)||!sharePage()||!text("全部清空")||giftCount(x)!=count)continue;
      int[] after=giftExp();
      if(after==null||after[1]!=start.limit||after[0]<=start.current)continue;
      if(step==0||after[0]==start.current+count*step)return after[0];
    }
    throw new Exception("周常 · 第 "+count+" 件的数量与感应增量未能核对，本批未提交");
  }
  FavorBook.Progress giftResult;
  int gift(String name,int need)throws Exception{
    giftResult=null;
    require(need>0&&need<=WeeklyProject.GOAL[0],"同享剩余件数异常");
    FavorPromotion promotion=new FavorPromotion(r);
    actor(name,promotion.book);
    long epoch=r.svc.focusEpoch;
    // Only the selected weekly recipient, and only while the objective is short.
    // Always verify the committed XP, never unlock based on a gift preview.
    FavorBook.Progress start=promotion.openAndPromote(name,false);
    if(start.capped()){
      r.log("同享 · "+name+(start.level==10?" 已满级":" 已达到设置的突破上限 "+start.level+" 级"));
      giftResult=start;
      return 0;
    }
    if(promotion.levels>0)r.progress(name+" · 已突破至 "+start.display()+" · 继续送 "+need+" 件");
    require(epoch==r.svc.focusEpoch&&FavorNode.undimmed(r.v)&&sharePage()&&text("一键选择")&&!text("全部清空"),"未确认同享初始状态");
    int x=0;
    for(int col:new int[]{1057,1159})
      if(teal(col-38,428,2,115)&&teal(col+38,428,2,115)){x=col;break;}
    if(x==0)return 0;
    int count=0,previous=start.current,step=0;
    while(count<need&&previous<start.limit){
      r.v.east.click(this,x,429,415);
      previous=preview(x,++count,start,step,epoch);
      r.progress(name+" · 同享物资已选 "+count+"/"+need);
      if(count==1)step=previous-start.current;
    }
    r.sleep(320);r.watch();
    int confirmed=preview(x,count,start,step,epoch);
    r.progress(name+" · 提交同享 "+count+" 件，等待结果");
    submit(exact("同享",1107,639,50,24));
    giftResult=new FavorBook.Progress(start.level,confirmed,start.limit);
    return count;
  }
}
