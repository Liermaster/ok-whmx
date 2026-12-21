package cn.wuhua.daybook;

import java.util.*;
import org.json.*;

/** Per-channel, per-account warehouse. Mark the affected items before the click;
 * interrupted or unconfirmed transactions cannot be counted as successful. */
final class MaterialLedger {
  final Stock stock;
  final String id=UUID.randomUUID().toString(),source;
  final Map<String,Integer> changes;
  final Map<String,Long> previous=new HashMap<>();
  private final Map<String,String> snapshot=new HashMap<>();

  static Stock stock(Runner r){
    return new Stock(r.svc,r.p.optString("pkg"),r.p.optString("phone"));
  }
  static void write(Stock s,JSONObject rows)throws Exception{
    if(!s.db.edit().putString("records/"+s.key,rows.toString()).commit())
      throw new java.io.IOException("材料变动未能保存");
  }
  static void clear(JSONObject row){
    for(String k:new String[]{"transaction","source","delta","pending","updated"})row.remove(k);
  }
  static synchronized void observe(Stock s,Map<String,Integer> amounts)throws Exception{
    if(amounts.isEmpty())return;
    JSONObject rows=s.records();long now=System.currentTimeMillis();
    for(Map.Entry<String,Integer> item:amounts.entrySet()){
      if(item.getValue()<0)continue;
      JSONObject row=Discovery.group(rows,item.getKey());clear(row);
      row.put("value",String.valueOf(item.getValue())).put("observed",now).put("attempted",now)
         .put("confirmed",true).put("absent",item.getValue()==0).put("source","培养实读");
    }
    write(s,rows);
  }
  static Map<String,Integer> cost(JSONObject obj)throws Exception{
    Map<String,Integer> result=new LinkedHashMap<>();
    for(Iterator<String> it=obj.keys();it.hasNext();){
      String name=it.next();result.put(name,-obj.getInt(name));
    }
    return result;
  }
  static Map<String,Integer> drops(JSONArray stage,int runs){
    Map<String,Integer> result=new LinkedHashMap<>();
    if(runs<1)return result;
    for(String part:stage.optString(4).split("、")){
      java.util.regex.Matcher m=GrowthPlan.DROP.matcher(GrowthPlan.normal(part));
      if(m.matches()){
        long amount=Long.parseLong(m.group(2).replace(",",""));
        if(amount>0&&amount<=Integer.MAX_VALUE/runs)GrowthPlan.add(result,m.group(1),(int)amount*runs);
      }else if(part.equals("建立档案"))GrowthPlan.add(result,part,runs);
    }
    return result;
  }
  MaterialLedger(Runner r,String kind,Map<String,Integer> delta)throws Exception{
    source=kind;changes=new LinkedHashMap<>(delta);
    if(changes.isEmpty()){stock=null;return;}
    stock=stock(r);
    synchronized(MaterialLedger.class){
      JSONObject rows=stock.records();
      for(String name:changes.keySet()){
        if(rows.has(name))snapshot.put(name,rows.getJSONObject(name).toString());
        JSONObject row=Discovery.group(rows,name);
        String value=row.optString("value");
        // A new drop proves the change, not a balance read in a previous run.
        long observed=row.optLong("observed",0),age=System.currentTimeMillis()-observed;
        if(row.optBoolean("confirmed")&&!row.has("delta")&&observed>=r.stockStartedAt&&age>=0&&age<120000
            &&value.matches("[0-9]{1,12}"))previous.put(name,Long.parseLong(value));
        row.put("confirmed",false).put("pending",true).put("source",source)
           .put("attempted",System.currentTimeMillis()).put("transaction",id);
        row.remove("delta");
      }
      write(stock,rows);
    }
  }
  void cancelBeforeSend()throws Exception{
    if(stock==null)return;
    synchronized(MaterialLedger.class){
      JSONObject rows=stock.records();boolean changed=false;
      for(String name:changes.keySet()){
        JSONObject row=rows.optJSONObject(name);
        if(row==null||!id.equals(row.optString("transaction")))continue;
        if(snapshot.containsKey(name))rows.put(name,new JSONObject(snapshot.get(name)));
        else rows.remove(name);
        changed=true;
      }
      if(changed)write(stock,rows);
    }
  }
  void confirmed()throws Exception{
    if(stock==null)return;
    synchronized(MaterialLedger.class){
      JSONObject rows=stock.records();long now=System.currentTimeMillis();
      for(Map.Entry<String,Integer> item:changes.entrySet()){
        String name=item.getKey();JSONObject row=rows.optJSONObject(name);
        if(row==null||!id.equals(row.optString("transaction")))continue;
        long n=previous.containsKey(name)?previous.get(name)+item.getValue():-1;
        clear(row);
        row.put("source",source).put("delta",item.getValue()).put("updated",now).put("attempted",now);
        if(item.getValue()!=0&&n>=0&&n<=999999999999L){
          row.put("confirmed",true).put("absent",n==0).put("value",Long.toString(n)).put("observed",now);
        }
      }
      write(stock,rows);
    }
  }
}
