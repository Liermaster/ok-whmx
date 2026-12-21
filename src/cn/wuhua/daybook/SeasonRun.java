package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;
import static cn.wuhua.daybook.SeasonSight.*;
import static cn.wuhua.daybook.SeasonBook.*;
import static cn.wuhua.daybook.Store.put;

/** The overview is the only place allowed to bind an activity, a countdown and currency.
 * Reading a chapter list never enters a chapter. A purchase requires an approved snapshot. */
final class SeasonRun {
  final Runner r;
  final Vision v;
  final SeasonSight screen;
  final SeasonBook book;
  String event;long until;
  SeasonRun(Runner r){
    this.r=r;v=r.v;screen=new SeasonSight(v);book=new SeasonBook(r.store,r.p,r);
  }
  void check(boolean ok,String detail)throws Exception{if(!ok)throw new Exception(detail);}
  void fresh(int wait)throws Exception{r.sleep(wait);r.watch();}
  void tap(Point p,int wait)throws Exception{
    check(p!=null,"未确认活动入口");r.touch(p);fresh(wait);
  }
  void back()throws Exception{tap(r.pageBack(),1263);}
  boolean overview()throws Exception{
    String title=screen.title();
    return !title.isEmpty()&&!GameReader.sideBanner(title)&&screen.until()>0&&EventLayout.overview(v.analyze().event());
  }
  void checkFront()throws Exception{
    check(event.equals(screen.title())&&Math.abs(screen.until()-until)<=DRIFT,"活动或期次已变化，请重新检查活动");
  }
  Point banner()throws Exception{return banner(Collections.emptyList());}
  static boolean exclude(String label){
    return GameReader.sideBanner(label)||label.matches(".*(?:舟师[厉历]兵|购买|商城|充值|礼包|领取|公告|商店|特惠|通行证).*");
  }
  Point banner(List<Integer> tried)throws Exception{
    // Rank entire cards. A small subtitle in the newcomer card is not an event.
    List<Ocr.Word> words=new ArrayList<>(screen.all());
    GameReader.Screen home=new GameReader.Screen(words);
    HomeBanners layout=HomeBanners.locate(v.pixels,home);
    words.addAll(v.words(v.anchored(new Rect(4,83,245,305),0,0)));
    List<Integer> rows=new ArrayList<>();
    if(layout!=null)for(int i=0;i<layout.count();i++)rows.add(layout.center(i));
    else for(Ocr.Word w:words){
      if(!in(w,v.leftX(68),95,v.leftX(229),290)||!PublicUpdates.name(clean(w.text)))continue;
      if(rows.stream().noneMatch(c->Math.abs(c-y(w))<32))rows.add(y(w));
    }
    Set<String> known=new LinkedHashSet<>();
    if(book.live())known.add(book.name());
    for(Map.Entry<String,String> e:new GameData(r.store).eventStatus.entrySet())
      if("开放中".equals(e.getValue())&&!exclude(e.getKey()))known.add(e.getKey());
    Map<String,Point> matches=new LinkedHashMap<>();
    for(String n:known){
      Point p=HomeBanners.entry(r.store,v.pixels,n);
      if(p==null&&n.equals(EventBoard.EVENT))p=v.matchLayout("shyl",new Rect(4,77,254,309));
      if(p!=null)matches.put(n,p);
    }
    if(layout==null)for(Point p:matches.values())if(rows.stream().noneMatch(c->Math.abs(c-p.y)<32))rows.add(p.y);
    Point best=null;int rank=0;
    for(int center:rows){
      if(tried.stream().anyMatch(c->Math.abs(c-center)<30))continue;
      boolean skip=false;int score=0,hitX=v.leftX(132);
      for(Ocr.Word w:words){
        if(!in(w,v.leftX(43),center-26,v.leftX(262),center+26))continue;
        String n=clean(w.text);
        if(exclude(n)){skip=true;break;}
        if(!PublicUpdates.name(n)||n.equals("活动"))continue;
        int weight=known.contains(n)?(n.equals(book.name())?6:4):1;
        if(weight>score){score=weight;hitX=w.box.centerX();}
      }
      if(skip)continue;
      for(Map.Entry<String,Point> e:matches.entrySet())if(Math.abs(e.getValue().y-center)<=25)
        score=Math.max(score,e.getKey().equals(book.name())?5:3);
      if(score>rank){rank=score;best=new Point(hitX,center);}
    }
    return best;
  }
  boolean exitSide()throws Exception{
    String title=screen.title();
    if(!exclude(title)||r.homeScreen())return false;
    fresh(225);
    if(!title.equals(screen.title()))return false;
    Point p=new GameReader(r).back(new GameReader.Screen(screen.all()));
    if(p==null)return false;
    r.progress("返回主页 · 跳过"+title);
    tap(p,1290);
    return r.homeScreen();
  }
  boolean open(boolean scanning)throws Exception{
    List<Integer> tried=new ArrayList<>();
    while(!overview()){
      if(tried.size()>=3||!r.homeScreen()&&!exitSide())return false;
      Point p=banner(tried);if(p==null)return false;
      fresh(215);
      if(!r.homeScreen())return false;
      Point again=banner(tried);
      if(again==null||Math.abs(p.y-again.y)>14)return false;
      tried.add(again.y);
      tap(again,1640);
      for(int i=0;i<5&&!overview()&&!exclude(screen.title());i++)fresh(474);
      if(!overview()&&!exitSide())return false;
    }
    event=screen.title();until=screen.until();fresh(315);checkFront();
    if(!scanning)check(book.live()&&book.same(event,until),"活动已换期，请先刷新活动资料，旧清单不会执行");
    return true;
  }
  // Only re-open the currency details from a verified, unchanged page.
  // During settlement the shop can be visible before the first tap works.
  boolean walletPage(String page,Point wallet)throws Exception{
    if(!page.equals(screen.title())||screen.dialog()||r.rewardVisible())return false;
    Point p=screen.wallet();
    return p!=null&&Math.abs(p.x-wallet.x)<=16&&Math.abs(p.y-wallet.y)<=9&&
        (page.equals(event)?overview():!screen.cards().isEmpty());
  }
  Token money()throws Exception{
    String page=screen.title();
    Point wallet=screen.wallet();
    check(!page.isEmpty()&&wallet!=null,"未找到活动代币");
    long epoch=r.svc.focusEpoch;
    for(int attempt=0;attempt<2;attempt++){
      if(attempt==0)tap(wallet,535);
      else{
        fresh(285);
        check(epoch==r.svc.focusEpoch,"活动窗口已切换，未能核实库存");
        // The detail may open in the gap just before a retry.
        if(!screen.dialog()){
          check(walletPage(page,wallet),"代币详情未打开，活动画面已变化");
          r.progress("等待结算结束 · 重新打开代币详情");
          tap(screen.wallet(),535);
        }
      }
      Token last=null;
      boolean seen=false;
      for(int i=0;i<6;i++){
        if(i>0)fresh(225);
        check(epoch==r.svc.focusEpoch,"活动窗口已切换，未能核实库存");
        Token now=screen.token();
        if(now!=null&&now.matches(last)){
          if(now.branch.isEmpty())now.branch=last.branch;
          tap(v.anchored(990,557,640,360),620);
          return now;
        }
        last=now;
        seen=seen||now!=null||screen.dialog();
        if(!seen&&i>=2&&walletPage(page,wallet))break;
      }
      if(seen)throw new Exception("代币详情未读稳，请刷新核对名称和完整库存");
    }
    throw new Exception("未能打开代币详情，请刷新核对库存");
  }
  Entry enter(boolean story,String name)throws Exception{
    checkFront();
    Entry link=screen.branch(name,story);
    if(link==null||!name.isEmpty()&&!name.equals(link.name))return null;
    fresh(207);checkFront();
    Entry again=screen.branch(link.name,story);
    check(again!=null&&again.name.equals(link.name)&&Math.abs(again.p.x-link.p.x)<26&&Math.abs(again.p.y-link.p.y)<18,"活动分区入口未稳定");
    tap(again.p,1120);
    for(int i=0;i<4;i++){
      String title=screen.title();
      if(!title.isEmpty()&&!title.equals(event)&&
          (title.equals(link.name)||title.equals(name)||link.name.endsWith(title)||link.name.startsWith(title)))
        return new Entry(title,link.p);
      fresh(382);
    }
    if(overview()){checkFront();return null;}
    throw new Exception("未确认"+link.name+"页面，未执行操作");
  }
  boolean contents(boolean story)throws Exception{
    return story?screen.enterStory()!=null&&!screen.chapters().isEmpty():screen.wallet()!=null&&!screen.cards().isEmpty();
  }
  Entry discover(boolean story,String hint)throws Exception{
    String cached=book.data.optString(story?"story":"shop");
    Set<String> candidates=new LinkedHashSet<>();
    if(!hint.isEmpty())candidates.add(hint);
    else{
      if(!cached.isEmpty())candidates.add(cached);
      Entry label=screen.branch("",story);
      if(label!=null)candidates.add(label.name);
      for(Entry node:screen.sections()){
        String s=node.name;
        if(!v.analyze().signs.isEmpty()&&!(story?STORY:SHOP).matcher(s).matches())continue;
        if(s.equals(event)||s.equals(book.data.optString(story?"shop":"story"))||
           (story?SHOP:STORY).matcher(s).matches()||s.matches(".*(?:关卡|战斗|讨伐|挑战|排行|作战|任务|签到|试炼|成就|教程|说明|规则|派遣|扫荡).*"))continue;
        candidates.add(s);
      }
    }
    for(String name:candidates){
      Entry link=enter(story,name);
      if(link==null)continue;
      for(int i=0;i<3;i++){
        if(link.name.equals(screen.title())&&contents(story))return link;
        fresh(347);
      }
      // Only use the back control of the child page we just verified.
      check(link.name.equals(screen.title()),"活动分区已切换，停止探查");
      back();checkFront();
    }
    return null;
  }
  static boolean consistent(Item a,Item b){
    return a.id.equals(b.id)&&a.left==b.left;
  }
  static class Stock {
    final LinkedHashMap<String,Item> items=new LinkedHashMap<>();
    final Set<String> conflicts=new HashSet<>();
    List<Card> previous=Collections.emptyList();
    void merge(Map<String,Card> page){
      List<Card> retained=new ArrayList<>();
      for(Card c:page.values()){
        Item a=c.item;
        Card best=c;
        if(!items.containsKey(a.id))for(Card prev:previous){
          if(!prev.overlaps(c))continue;
          if(prev.item.left!=a.left)conflicts.add(prev.item.id);
          if(prev.margin>=c.margin){
            a=prev.item;
            best=new Card(a,c.p,prev.margin,c.icon);
          }else items.remove(prev.item.id);
          break;
        }
        retained.add(best);
        Item old=items.get(a.id);
        if(old!=null&&!consistent(a,old))conflicts.add(a.id);
        items.put(a.id,a);
      }
      previous=retained;
    }
  }
  // Only compare the same product at its new position. An animated partial
  // card in the adjacent row must not invalidate a stable purchase target.
  static boolean sameCard(Card a,Card b){
    return a!=null&&b!=null&&consistent(a.item,b.item)&&ScreenGeometry.close(a.p,b.p,5);
  }
  static boolean settled(Map<String,Card> a,Map<String,Card> b,Map<String,Item> wanted){
    if(a.isEmpty()||b.isEmpty())return false;
    if(wanted!=null)for(Card fresh:b.values()){
      if(wanted.containsKey(fresh.item.id)){
        for(Card old:a.values())if(sameCard(old,fresh))return true;
        return false;
      }
    }
    if(!a.keySet().equals(b.keySet()))return false;
    for(String id:a.keySet())if(!sameCard(a.get(id),b.get(id)))return false;
    return true;
  }
  Card walk(String shop,Stock result,Map<String,Item> wanted)throws Exception{
    String previous="";int stalled=0;boolean reverse=false;
    for(int i=0;i<54;i++){
      check(shop.equals(screen.title())&&screen.wallet()!=null,"活动商店已变化");
      Map<String,Card> rows=screen.cards();
      boolean stable=false;
      for(int retry=0;retry<7;retry++){
        fresh(retry==0?193:380);
        check(shop.equals(screen.title())&&screen.wallet()!=null&&!screen.dialog(),"活动货架已变化");
        Map<String,Card> next=screen.cards();
        stable=settled(rows,next,wanted);
        rows=next;
        if(stable)break;
        r.progress("货架移动中，重新核对位置和剩余数量");
      }
      check(stable,"货架仍未稳定，保留清单");
      check(!rows.isEmpty(),"未读到带有价格及限购的商品");
      if(result!=null)result.merge(rows);
      if(wanted!=null){
        check(shop.equals(screen.title())&&screen.wallet()!=null&&!screen.dialog(),"离开活动货架，未兑换");
        for(Card c:rows.values()){
          Item target=wanted.get(c.item.id);
          if(target==null)continue;
          check(consistent(target,c.item),"可兑次数已变化，请重新读取");
          return c;
        }
      }
      String pos=signature(rows)+rows.values().iterator().next().p.y/12;
      stalled=pos.equals(previous)?stalled+1:0;
      if(stalled>=2){
        if(wanted==null){
          check(result.conflicts.isEmpty(),"限购次数有冲突，请刷新");
          return null;
        }
        if(reverse)throw new Exception("未找到清单中的商品 · "+wanted.values().iterator().next().name);
        reverse=true;stalled=0;
      }
      previous=pos;
      r.progress("读取"+shop+" · "+(result!=null?"已识别 "+result.items.size()+" 种":"查找剩余 "+wanted.size()+" 项"));
      boolean up=reverse;
      r.scrollList(()->shop.equals(screen.title())&&screen.wallet()!=null&&!screen.dialog(),()->{
        Point a=v.anchored(464,up?307:513,0,360),b=v.anchored(464,up?513:307,0,360);
        r.drag(a.x,a.y,b.x,b.y,947);
      });fresh(917);
    }
    throw new Exception("未确认活动货架到底");
  }
  void scanShop()throws Exception{scanShop(false);}
  void scanShop(boolean onlyShop)throws Exception{
    r.stage("检查活动商店",event+" · 读取活动代币");
    if(screen.wallet()==null)return;
    Token wallet=money();
    String hint=wallet.branch;
    if(onlyShop&&hint.isEmpty()){
      hint=book.data.optString("shop");
      Entry label=screen.branch("",false);
      if(hint.isEmpty()&&label!=null)hint=label.name;
      check(!hint.isEmpty(),"未找到明确的商店入口，未进入其他分区");
    }
    Entry shop=discover(false,hint);
    if(shop==null)return;
    check(wallet.branch.isEmpty()||wallet.branch.equals(shop.name),"代币说明与商店名称不符");
    Token count=money();
    check(wallet.matches(count),"商店与活动总览的代币不一致");
    Stock stock=new Stock();
    walk(shop.name,stock,null);
    check(!stock.items.isEmpty(),"商品清单为空");
    back();checkFront();
    JSONObject receipt=book.pending();
    if(receipt!=null&&receipt.optLong("until")==book.data.optLong("until")&&
        !book.reconcile(shop.name,count.name,count.n,stock.items)){
      // Keep the original invoice, list and pre-debit inventory together.
      r.log("活动兑换 · "+book.mismatch+"，已保留原清单");
      return;
    }
    boolean cleared=book.catalog(shop.name,count.name,count.n,stock.items);
    book.save();
    if(receipt!=null&&book.pending()==null){
      r.log("已核实上次兑换 · "+receipt.optString("name")+" ×"+receipt.optInt("qty")+
          " · "+count.name+" −"+receipt.optInt("cost")+" · 剩余 "+count.n+" · 未再下单");
    }
    r.log(shop.name+" · "+count.name+" "+count.n+" · "+stock.items.size()+" 种商品"+(cleared?" · 已刷新本期货架":""));
  }
  void turnPage(boolean forward)throws Exception{
    int x=forward?933:344,X=forward?344:933;
    String title=screen.title();
    r.listDrag(()->screen.enterStory()!=null&&title.equals(screen.title()),x,354,X,354,602);fresh(922);
  }
  LinkedHashMap<String,Point> stablePage(String title)throws Exception{
    check(screen.title().equals(title)&&screen.enterStory()!=null,"未确认剧情地图");
    LinkedHashMap<String,Point> a=screen.chapters();
    fresh(232);LinkedHashMap<String,Point> b=screen.chapters();
    check(!b.isEmpty()&&a.keySet().equals(b.keySet()),"剧情名称未稳定");
    return b;
  }
  LinkedHashMap<String,Point> firstPage(String title)throws Exception{
    LinkedHashMap<String,Point> a=stablePage(title);
    for(int i=0;i<16;i++){
      turnPage(false);LinkedHashMap<String,Point> b=stablePage(title);
      if(a.keySet().equals(b.keySet()))return b;
      a=b;
    }
    throw new Exception("剧情列表未确认开头");
  }
  JSONArray list(String title)throws Exception{
    LinkedHashMap<String,Point> a=firstPage(title);
    Set<String> names=new LinkedHashSet<>();
    for(int i=0;i<30;i++){
      names.addAll(a.keySet());r.progress("读取"+title+" · "+names.size()+" 节");
      turnPage(true);LinkedHashMap<String,Point> b=stablePage(title);
      if(a.keySet().equals(b.keySet()))return new JSONArray(names);
      a=b;
    }
    throw new Exception("剧情列表未确认到底");
  }
  void scanStory()throws Exception{
    r.stage("读取活动剧情",event+" · 只查看章节目录");
    Entry branch=discover(true,"");
    if(branch==null)return;
    if(screen.enterStory()==null){back();checkFront();return;}
    JSONArray a=list(branch.name);
    back();checkFront();
    book.story(branch.name,a);book.save();r.log(branch.name+" · 已读取 "+a.length()+" 节剧情");
  }
  void recover(String section,Exception error)throws Exception{
    r.svc.check(r.token);r.log(section+"待核对 · "+error.getMessage());
    r.watch();
    if(screen.token()!=null)tap(v.anchored(990,557,640,360),710);
    if(!overview()&&(screen.enterStory()!=null||!screen.cards().isEmpty()))back();
    checkFront();
  }
  String scan()throws Exception{return scan(true,true);}
  String scan(boolean market,boolean story)throws Exception{
    boolean reset=book.edition(event,until);
    if(market)put(book.data,"verified",false);
    if(story)put(book.data,"storyTime",0L);
    book.save();
    if(market)try{scanShop(!story);}catch(Exception e){recover("商店",e);}
    if(story)try{scanStory();}catch(Exception e){recover("剧情",e);}
    checkFront();
    String result=event+(reset?" · 新期":"");
    if(market)result+=(book.pending()!=null?" · 上次扣款待核实":"")+" · "+
        (book.data.optBoolean("verified")?"商店 "+book.items().size()+" 种":"商店待核对");
    if(story)result+=" · "+(book.data.optLong("storyTime")>0?"剧情 "+book.chapters().length()+" 节":"剧情待核对");
    return result+(book.anonymous?" · 仅本次查看，未写入账号":"");
  }
  // Dedicated actions pass the same profile gate as market exchanges.
  String run(String mode)throws Exception{
    check(!book.account.isEmpty(),"请核对活动账号");
    r.stage("定位活动","核对活动名称和本期结束时间");
    if(!overview()&&!r.homeScreen()&&!exclude(screen.title()))r.home();
    check(open(!mode.equals("seasonBuy")),"未确认当前主活动或倒计时");
    String result;
    switch(mode){
      case "seasonRead":result=scan(true,false);break;
      case "seasonChapters":result=scan(false,true);break;
      case "seasonBuy":result=buy();break;
      case "seasonStory":
        boolean changed=!book.same(event,until);
        if(changed||book.data.optLong("storyTime")==0){
          r.stage("更新本期活动",changed?"活动已换期，读取商店和剧情章节":"重新读取本期剧情章节");
          scan(changed,true);
        }
        result=stories();break;
      default:throw new Exception("不支持的活动操作");
    }
    checkFront();back();return result;
  }
  boolean orderReady(Item item,int qty)throws Exception{
    for(int j=0;j<3;j++){
      if(j>0)fresh(225);
      if(screen.order(item,qty))return true;
    }
    return false;
  }
  String buy()throws Exception{
    check(book.revision.equals(r.p.optString("approvedSeason")),"活动库存或清单已更新，请重新确认");
    String reason=book.issue(book.plan(),false);check(reason==null,reason);
    String shop=book.data.optString("shop");
    checkFront();
    Entry link=enter(false,shop);
    check(link!=null&&link.name.equals(shop),"商店名称已变化");
    r.stage("活动兑换 · 刷新余额",shop+" · 核对代币名称和完整库存");
    Token start=money();
    Map<String,Item> todo=book.items();
    todo.keySet().removeIf(id->!book.plan().has(id));
    r.svc.check(r.token);
    check(book.same(event,until),"活动已换期，未提交");
    int saved=book.balance();
    book.refreshForOrder(start.name,start.branch,start.n);
    long required=total(todo,book.plan());
    r.log("活动兑换 · "+start.name+" 余额 "+saved+" → "+start.n+" · 清单需 "+required);
    check(start.n>=required,"已刷新"+start.name+"余额 "+start.n+"，清单需 "+required+"，未下单");
    final long epoch=r.svc.focusEpoch;
    int finished=0,size=todo.size();
    while(!todo.isEmpty()){
      check(book.live()&&epoch==r.svc.focusEpoch,"活动期次或窗口已变化，已保留剩余清单");
      r.stage("活动兑换 · 查找商品",shop+" · 尚余 "+todo.size()+" 项");
      Card c=walk(shop,null,todo);
      Item o=todo.get(c.item.id);int n=book.plan().optInt(o.id);
      check(n>0&&n<=c.item.left&&book.balance()>=total(todo,book.plan()),"数量或余额有变化");
      r.stage("活动兑换 · "+(finished+1)+"/"+size,o.name+" ×"+n);
      tap(c.p,626);
      check(orderReady(o,1),"商品名称、单价或弹窗未确认 · "+o.name);
      int high=Math.min(o.left,book.balance()/o.price);
      boolean maximum=n>1&&high<=MAX&&high-n<n-1;
      int q=maximum?high:1;
      if(maximum){
        tap(v.anchored(824,382,640,360),457);
        check(orderReady(o,q),"最大兑换次数与限购不一致");
      }
      while(q!=n){
        int delta=q<n?1:-1;
        tap(v.anchored(delta>0?768:518,383,640,360),251);q+=delta;
        check(orderReady(o,q),"兑换次数或合计变化，未提交");
      }
      fresh(335);
      check(book.live()&&epoch==r.svc.focusEpoch&&screen.order(o,n),"未核实本期兑换总额");
      r.verifiedSubmit(v.middle.at(643,472),()->{
        book.begin(o,n);
        r.onUnsent(()->{book.data.remove("receipt");book.save();});
      },v.middle.at(640,384),
          v.middle.at(645,428),v.middle.at(455,204),v.middle.at(511,204));
      settle(shop,o,n,todo.size()==1,epoch);
      todo.remove(o.id);finished++;
      r.log("已换 "+o.name+" ×"+n+" · "+book.coin()+" −"+((long)n*o.price)+
          (book.data.optBoolean("estimate")?" · 预计剩余 ":" · 剩余 ")+book.balance());
    }
    back();
    return shop+" · 已兑换 "+finished+" 项 · "+book.coin()+"剩余 "+book.balance();
  }

  // Prefer the same card's quota delta on two settled frames. A missing
  // card is never a receipt. Unlimited/ambiguous lines need a wallet check.
  void settle(String shop,Item o,int n,boolean last,long epoch)throws Exception{
    int stable=0,delta=0,exact=0;
    boolean reward=false;
    int expectedBalance=book.balance()-o.price*n;
    for(int j=0;j<14;j++){
      fresh(j==0?605:310);
      check(epoch==r.svc.focusEpoch&&book.live(),"活动窗口或期次已变化，扣款待核对");
      if(r.rewardVisible()){r.dismissReward();reward=true;stable=exact=delta=0;continue;}
      if(!shop.equals(screen.title())||screen.wallet()==null||screen.dialog()||screen.cards().isEmpty()){
        stable=exact=delta=0;continue;
      }
      Card row=screen.cards().get(o.id);
      int expected=o.left-n;
      if(row!=null&&o.limit>0&&row.item.left!=expected&&row.item.left!=o.left)
        throw new Exception(o.name+" 限购变化与兑换数量不符，已暂停");
      String header=TradeRun.header(v,screen.wallet().x+Math.round(45*v.unitX()));
      boolean agrees=TradeRun.agrees(header,expectedBalance);
      exact=fullBalance(header)==expectedBalance?exact+1:0;
      delta=reward&&agrees&&!TradeRun.agrees(header,book.balance())?delta+1:0;
      if(++stable<2)continue;
      if(!last&&exact>=2){book.finish(expectedBalance);return;}
      // Fully redeemed cards can be sorted off screen. A reward plus a
      // matching change of header corroborates this line until the final read.
      if(!last&&delta>=2&&(o.limit==0||row==null||row.item.left==expected)){
        book.finishReward();return;
      }
      if(!last&&o.limit>0&&row!=null&&row.item.left==expected&&(header.isEmpty()||agrees)){
        // Check both frames, not just the first returned by the animation.
        fresh(212);
        if(r.rewardVisible()||!shop.equals(screen.title())||screen.wallet()==null||screen.dialog()){
          stable=0;continue;
        }
        Card repeat=screen.cards().get(o.id);
        if(repeat!=null&&repeat.item.left==expected){
          check(epoch==r.svc.focusEpoch&&book.live(),"活动窗口或期次已变化");
          book.finishQuota(repeat.item);return;
        }
      }
      if(!last&&o.limit>0&&stable<4&&j<13)continue;
      Token after=money();
      if(after.n==book.balance()&&after.name.equals(book.coin())){
        fresh(665);
        if(shop.equals(screen.title())&&screen.wallet()!=null&&!screen.dialog()&&!r.rewardVisible())after=money();
      }
      check(epoch==r.svc.focusEpoch&&book.live()&&book.coin().equals(after.name)&&
          (after.branch.isEmpty()||shop.equals(after.branch)),"活动代币或窗口已改变");
      book.finish(after.n);return;
    }
    throw new Exception("未确认扣款，已暂停且不会重复提交");
  }
  String stories()throws Exception{
    String title=book.data.optString("story");
    check(book.data.optLong("storyTime")>0&&!title.isEmpty(),"请先读取本期剧情");
    Entry branch=enter(true,title);
    if(branch==null){
      branch=discover(true,"");check(branch!=null,"本期未确认剧情入口");
      title=branch.name;
    }
    JSONArray order=list(title);
    if(!book.data.optString("story").equals(title)||!book.chapters().toString().equals(order.toString())){
      JSONArray again=list(title);
      check(order.toString().equals(again.toString()),"章节目录尚未稳定");
      book.story(title,order);book.save();
      r.log(title+" · 目录有更新，已重新核对 "+order.length()+" 节");
    }
    int count=0,limit=Math.max(0,r.p.optInt("seasonLimit"));
    LinkedHashMap<String,Point> rows=firstPage(title);
    for(int i=0;i<order.length()&&(limit==0||count<limit);i++){
      String name=order.getString(i);if(book.seen(name))continue;
      r.stage("活动剧情 · "+(i+1)+"/"+order.length(),name);
      for(int j=0;j<30&&!rows.containsKey(name);j++){
        turnPage(true);LinkedHashMap<String,Point> next=stablePage(title);
        if(next.keySet().equals(rows.keySet()))break;
        rows=next;
      }
      Point p=rows.get(name);
      check(p!=null&&book.live(),"未定位本期章节 · "+name);
      if(!screen.chosen(name,p))tap(p,567);
      int confirmed=0;
      for(int j=0;j<5;j++){
        if(j>0)fresh(234);
        confirmed=title.equals(screen.title())&&screen.chosen(name,p)?confirmed+1:0;
        if(confirmed>=2)break;
      }
      check(confirmed>=2,"未确认选中章节 · "+name);
      Point enter=screen.enterStory();check(enter!=null,"未找到进入剧情");r.submit(enter);
      play(title,name);
      rows=stablePage(title);check(rows.containsKey(name)||order.length()>rows.size(),"剧情结果待核对");
      book.complete(name);count++;r.log("已完成剧情 · "+name);
    }
    back();return title+" · 新完成 "+count+" 节 · 本期已处理 "+book.count()+"/"+order.length();
  }
  void play(String title,String name)throws Exception{
    r.sleep(1024);
    boolean skipped=false,fought=false,started=false;
    long end=r.elapsed()+78000;
    DemoSight battle=new DemoSight(r);
    while(r.elapsed()<end){
      r.watch();
      if(title.equals(screen.title())&&screen.enterStory()!=null){
        check(skipped||fought,"没有确认进入剧情，未标记完成");return;
      }
      if(r.rewardVisible()&&(skipped||fought)){r.dismissReward();r.sleep(885);continue;}
      Point skip=screen.skip();
      if(skip!=null){
        fresh(221);skip=screen.skip();
        if(skip!=null){r.progress(name+" · 跳过剧情");tap(skip,1294);skipped=true;}
        continue;
      }
      boolean prompt=false,risk=false;
      Point ok=null,launch=null;
      for(Ocr.Word w:screen.all()){
        String s=clean(w.text);
        if(in(w,337,222,913,413)&&s.matches(".*跳过.*(?:剧情|对话|故事|动画).*"))prompt=true;
        if(s.matches(".*(?:消耗|购买|充值|扣除|不足|解锁条件|未开放|补领).*"))risk=true;
        if(in(w,603,379,936,553)&&s.matches("确认|确定|跳过"))ok=at(w);
        if(in(w,1013,599,1225,706)&&s.equals("开始"))launch=at(w);
      }
      if(skipped&&prompt&&!risk&&ok!=null){tap(ok,1579);continue;}
      if(!started&&battle.prepared()){
        check(!risk&&launch!=null&&battle.free()&&battle.near("指定阵容",865,653,133,46)!=null,
              "剧情战斗需要消耗或调整阵容，已停止");
        fresh(380);
        check(battle.prepared()&&battle.free()&&battle.near("指定阵容",865,653,133,46)!=null,"未核实剧情战消耗");
        r.submit(launch);r.sleep(1700);started=true;continue;
      }
      if(!fought&&(battle.battle.deploy()||battle.battle.auto()!=TrialScreen.Auto.UNKNOWN&&battle.battle.error("pause",0,0)<30)){
        DemoFight fight=new DemoFight(r,battle,name,0);
        fight.storyTitle=title;
        check(fight.run(),"剧情战斗未通关");fought=true;end=r.elapsed()+75000;continue;
      }
      r.sleep(622);
    }
    throw new Exception(name+" · 未确认剧情结束，已保留现场");
  }
}
