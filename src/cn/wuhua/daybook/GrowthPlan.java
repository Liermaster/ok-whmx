package cn.wuhua.daybook;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Plan the whole interval against one snapshot. Reserve final items before ingredients. */
final class GrowthPlan {
  static final int[] HERO={15,30,50,70,90,100,110,120}, GEAR={15,30,45,60};
  static final String[] BOOK={"初级社会指南","中级社会指南","高级社会指南","进阶社会学","深度社会学"};
  static final String[] PAINT={"灰珀精华涂料","灰珀碎片涂料","灰珀结晶涂料","精炼灰雾涂料","至纯灰雾涂料"};
  static final String[] TIER3={"颜料-大漆","刷子-紫毫","粘合-骨胶","模型-硅橡胶","修饰-氮化硅","原料-绫绢"};
  static final String[][] MATERIALS={
    {"颜料-墨块","刷子-板刷","粘合-浆糊","模型-蜡块","修饰-水砂纸","原料-高岭土"},
    {"颜料-丙烯颜料","刷子-羊毛刷","粘合-树脂胶","模型-石膏","修饰-金刚砂","原料-铜液"},
    TIER3,
    {"颜料-矿物颜料","刷子-棕刷","粘合-海藻胶","模型-粘土","修饰-微晶蜡","原料-宝石"}
  };
  static final Pattern DROP=Pattern.compile("(.+?)\\s*×\\s*([0-9,]+)");
  final JSONObject p,d;
  final Map<String,Integer> need=new LinkedHashMap<>(),lack=new LinkedHashMap<>(),craft=new LinkedHashMap<>(),blocked=new LinkedHashMap<>();
  final Map<String,Integer> stock=new LinkedHashMap<>(),boxes=new LinkedHashMap<>(),farm=new LinkedHashMap<>();
  final Map<String,String> use=new LinkedHashMap<>();
  final Map<String,JSONArray> stages=new LinkedHashMap<>();
  final JSONObject purchase=new JSONObject();
  int xp;
  boolean equipment;
  final Set<String> uncertain=new LinkedHashSet<>();
  static String[] alternatives(String requirement){
    if(requirement.equals("任意考核素材I"))return MATERIALS[0];
    if(requirement.equals("任意考核素材II"))return MATERIALS[1];
    if(requirement.equals("任意考核素材III"))return MATERIALS[2];
    throw new IllegalArgumentException("未确认任选材料等级 "+requirement);
  }
  final Set<String> weaponMaterials=new LinkedHashSet<>();
  final List<int[]> legs=new ArrayList<>();
  void precision(String name)throws Exception{
    JSONObject cost=GrowthProject.actorNode(d,name,60);
    if(cost==null)throw new Exception(name+" 缺少精研资料，未消耗");
    for(Iterator<String> it=cost.keys();it.hasNext();){
      String key=it.next();add(need,key,cost.getInt(key));
    }
  }
  GrowthPlan(JSONObject p,JSONObject data){this.p=p;this.d=data;}
  static String normal(String s){
    return Normalizer.normalize(s,Normalizer.Form.NFKC).replace(" ","").replace("—","-").replace("黏土","粘土");
  }
  static void add(Map<String,Integer> map,String key,int n){
    if(n!=0)map.put(key,Math.addExact(map.getOrDefault(key,0),n));
  }
  static String summary(Map<String,Integer> map){
    List<String> parts=new ArrayList<>();
    for(Map.Entry<String,Integer> e:map.entrySet())if(e.getValue()>0)parts.add(e.getKey()+" ×"+e.getValue());
    return String.join("、",parts);
  }
  static boolean possible(JSONObject p){
    for(String a:GrowthProject.terms(p,0))for(String b:GrowthProject.terms(p,1))if(!a.equals(b)){
      if(!p.optBoolean("growSecond"))return true;
      for(String c:GrowthProject.terms(p,2))if(!c.equals(a)&&!c.equals(b))return true;
    }
    return false;
  }
  // Match distinct slots even when the acceptable sets overlap.
  static int[] match(JSONObject p,List<String> values){
    int[] best={-1,-1,-1};
    for(int i=0;i<values.size();i++)if(GrowthProject.terms(p,0).contains(values.get(i))){
      if(best[0]<0)best[0]=i;
      for(int j=0;j<values.size();j++)if(i!=j&&GrowthProject.terms(p,1).contains(values.get(j))){
        if(best[1]<0)best=new int[]{i,j,-1};
        for(int k=0;k<values.size();k++)if(i!=k&&j!=k&&GrowthProject.terms(p,2).contains(values.get(k)))return new int[]{i,j,k};
      }
    }
    return best;
  }
  void levels(boolean gear,String name,int level,int cap,int progress,int target)throws Exception{
    int[] limits=gear?GEAR:HERO;
    JSONArray costs=d.getJSONArray(gear?"paint":"book");
    if(level<1||level>cap||target>costs.length()||progress<0||level<cap&&progress>=costs.getInt(level))
      throw new Exception("等级或已有经验不完整");
    if(target<level||gear&&target==level)return;
    JSONArray steps=gear?d.getJSONObject("gear").getJSONObject(name).getJSONArray("steps"):d.getJSONObject("roles").optJSONArray(name);
    for(int j=0;j<limits.length;j++)if(limits[j]>=cap&&(gear?limits[j]<target:GrowthBranches.breakNeeded(limits[j],target))){
      JSONObject step=gear?steps.optJSONObject(j):GrowthProject.actorNode(d,name,limits[j]);
      if(step==null)throw new Exception(name+" 缺少 "+limits[j]+" 级"+(gear?"突破":"考核")+"材料数据，未消耗");
      for(Iterator<String> it=step.keys();it.hasNext();){
        String item=it.next();add(need,item,step.getInt(item));
      }
    }
    if(target==level)return;
    equipment=gear;
    int rem=-progress;
    for(int i=level;i<target;i++){
      rem+=costs.getInt(i);
      int end=i+1;
      boolean capped=false;
      for(int k:limits)if(k==end)capped=true;
      if(capped||end==target){
        legs.add(new int[]{rem,capped?Integer.MAX_VALUE:costs.getInt(end)});
        xp+=rem;rem=0;
      }
    }
    add(need,"冬谷币",gear?xp*2:(xp+1)/2);
  }
  static int group(String s){
    if(s.contains("社会"))return 0;
    if(s.contains("涂料"))return 1;
    if(s.contains("核定牌"))return 2;
    if(s.contains("资质证明"))return 3;
    if(s.contains("钢材"))return 5;
    if(s.equals("建立档案"))return 6;
    if(s.equals("冬谷币"))return 7;
    return 4;
  }
  static Map<String,Integer> yields(JSONArray row){
    Map<String,Integer> drop=new LinkedHashMap<>();
    if(!row.optString(0).startsWith("常驻")||row.optInt(3)<=0)return drop;
    for(String part:row.optString(4).split("、")){
      Matcher m=DROP.matcher(normal(part));
      if(m.matches())drop.put(m.group(1),Integer.parseInt(m.group(2).replace(",","")));
      else if(part.equals("建立档案"))drop.put(part,1);
    }
    return drop;
  }
  // A cap discards the unused part of the final card. Budget each leg separately.
  // The same selector is used by the planner and the upgrade screen.
  static int card(int[] available,int unit,int rem,int headroom){
    int choice=-1;
    for(int i=4;i>=0;i--){
      int value=unit<<i;
      if(available[i]<=0||value-rem>=headroom)continue;
      choice=i;
      if(value<=rem)break;
    }
    return choice;
  }
  void reserveXP(){
    if(xp==0)return;
    String[] cards=equipment?PAINT:BOOK;
    int unit=equipment?50:500;
    int[] available=new int[5];
    for(int i=0;i<5;i++)available[i]=stock.getOrDefault(cards[i],0);
    int spent=0;
    for(int[] leg:legs){
      int rem=leg[0];
      while(rem>0){
        int i=card(available,unit,rem,leg[1]);
        if(i>=0)available[i]--;
        else{
          for(i=4;i>=0;i--)if((unit<<i)-rem<leg[1]&&stages.containsKey(cards[i]))break;
          if(i<0){blocked.put("无法在指定等级停下",1);return;}
        }
        add(need,cards[i],1);
        rem-=unit<<i;
        spent+=unit<<i;
      }
    }
    add(need,"冬谷币",equipment?(spent-xp)*2:spent/2-(xp+1)/2);
  }
  static String boxFor(String name){
    if(name.contains("核定牌"))return "核定牌自选包"+name.substring(name.indexOf("牌")+1);
    for(int t=0;t<MATERIALS.length;t++)if(Arrays.asList(MATERIALS[t]).contains(name))
      return "考核自选包"+new String[]{"I","II","III","IV"}[t];
    return "";
  }
  void reserveBox(String name){
    String box=boxFor(name);
    if(box.isEmpty()||!p.optBoolean("growBoxes",true))return;
    int n=Math.min(lack.getOrDefault(name,0),stock.getOrDefault(box,0)-boxes.getOrDefault(box,0));
    if(n<=0)return;
    add(boxes,box,n);add(lack,name,-n);use.put(name,box);
  }
  void prepare(JSONArray rows)throws Exception{prepare(rows,null);}
  void prepare(JSONArray rows,TradeBook trade)throws Exception{
    for(int i=0;i<rows.length();i++){
      JSONArray row=rows.getJSONArray(i);
      Map<String,Integer> drops=yields(row);
      for(String key:drops.keySet()){
        JSONArray prev=stages.get(key);
        if(prev==null||prev.optInt(3)*drops.get(key)>=row.optInt(3)*yields(prev).get(key))stages.put(key,row);
      }
    }
    reserveXP();
    for(String key:need.keySet())add(lack,key,Math.max(0,need.get(key)-stock.getOrDefault(key,0)));
    JSONObject recipes=d.getJSONObject("recipes");
    for(String item:new ArrayList<>(lack.keySet())){
      int n=lack.get(item);
      if(n<=0||stages.containsKey(item))continue;
      JSONObject recipe=recipes.optJSONObject(item);
      if(recipe==null||!p.optBoolean("growMake",true)){blocked.put(item,n);continue;}
      for(Iterator<String> it=recipe.keys();it.hasNext();){
        String key=it.next();int cost=recipe.getInt(key)*n;
        if(key.startsWith("任意考核素材")){
          List<String> options=new ArrayList<>(Arrays.asList(alternatives(key)));
          options.sort(Comparator.comparingInt((String k)->stock.getOrDefault(k,0)-need.getOrDefault(k,0)).reversed());
          for(int j=0;j<2;j++)ingredient(options.get(j),cost);
        }else ingredient(key,cost);
      }
      craft.put(item,n);lack.remove(item);
    }
    // Include materials reserved for recipes before sharing each box pool.
    for(String key:need.keySet())reserveBox(key);
    blocked.keySet().removeIf(key->lack.containsKey(key)&&lack.get(key)<=0);
    Map<String,Integer> remaining=new LinkedHashMap<>(lack);
    if(trade!=null&&equipment&&p.optBoolean("growTrade")&&trade.pending()==null){
      // Only materials named in a weapon's breakthrough nodes can consume tokens.
      // Experience, money and crafting ingredients keep their existing sources.
      for(TradeBook.Offer o:TradeBook.offers.values()){
        String item=o.name;
        if(!weaponMaterials.contains(item)||o.limit==0||group(item)!=4||!GrowthPlan.boxFor(item).startsWith("考核"))continue;
        int missing=remaining.getOrDefault(item,0);
        int room=trade.left(o)-trade.plan().optInt(o.id);
        long free=trade.spare(o.shelf)-TradeBook.cost(purchase,o.shelf);
        if(missing<=0||room<=0||free<o.price)continue;
        int n=(int)Math.min(Math.min(room,missing),free/o.price);
        purchase.put(o.id,n);add(remaining,item,-n);
        if(remaining.get(item)<=0)blocked.remove(item);
      }
    }
    List<String> keys=new ArrayList<>(remaining.keySet());
    keys.sort(Comparator.comparingInt(k->k.equals("冬谷币")?3:k.contains("资质证明")?2:k.contains("社会")?1:0));
    for(String k:keys){
      int missing=remaining.get(k);
      if(missing<=0)continue;
      JSONArray row=stages.get(k);
      if(row==null||!p.optBoolean("growFarm"+group(k)))continue;
      Map<String,Integer> drops=yields(row);
      int q=drops.get(k),runs=(missing+q-1)/q;
      add(farm,GameData.key(row),runs);
      for(String item:drops.keySet())add(remaining,item,-drops.get(item)*runs);
    }
    for(String k:remaining.keySet())if(remaining.get(k)>0)blocked.put(k,remaining.get(k));
  }
  void ingredient(String key,int n){
    add(need,key,n);
    lack.put(key,Math.max(0,need.get(key)-stock.getOrDefault(key,0)));
  }
}
