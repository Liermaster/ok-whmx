package cn.wuhua.daybook;

import java.util.*;
import org.json.*;
import static cn.wuhua.daybook.Store.put;

/** One active event per account. A countdown identifies reruns even when titles repeat.
 * A rescan can settle a pending debit only with matching account, edition, amount and quota. */
final class SeasonBook {
  static final int MAX=9999;
  static final long DRIFT=180000L;
  final Store store;
  final String account,key;
  JSONObject data;
  String revision;
  private final Runner owner;
  final boolean anonymous;
  SeasonBook(Store store,JSONObject profile){this(store,profile,null);}
  SeasonBook(Store store,JSONObject profile,Runner run){
    owner=run;
    anonymous=run!=null&&!run.scope.owns(run);
    this.store=store;account=anonymous?"":Store.accountKey(profile);key="eventMarket/"+account;
    if(anonymous){revision="{}";data=new JSONObject();return;}
    revision=store.prefs.getString(key,"{}");
    try{data=new JSONObject(revision);}catch(JSONException e){throw new IllegalStateException("活动清单损坏，请保留记录",e);}
  }
  void save(){
    if(anonymous)return;
    if(owner!=null&&!owner.scope.owns(owner))throw new IllegalStateException("游戏账号或窗口已变化，本次资料未保存");
    synchronized(SeasonBook.class){
      if(account.isEmpty())throw new IllegalStateException("请先选择账号");
      if(!revision.equals(store.prefs.getString(key,"{}")))throw new IllegalStateException("活动资料已更新，请重新打开");
      String next=data.toString();
      if(!store.prefs.edit().putString(key,next).commit())throw new IllegalStateException("活动记录保存失败");
      revision=next;
    }
  }
  String name(){return data.optString("name");}
  String coin(){return data.optString("coin");}
  int balance(){return data.optInt("balance",-1);}
  boolean live(){return !name().isEmpty()&&System.currentTimeMillis()<data.optLong("until");}
  boolean differentBoard(){
    if(name().isEmpty())return false;
    if(!EventBoard.EVENT.equals(name())||!live())return true;
    try{
      String ends=store.asset("events.json").getJSONObject(name()).getString("endsAt");
      return Math.abs(java.time.Instant.parse(ends).toEpochMilli()-data.optLong("until"))>DRIFT;
    }catch(Exception missing){return true;}
  }
  boolean same(String title,long until){
    return !title.isEmpty()&&name().equals(title)&&until>0&&Math.abs(until-data.optLong("until"))<=DRIFT;
  }
  boolean edition(String title,long until){
    boolean changed=!same(title,until);
    if(changed){
      JSONObject old=pending();
      data=new JSONObject();put(data,"receipt",old);
      put(data,"name",title);put(data,"until",until);
    }
    return changed;
  }
  static class Item {
    final String name,id;final int price,left,limit;
    Item(String n,int p,int l,int max){
      name=n;price=p;left=l;limit=max;
      id=TradeBook.key(n)+"/"+p+"/"+max;
    }
    Item(JSONArray a)throws JSONException{this(a.getString(0),a.getInt(1),a.getInt(2),a.getInt(3));}
    JSONArray row(){return new JSONArray().put(name).put(price).put(left).put(limit);}
  }
  LinkedHashMap<String,Item> items(){
    LinkedHashMap<String,Item> map=new LinkedHashMap<>();
    JSONArray rows=data.optJSONArray("items");
    if(rows!=null)try{
      for(int i=0;i<rows.length();i++){Item o=new Item(rows.getJSONArray(i));map.put(o.id,o);}
    }catch(JSONException ex){throw new IllegalStateException("请重新读取活动商店");}
    return map;
  }
  JSONArray chapters(){JSONArray a=data.optJSONArray("chapters");return a==null?new JSONArray():a;}
  JSONObject plan(){JSONObject p=data.optJSONObject("plan");return p==null?new JSONObject():p;}
  JSONObject pending(){return data.optJSONObject("receipt");}
  void plan(JSONObject a){put(data,"plan",a);}
  static long total(Map<String,Item> items,JSONObject draft){
    long cost=0;for(Item o:items.values())cost+=(long)o.price*draft.optInt(o.id);return cost;
  }
  String issue(JSONObject draft){return issue(draft,true);}
  String issue(JSONObject draft,boolean funds){
    if(!live())return "活动已结束或尚未读取，请检查活动更新";
    if(pending()!=null)return "上次兑换未核实，请先核对扣款";
    if(!data.optBoolean("verified")||balance()<0)return "请先刷新活动商店";
    if(draft.length()==0)return "请先选择商品并保存清单";
    Map<String,Item> offers=items();
    for(Iterator<String> it=draft.keys();it.hasNext();){
      String k=it.next();Item o=offers.get(k);int n=draft.optInt(k);
      if(o==null||o.price<=0||n<1||n>MAX||n>o.left)return "商品或限购已变化，请重新选择";
    }
    if(funds&&total(offers,draft)>balance())return coin()+"不足";
    return null;
  }
  void refreshForOrder(String token,String branch,int fresh){
    if(!live()||pending()!=null||fresh<0||token.isEmpty()||!token.equals(coin())
        ||!branch.isEmpty()&&!branch.equals(data.optString("shop")))
      throw new IllegalStateException("活动期次、代币或待核对清单已变化，未提交");
    cash(fresh);
    save();
  }
  void cash(int n){
    if(n<0)throw new IllegalArgumentException();
    if(!data.has("first"))put(data,"first",n);
    put(data,"balance",n);put(data,"time",System.currentTimeMillis());data.remove("estimate");
  }
  boolean catalog(String title,String token,int count,Map<String,Item> found){
    boolean reset=!token.equals(coin())||!title.equals(data.optString("shop"));
    // A line outside the plan can move or be partly hidden at a scroll seam.
    // Only invalidate selections whose own SKU, price or cap disappeared.
    for(Iterator<String> it=plan().keys();it.hasNext();)if(!found.containsKey(it.next()))reset=true;
    if(reset)plan(new JSONObject());
    if(!token.equals(coin()))data.remove("first");
    put(data,"coin",token);put(data,"shop",title);cash(count);
    JSONArray a=new JSONArray();for(Item o:found.values())a.put(o.row());
    put(data,"items",a);put(data,"verified",true);
    if(pending()==null&&plan().length()>0&&issue(plan())!=null){plan(new JSONObject());reset=true;}
    return reset;
  }
  void story(String branch,JSONArray titles){
    if(!branch.equals(data.optString("story")))data.remove("seen");
    put(data,"story",branch);put(data,"chapters",titles);put(data,"storyTime",System.currentTimeMillis());
  }
  boolean seen(String name){return data.optJSONObject("seen")!=null&&data.optJSONObject("seen").has(name);}
  void complete(String name){
    JSONObject seen=data.optJSONObject("seen");if(seen==null)seen=new JSONObject();
    put(seen,name,true);put(data,"seen",seen);save();
  }
  int count(){
    JSONArray a=chapters();int count=0;for(int i=0;i<a.length();i++)if(seen(a.optString(i)))count++;
    return count;
  }
  void begin(Item o,int q){
    if(anonymous||owner!=null&&owner.scope.mode!=RunScope.Mode.PROFILE)throw new IllegalStateException("查看模式不能兑换");
    if(issue(plan())!=null||plan().optInt(o.id)!=q||q>o.left)throw new IllegalStateException("活动清单或库存已变化");
    JSONObject row=new JSONObject();
    put(row,"id",o.id);put(row,"name",o.name);put(row,"qty",q);put(row,"coin",coin());
    put(row,"before",balance());put(row,"cost",q*o.price);put(row,"until",data.optLong("until"));
    put(row,"shop",data.optString("shop"));put(row,"left",o.left);
    put(data,"receipt",row);save();
  }
  // Reconcile only the original account's still-pending, limited offer.
  // The normal post-submit path has its own receipt. A later scan needs
  // independent evidence from both the wallet and the remaining quota.
  String mismatch="";
  private boolean mismatch(String why){mismatch=why;return false;}
  boolean reconcile(String shop,String token,int actual,Map<String,Item> found){
    mismatch="";
    JSONObject r=pending();
    if(r==null||!live()||actual<0||r.optLong("until")!=data.optLong("until"))
      return mismatch("待核对记录与当前期次不符");
    if(!token.equals(coin())||!token.equals(r.optString("coin"))||
        !shop.equals(data.optString("shop"))||!shop.equals(r.optString("shop",shop)))
      return mismatch("商店或代币名称有变动");
    Map<String,Item> previous=items();
    String id=r.optString("id");
    Item saved=previous.get(id),current=found.get(id);
    if(saved==null||saved.limit<=0||!id.equals(saved.id)||!saved.name.equals(r.optString("name")))
      return mismatch("原商品缺少可核对的限购信息");
    if(current==null||!id.equals(current.id)||saved.price!=current.price||saved.limit!=current.limit)
      return mismatch("未匹配原商品 "+saved.name+" · 已读 "+found.size()+" 种");
    int n=r.optInt("qty"),before=r.optInt("before",-1),cost=r.optInt("cost");
    // Old receipts have no "left". Only trust the unmodified pre-order snapshot.
    int left=r.optInt("left",balance()==before?saved.left:-1);
    if(n<1||n>MAX||n>left||left>saved.limit||n!=plan().optInt(id)||cost<=0||(long)saved.price*n!=cost)
      return mismatch("原扣款数量与已保存清单不符");
    if(before-actual!=cost)return mismatch("预计余额 "+(before-cost)+"，读到 "+actual);
    if(current.left!=left-n)return mismatch(saved.name+" 预计剩余 "+(left-n)+" 次，读到 "+current.left+" 次");
    // Unselected cards are not required to prove this debit. All selected
    // lines must still exist with the approved price/cap and adequate quota.
    for(Iterator<String> it=plan().keys();it.hasNext();){
      String k=it.next();
      if(!k.equals(id)&&(!previous.containsKey(k)||!found.containsKey(k)||!k.equals(found.get(k).id)||
          plan().optInt(k)>found.get(k).left))
        return mismatch("其他商品限购有变化 · "+k);
    }
    if(total(found,plan())-cost>actual)return mismatch("核对后余额不足以完成清单");
    plan().remove(id);
    data.remove("receipt");
    return true;
  }
  // Intermediate lines have an observed quota delta but only a projected wallet.
  // A crash cannot re-submit that line. Reopen the wallet before a new batch.
  void finishQuota(Item seen){
    JSONObject r=pending();
    if(r==null||seen==null||seen.limit<=0||!seen.id.equals(r.optString("id"))||
       seen.left!=r.optInt("left",-1)-r.optInt("qty")||!live())
      throw new IllegalStateException("未确认活动商品限购，已暂停");
    finish(r.optInt("before")-r.optInt("cost"),true);
  }
  void finishReward(){
    JSONObject r=pending();
    if(r==null||!live())throw new IllegalStateException("活动已切换");
    finish(r.optInt("before")-r.optInt("cost"),true);
  }
  void finish(int actual){finish(actual,false);}
  private void finish(int actual,boolean estimate){
    JSONObject r=pending();
    if(r==null||actual<0||!r.optString("coin").equals(coin())||r.optLong("until")!=data.optLong("until")||
       r.optInt("before")-actual!=r.optInt("cost"))throw new IllegalStateException("活动代币扣款未核实，已暂停");
    LinkedHashMap<String,Item> offers=items();
    Item o=offers.get(r.optString("id"));
    if(o==null)throw new IllegalStateException("扣款商品待核对");
    if(o.limit>0)offers.put(o.id,new Item(o.name,o.price,o.left-r.optInt("qty"),o.limit));
    plan().remove(o.id);data.remove("receipt");
    catalog(data.optString("shop"),coin(),actual,offers);
    if(estimate)put(data,"estimate",true);
    save();
  }
  String summary(){
    if(!live())return name().isEmpty()?"请先检查活动更新":name()+" · 已过期，请重新读取";
    return name()+" · "+(data.optBoolean("verified")?items().size()+" 种商品":"商店待核对")+" · 剧情 "+count()+"/"+chapters().length();
  }
}
