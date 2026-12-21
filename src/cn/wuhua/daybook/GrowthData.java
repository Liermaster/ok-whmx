package cn.wuhua.daybook;

import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Material requirements belong to the role and node. Never cache level, inventory
 * or completion flags in these shared records. Confirmed game readings take priority. */
final class GrowthData {
  static final int[] MAIN={15,30,50,60,70,90,100,110};
  static final String WEB="growthPublic2", GAME="growthObserved2";
  static JSONObject load(Store store)throws Exception{
    JSONObject d=store.asset("growth.json");
    JSONObject meta=store.asset("growth-nodes.json");
    d.put("nodes",new JSONObject()).put("schema",meta.getJSONObject("schema")).put("extras",meta.getJSONArray("materials"));
    merge(d,meta.getJSONObject("nodes"));
    merge(d,Discovery.layer(store,WEB));
    merge(d,Discovery.layer(store,GAME));
    return d;
  }
  static void put(JSONObject d,String name,String key,JSONObject row)throws Exception{
    if(key.startsWith("b")){
      Discovery.group(Discovery.group(d,"nodes"),name).put(key,row);return;
    }
    if(key.equals("m60")){d.getJSONObject("precision").put(name,row);return;}
    int i=GrowthAudit.index(Integer.parseInt(key.substring(1)));
    if(i<0)throw new JSONException("未知考核节点");
    JSONObject roles=d.getJSONObject("roles");JSONArray steps=roles.optJSONArray(name);
    if(steps==null){
      JSONObject partial=d.getJSONObject("partial");
      steps=partial.optJSONArray(name);
      if(steps==null){steps=new JSONArray();partial.put(name,steps);}
      steps.put(i<3?i:i+1,row);
    }else steps.put(i,row);
  }
  static void merge(JSONObject d,JSONObject table)throws Exception{
    for(Iterator<String> it=table.keys();it.hasNext();){
      String n=it.next();JSONObject rows=table.optJSONObject(n);
      if(rows==null)continue;
      for(Iterator<String> keys=rows.keys();keys.hasNext();){
        String k=keys.next();
        if(k.equals("job"))d.getJSONObject("professions").put(n,rows.getString(k));
        else if(k.equals("rank"))d.getJSONObject("ranks").put(n,rows.getString(k));
        else if(rows.optJSONObject(k)!=null)put(d,n,k,rows.getJSONObject(k));
      }
    }
  }
  static JSONObject branch(JSONObject d,String n,int id){
    JSONObject nodes=d.optJSONObject("nodes");
    JSONObject rows=nodes==null?null:nodes.optJSONObject(n);
    return rows==null?null:rows.optJSONObject("b"+id);
  }
  static int count(JSONObject d,String n){
    int count=0;
    for(int lv:MAIN)if(GrowthProject.actorNode(d,n,lv)!=null)count++;
    for(int j=0;j<GrowthBranches.LEVEL.length;j++)for(int i=0;i<2;i++)
      if(branch(d,n,j*2+i)!=null)count++;
    return count;
  }
  static synchronized void remember(GrowthRun g,String key,JSONObject row)throws Exception{
    validate(g.d,g.name,key,row);
    JSONObject layer=Discovery.layer(g.r.store,GAME);
    Discovery.group(layer,g.name).put(key,row);
    if(!GameData.prefs(g.r.store).edit().putString(GAME,layer.toString()).commit())
      throw new java.io.IOException("未能保存考核材料");
    put(g.d,g.name,key,row);
  }
  // Recover missing node tables from older local reports only. Never reuse
  // the previous inventory, shortfall, selection or completion state.
  static void importReport(GrowthRun g)throws Exception{
    if(count(g.d,g.name)>=30||Store.accountKey(g.r.p).isEmpty())return;
    String s=g.r.store.prefs.getString(GrowthBudget.key(g.r.p),"");
    if(!s.contains(" · "+g.name+" · 目标 ")||!s.contains("需要 / 持有 / 缺少"))return;
    String job=g.d.getJSONObject("professions").optString(g.name);
    if(!Professions.JOBS.contains(job))return;
    Set<String> allowed=new HashSet<>();
    JSONArray extras=g.d.getJSONArray("extras");
    for(int i=0;i<extras.length();i++)allowed.add(extras.getString(i));
    for(String line:s.split("\n")){
      int pos=line.indexOf('　');
      if(pos<1)continue;
      String label=line.substring(0,pos),key="";
      for(int id=0;id<24;id++)if(id!=20&&id!=22&&label.equals(GrowthBranches.label(id))&&branch(g.d,g.name,id)==null)key="b"+id;
      for(int lv:MAIN)if(label.equals(lv+(lv==60?" 级精研":" 级考核"))&&GrowthProject.actorNode(g.d,g.name,lv)==null)key="m"+lv;
      if(key.isEmpty())continue;
      JSONObject row=new JSONObject(),spec=g.d.getJSONObject("schema").getJSONObject(key);
      String[] parts=line.substring(pos+1).split("、");
      for(String part:parts){
        String[] pair=part.split(" ×");
        if(pair.length!=2||!pair[1].matches("[1-9][0-9]{0,5}"))break;
        row.put(pair[0],Integer.parseInt(pair[1]));
      }
      JSONObject base=spec.getJSONObject("base");
      if(row.length()!=parts.length||parts.length!=base.length()+spec.getInt("extra")+1||row.optInt("冬谷币")!=spec.getInt("fee"))continue;
      boolean ok=true;
      for(Iterator<String> it=base.keys();it.hasNext();){
        String k=it.next();if(row.optInt(k.replace("$",job))!=base.getInt(k))ok=false;
      }
      int additional=0;
      for(Iterator<String> it=row.keys();it.hasNext();){
        String k=it.next();if(allowed.contains(k)&&row.getInt(k)<100)additional++;
      }
      if(ok&&additional==spec.getInt("extra"))remember(g,key,row);
    }
  }
  static void validate(JSONObject d,String who,String key,JSONObject row)throws Exception{
    JSONObject schema=d.optJSONObject("schema");
    if(schema==null)return;
    JSONObject spec=schema.getJSONObject(key),base=spec.getJSONObject("base");
    String job=d.getJSONObject("professions").optString(who);
    for(Iterator<String> it=base.keys();it.hasNext();){
      String name=it.next();
      if(name.startsWith("$")&&job.isEmpty())continue;
      String required=name.replace("$",job);
      if(!row.has(required))throw new Exception("材料等级未核实 · "+who+" · 预期 "+required+"，没有写入");
    }
  }
  static boolean agrees(JSONObject row,int[] amounts){
    if(row==null||row.length()!=amounts.length||row.optInt("冬谷币")!=amounts[amounts.length-1])return false;
    int i=0;
    for(Iterator<String> it=row.keys();it.hasNext();){
      String name=it.next();
      if(!name.equals("冬谷币")&&row.optInt(name)!=amounts[i++])return false;
    }
    return true;
  }

  // Validate each individual BWIKI row. Missing names, counts, swapped professions,
  // placeholders and unknown materials are gaps, never grounds for copying a peer.
  static JSONObject parse(String raw,String who,JSONObject meta,String knownJob)throws Exception{
    Map<String,String> fields=new HashMap<>();
    Matcher m=Pattern.compile("(?m)^\\s*\\|([^=|\\n]+)=([^|\\n]*)").matcher(raw.replaceAll("(?s)<!--.*?-->",""));
    while(m.find())fields.put(m.group(1).trim(),m.group(2).trim());
    String job=fields.get("职业"),rank=fields.get("稀有度");
    if(!who.equals(fields.get("器者名称"))||job==null||!Professions.JOBS.contains(job)
        ||!knownJob.isEmpty()&&!knownJob.equals(job)||rank==null||!rank.matches("(?:(?:限|引介)·)?特出|优异|新生"))return null;
    JSONObject schema=meta.getJSONObject("schema"),result=new JSONObject();
    Set<String> materials=new HashSet<>();
    JSONArray list=meta.getJSONArray("materials");
    for(int i=0;i<list.length();i++)materials.add(list.getString(i));
    for(Iterator<String> it=schema.keys();it.hasNext();){
      String key=it.next();JSONObject spec=schema.getJSONObject(key);
      String prefix=spec.getString("field")+"材料";
      int n=spec.getInt("extra");
      if(!fields.getOrDefault(prefix+(n+1),"").isEmpty())continue;
      JSONObject base=spec.getJSONObject("base"),row=new JSONObject();
      for(Iterator<String> kit=base.keys();kit.hasNext();){
        String k=kit.next();row.put(k.replace("$",job),base.getInt(k));
      }
      for(int i=1;i<=n;i++){
        String item=GrowthPlan.normal(fields.getOrDefault(prefix+i,""));
        String amount=fields.getOrDefault(prefix+i+"数量","");
        if(!materials.contains(item)||!amount.matches("[1-9][0-9]?")||row.has(item))break;
        row.put(item,Integer.parseInt(amount));
      }
      if(row.length()==base.length()+n)result.put(key,row.put("冬谷币",spec.getInt("fee")));
    }
    return result.put("job",job).put("rank",rank.endsWith("特出")?"特出":rank);
  }
  // Called only from a confirmed character detail page during an explicit role scan.
  static int learn(Runner r,JSONObject d,String n)throws Exception{
    int before=count(d,n);
    if(before>=30)return 0;
    GrowthRun g=new GrowthRun(r,n,0,120,d);
    if(!g.a.title("器者")||!g.a.guest(n))return 0;
    int level=WeeklyActions.integer(g.a.label(801,111,23,12));
    if(level<1||level>120)return 0;
    g.level=level;g.studied=level>70||g.audit.badge()==1;
    r.progress(n+" · 补录未收集的材料节点");
    try{
      g.audit.readPath(true);
    }catch(Exception e){
      r.svc.check(r.token);
      r.log(n+" · 材料未读完，保留已确认节点 · "+e.getMessage());
      for(int i=0;i<3&&!g.a.title("器者");i++){
        if(g.a.text("库存"))r.v.middle.click(g.a,1237,228,620);
        else if(g.a.title("器者考核")&&g.a.text("解锁条件")){
          if(g.audit.node()==60)r.v.middle.click(g.a,1225,221,640);
          else r.v.west.click(g.a,310,653,640);
        }else if(g.branches.map())new FavorBook(r).back();
        else break;
      }
      if(!g.a.title("器者")||!g.a.guest(n))throw e;
    }
    int added=count(d,n)-before;
    r.log(n+" · 新增 "+added+" 个材料节点，已记录 "+count(d,n)+"/30");
    return added;
  }
  static int sync(Store store,Set<String> names)throws Exception{
    JSONObject d=load(store),meta=store.asset("growth-nodes.json"),web=Discovery.layer(store,WEB);
    List<String> wanted=new ArrayList<>();
    for(String who:names)if(PublicUpdates.name(who)&&count(d,who)<30)wanted.add(who);
    int added=0;
    for(int i=0;i<wanted.size();i+=16){
      List<String> group=wanted.subList(i,Math.min(i+16,wanted.size()));
      JSONArray pages=PublicUpdates.wiki("action","query","titles",String.join("|",group),
          "prop","revisions","rvslots","main","rvprop","content").getJSONObject("query").getJSONArray("pages");
      for(int j=0;j<pages.length();j++){
        JSONObject doc=pages.getJSONObject(j);String n=doc.optString("title");
        if(!group.contains(n)||!doc.has("revisions"))continue;
        String raw=doc.getJSONArray("revisions").getJSONObject(0).getJSONObject("slots").getJSONObject("main").getString("content");
        JSONObject row=parse(raw,n,meta,d.getJSONObject("professions").optString(n));
        if(row==null)continue;
        JSONObject saved=Discovery.group(web,n);
        for(Iterator<String> keys=row.keys();keys.hasNext();){
          String k=keys.next();
          if(row.optJSONObject(k)!=null){
            int id=Integer.parseInt(k.substring(1));
            if((k.startsWith("b")?branch(d,n,id):GrowthProject.actorNode(d,n,id))!=null)continue;
            added++;
          }
          saved.put(k,row.get(k));
        }
      }
      if(!GameData.prefs(store).edit().putString(WEB,web.toString()).commit())throw new java.io.IOException("未保存材料表");
    }
    return added;
  }
}
