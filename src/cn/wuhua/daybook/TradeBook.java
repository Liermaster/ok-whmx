package cn.wuhua.daybook;

import org.json.*;
import java.util.*;
import java.text.SimpleDateFormat;

/** The receipt, plan and currency balances share one atomic, account-scoped record.
 * A quantity always means purchases, regardless of the bundle size shown by the game. */
final class TradeBook {
  static final String[] SHOPS={"招集易市","符牒易市","石墨易市","资源仓库"};
  static final String[] SHELVES={"简要货架","进阶货架","机密货架","积分货架","符牒易市","石墨易市","资源仓库"};
  static final String[] COINS={"简要分析报告","进阶分析报告","机密分析报告","请调积分","游历符牒","石墨纪念币","研习证明"};
  static final int MAX=9999;
  static class Offer {
    final int shelf,price,limit;
    final String name,id;
    boolean textOnly(){return (shelf==2&&(name.endsWith("合同")||name.endsWith("徽章")))||shelf==4&&(name.endsWith("游历）")||name.endsWith("（昔时）")||name.endsWith("（今游）"));}
    Offer(int s,String name,int price,int limit){
      this.shelf=s;this.name=name;this.price=price;this.limit=limit;
      id=s+"/"+key(name);
    }
  }
  static String productName(String raw){
    return GrowthPlan.normal(raw).replace('鱗','鳞').replace('鑽','钻').replace('條','条').replace('幣','币');
  }
  static String key(String s){return Vision.norm(productName(s));}
  static final Map<String,Offer> offers=new LinkedHashMap<>();
  static void add(int shelf,String list){
    for(String entry:list.split(" ")){
      String[] a=entry.split("/");
      Offer item=new Offer(shelf,a[0],Integer.parseInt(a[1]),a.length==3?Integer.parseInt(a[2]):0);
      offers.put(item.id,item);
    }
  }
  static {
    add(0,"鎏金石墨条/72/40 錾银石墨条/36/60 饰铜石墨条/18/10 灰珀碎片涂料/1/10 加速密钥/50/3 请调券/200/4 多棱灰珀/150/1 绝密制造申请/300/10 高级制造申请/100/5 冬谷币/10/20 核定牌自选包II/20/20 核定牌自选包I/10/40 考核自选包II/20/60 考核自选包I/10/60");
    add(1,"通行金卡/30/5 绝密制造申请/50/10 高级制造申请/20/5 鳞钻石墨条/30/20 鎏金石墨条/25/40 錾银石墨条/20/10 考核自选包III/3/60");
    add(2,"所遇之欣/15/5 回溯核心/35/1 移星珀片/30/4 核定牌自选包V/1/10");
    for(int s=0;s<=2;s++)for(String name:GrowthPlan.MATERIALS[s+1])
      add(s,name+new String[]{"/10/60","/3/30","/1/20"}[s]);
    add(1,"资质证明I/1/20 加速密钥/10/10 请调券/30/10 超律制造申请/100/5 核定牌自选包III/6/20 核定牌自选包II/3/40 考核自选包IV/6/60");
    add(2,"资质证明IV/1/10 超律制造申请/29/5 绝密制造申请/9/5 鳞钻石墨条/6/5 鎏金石墨条/3/5 深度社会学/1/10 冬谷币/1/10 广彩描金壶合同/25/1 广彩描金壶徽章/25/6 浑天仪合同/25/1 浑天仪徽章/25/6 敦煌飞天合同/25/1 敦煌飞天徽章/25/6 请调券/5/20 通行红卡/23/4");
    for(String job:"宿卫 战略 构术 远击 轻锐".split(" "))add(2,"盈级装备匣·"+job+"/40/1");
    add(3,"特调合同（特出）/3000/1 通行红卡/1000/4 请调券/100/10 多棱灰珀/2/250 冬谷币/30/30");
    add(4,"衣装券/10 石墨纪念币/10");
    for(String n:"十二花卉杯 洛神赋图 千里江山图 银香囊 溪山行旅图 雪景寒林图 愿望杯 断臂维纳斯 商鞅方升 五弦琵琶 彩凤鸣岐 莫高窟220 铜坐龙 亚长牛尊 五星出东方 白釉绿彩瓶".split(" "))add(4,n+"（游历）/150/1");
    add(4,"铜壶滴漏（短途游历）/150/1 麟趾马蹄金（短途游历）/150/1 铜坐龙（短途游历）/150/1 亚长牛尊（短途游历）/150/1 青铜仙鹤（昔时）/150/1 青铜仙鹤（今游）/150/1");
    add(5,"焕光珀片/500/8");
    for(String job:"轻锐 远击 战略 构术 宿卫".split(" "))add(5,"盈级装备匣·"+job+"/4000");
    add(5,"鳞钻石墨条/100 绝密制造申请/300 鎏金石墨条/75 高级制造申请/100 錾银石墨条/20 饰铜石墨条/10");
    add(6,"中级社会指南/1/40 进阶社会学/4/20 高级社会指南/2/30 资质证明IV/20/5");
  }
  static int period(long now){
    Calendar c=Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
    c.setTimeInMillis(now-4L*3600000);
    return c.get(Calendar.YEAR)*100+c.get(Calendar.MONTH)+1;
  }
  static String stamp(long time){
    if(time<=0)return "尚未读取";
    SimpleDateFormat f=new SimpleDateFormat("MM/dd HH:mm",Locale.CHINA);
    f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));return f.format(new Date(time));
  }
  final Store store;
  final String account;
  final JSONObject data;
  String revision;
  TradeBook(Store store,JSONObject p){
    this.store=store;account=Store.accountKey(p);
    revision=store.prefs.getString("market/"+account,"{}");
    try{data=new JSONObject(revision);}catch(JSONException e){throw new IllegalStateException("兑换记录损坏，请保留数据",e);}
  }
  void save(){
    if(account.isEmpty())throw new IllegalStateException("请先设置当前账号");
    String key="market/"+account;
    synchronized(TradeBook.class){
      if(!revision.equals(store.prefs.getString(key,"{}")))throw new IllegalStateException("库存已变化，请重新打开清单");
      String next=data.toString();
      if(!store.prefs.edit().putString(key,next).commit())throw new IllegalStateException("未能保存兑换记录");
      revision=next;
    }
  }
  JSONObject plan(){
    JSONObject result=data.optJSONObject("plan");
    return result==null?new JSONObject():result;
  }
  void plan(JSONObject items){Store.put(data,"plan",items);}
  int original(int s){return data.optInt("first"+s,-1);}
  int balance(int s){return data.optInt("now"+s,-1);}
  void read(int s,int n){
    if(n<0)throw new IllegalArgumentException();
    if(original(s)<0)Store.put(data,"first"+s,n);
    data.remove("estimate"+s);
    Store.put(data,"now"+s,n);Store.put(data,"time"+s,System.currentTimeMillis());
  }
  String when(int s){return stamp(data.optLong("time"+s));}
  static int epoch(Offer o){return o.shelf==4?1:period(System.currentTimeMillis());}
  int left(Offer o){
    if(data.optInt("period"+o.id)!=epoch(o))return -1;
    return data.optInt("left"+o.id,-1);
  }
  void quota(Offer o,int remaining){
    if(remaining<0||remaining>(o.limit==0?MAX:o.limit))return;
    Store.put(data,"left"+o.id,remaining);Store.put(data,"period"+o.id,epoch(o));
  }
  static long cost(JSONObject items,int shelf){
    long amount=0;
    for(Offer o:offers.values())if(o.shelf==shelf)amount+=(long)o.price*items.optInt(o.id);
    return amount;
  }
  long spare(int shelf){return balance(shelf)-cost(plan(),shelf);}
  static String totals(JSONObject items){
    StringJoiner parts=new StringJoiner("、");
    for(int s=0;s<COINS.length;s++)if(cost(items,s)>0)parts.add(COINS[s]+" ×"+cost(items,s));
    return parts.toString();
  }
  String issue(JSONObject items,boolean growth){
    if(account.isEmpty())return "请先选择账号";
    if(pending()!=null)return "上次扣款未确认，请先在资料工具核对代币";
    if(items.length()==0)return "请先勾选兑换商品";
    for(Iterator<String> it=items.keys();it.hasNext();){
      String id=it.next();Offer o=offers.get(id);int q=items.optInt(id);
      if(o==null||q<1||q>MAX)return "清单商品或次数无效";
      if(balance(o.shelf)<0)return "请先在资料工具读取"+COINS[o.shelf];
      if((growth?spare(o.shelf):balance(o.shelf))<cost(items,o.shelf))return COINS[o.shelf]+"不足";
      if(left(o)<0)return o.name+" · 请先刷新可兑次数";
      if(q+(growth?plan().optInt(o.id):0)>left(o))return o.name+" · 可兑次数不足";
    }
    return null;
  }
  JSONObject pending(){return data.optJSONObject("receipt");}
  void refreshReceipt(int shelf,boolean verified){
    JSONObject tx=pending();if(tx==null)return;
    Offer o=offers.get(tx.optString("id"));
    if(o!=null&&o.shelf==shelf)Store.put(tx,"refreshed",verified);
  }
  void resolveReceipt(String expected,boolean paid){
    JSONObject tx=pending();
    if(tx==null||!tx.optString("id").equals(expected))throw new IllegalStateException("待核对记录已变化");
    if(offers.containsKey(expected)&&!tx.optBoolean("refreshed"))throw new IllegalStateException("请先读取兑换库存");
    // A retired offer has no current quota or trustworthy new name. Archive
    // the explicit user decision without converting it into a new order.
    if(!offers.containsKey(expected)){
      Store.put(tx,"resolved",paid?"已兑换":"未兑换");
      Store.put(tx,"resolvedAt",System.currentTimeMillis());
      Store.put(data,"lastRetiredReceipt",tx);
    }
    if(!offers.containsKey(expected)||paid&&!tx.optBoolean("growth"))plan().remove(expected);
    data.remove("receipt");save();
  }
  void begin(Offer o,int q,boolean growth){
    if(pending()!=null||q<1||q+(growth?plan().optInt(o.id):0)>left(o)||q>MAX||balance(o.shelf)<cost(plan(),o.shelf)+(growth?q*o.price:0)||(!growth&&plan().optInt(o.id)!=q))
      throw new IllegalStateException("库存或清单已变化");
    JSONObject t=new JSONObject();
    Store.put(t,"id",o.id);Store.put(t,"qty",q);Store.put(t,"before",balance(o.shelf));
    Store.put(t,"name",o.name);Store.put(t,"shelf",o.shelf);
    Store.put(t,"period",epoch(o));Store.put(t,"growth",growth);Store.put(t,"left",left(o));
    Store.put(data,"receipt",t);save();
  }
  String balanceText(int s){
    return (data.optBoolean("estimate"+s)?"预计 ":"")+TradeProject.num(balance(s));
  }
  void finishQuota(Offer seen,int left){
    JSONObject t=pending();
    if(t==null||seen==null||seen.limit<=0||!seen.id.equals(t.optString("id"))||
       t.optInt("period")!=epoch(seen)||left<0||left!=t.optInt("left",-1)-t.optInt("qty"))
      throw new IllegalStateException("未确认易物所商品限购，已暂停");
    finish(t.optInt("before")-t.optInt("qty")*seen.price,true);
  }
  void finish(int actual){finish(actual,false);}
  private void finish(int actual,boolean estimate){
    JSONObject t=pending();Offer o=offers.get(t.optString("id"));int q=t.optInt("qty");
    if(o==null||actual<0||t.optInt("before")-actual!=q*o.price)throw new IllegalStateException("扣款未核实，已暂停");
    read(o.shelf,actual);
    if(estimate)Store.put(data,"estimate"+o.shelf,true);
    if(t.optInt("period")==epoch(o)&&o.limit>0)quota(o,t.optInt("left")-q);
    if(!t.optBoolean("growth"))plan().remove(o.id);
    data.remove("receipt");save();
  }
}
