package cn.wuhua.daybook;

import java.util.*;
import org.json.*;

/** Scores only the visible matchup. Reserve measures sole remaining historical
 * coverage across the catalogue, not knowledge of this week's later opponents. */
final class WinterPlanner {
  private final JSONObject book;
  private final Set<String> wins=new HashSet<>();
  private final Map<String,Set<String>> traits=new HashMap<>();
  private final Map<String,Set<String>> successful=new HashMap<>();
  private final Map<String,String> prior=new HashMap<>();
  WinterPlanner(JSONObject data)throws JSONException{
    book=data;
    JSONObject teams=book.getJSONObject("teams"),enemies=book.getJSONObject("enemies");
    JSONObject ordering=book.getJSONObject("preference");
    if(teams.length()!=6)throw new JSONException("冬谷队伍数异常");
    for(Iterator<String> i=enemies.keys();i.hasNext();){
      String g=i.next(),p=ordering.getString(g);
      if(p.length()!=6)throw new JSONException("队伍顺序异常");
      for(char c='A';c<='F';c++)if(p.indexOf(c)<0||!teams.has(""+c))throw new JSONException("缺少队伍");
      prior.put(g,p);successful.put(g,new HashSet<>());
      Set<String> set=new HashSet<>();
      JSONArray members=enemies.getJSONArray(g);
      for(int k=0;k<members.length();k++){
        JSONArray flags=book.getJSONObject("threats").getJSONArray(members.getString(k));
        for(int j=0;j<flags.length();j++)set.add(flags.getString(j));
      }
      traits.put(g,set);
    }
    JSONArray evidence=data.getJSONArray("wins");
    for(int i=0;i<evidence.length();i++){
      String key=evidence.getString(i),g=key.substring(0,key.length()-1);
      if(!successful.containsKey(g)||!teams.has(key.substring(g.length())))throw new JSONException("胜例数据异常");
      wins.add(key);successful.get(g).add(key.substring(g.length()));
    }
  }
  // A new rotation can combine familiar portraits in a lineup outside the catalogue.
  // Only the three distinct, positively identified faces are known. Do not borrow a
  // historical route, its deployment squares, or its win/law assertions.
  String visibleGroup(Set<String> seen)throws JSONException{
    if(seen.size()!=3||seen.contains("")||seen.contains(null))return "";
    Set<String> effects=new HashSet<>();
    for(String name:seen){
      JSONArray flags=book.getJSONObject("threats").optJSONArray(name);
      if(flags!=null)for(int j=0;j<flags.length();j++)effects.add(flags.getString(j));
    }
    String g="现场["+String.join("、",new TreeSet<>(seen))+"]";
    traits.put(g,effects);
    prior.put(g,"DCBEAF");
    return g;
  }
  Set<String> effects(String g){return traits.getOrDefault(g,Collections.emptySet());}
  int reserve(String g,String t,Set<String> excluded){
    int sole=0;
    for(Map.Entry<String,Set<String>> e:successful.entrySet()){
      if(e.getKey().equals(g)||e.getKey().charAt(0)!=g.charAt(0)||!e.getValue().contains(t))continue;
      boolean alternative=false;
      for(String other:e.getValue())if(!t.equals(other)&&!excluded.contains(other)){alternative=true;break;}
      if(!alternative)sole++;
    }
    return sole;
  }
  int score(String g,String t,Set<String> excluded,int stage,Collection<String> laws){
    String p=prior.get(g);
    if(p==null||t.length()!=1||!p.contains(t)||excluded.contains(t))return Integer.MIN_VALUE;
    String key=g+t;
    int score=(6-p.indexOf(t))*6;
    if(wins.contains(key))score+=44;
    if(book.optJSONObject("routes").has(key)||Arrays.asList("C02D","C03E","C04F").contains(key))score+=12;
    JSONArray rounds=book.optJSONObject("rounds").optJSONArray(key);
    if(rounds!=null&&rounds.length()>0){
      int worst=0,sum=0;
      for(int i=0;i<rounds.length();i++){
        int n=rounds.optInt(i);worst=Math.max(worst,n);sum+=n;
      }
      score+=32-9*sum/rounds.length()-Math.max(0,worst-2)*5;
    }
    int remaining=4-Math.max(1,Math.min(4,stage));
    score-=Math.min(3,reserve(g,t,excluded))*remaining*4;
    Set<String> threats=traits.get(g);
    if(threats.contains("保命")&&"CDE".contains(t))score+=5;
    if((threats.contains("护盾")||laws.contains("连击增益"))&&"CE".contains(t))score+=4;
    if(threats.contains("续航")&&"ABDE".contains(t))score+=4;
    if(threats.contains("控制")&&"BF".contains(t))score+=3;
    if(laws.contains("困守险地")&&"ACD".contains(t))score+=3;
    if(laws.contains("战意凛然")&&threats.contains("续航")&&"AD".contains(t))score+=2;
    return score;
  }
  String order(String g,Set<String> used,Set<String> spent,int stage,Collection<String> laws){
    if(!prior.containsKey(g))return "";
    Set<String> excluded=new HashSet<>(used);excluded.addAll(spent);
    List<String> choices=new ArrayList<>();
    Map<String,Integer> weights=new HashMap<>();
    for(char c:prior.get(g).toCharArray()){
      String team=String.valueOf(c);
      if(excluded.contains(team))continue;
      choices.add(team);weights.put(team,score(g,team,excluded,stage,laws));
    }
    choices.sort((a,b)->Integer.compare(weights.get(b),weights.get(a)));
    return String.join("",choices);
  }
}