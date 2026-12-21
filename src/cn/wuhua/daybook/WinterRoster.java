package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** A remaining count is evidence about a single member, not proof that the
 * member has never participated. The preparation label is the final authority. */
final class WinterRoster {
  enum Status { UNKNOWN, ZERO, ONE, TWO, USED, FIRST }
  final WinterRun w;
  private final TrialScreen s;
  final String runWeek=week(System.currentTimeMillis());
  void checkWeek()throws Exception{
    if(!runWeek.equals(week(System.currentTimeMillis())))throw new Exception("冬谷已跨周，保留上周记录，请重新核对本周进度");
  }
  private final Map<String,String> teams=new LinkedHashMap<>();
  final Map<String,Status> status=new LinkedHashMap<>();
  WinterRoster(WinterRun winter)throws JSONException{
    w=winter;s=w.s;
    for(char code='A';code<='F';code++){
      JSONArray members=w.book.getJSONObject("teams").getJSONArray(""+code);
      for(int i=0;i<members.length();i++){
        String name=members.getString(i);
        teams.put(name,""+code);
        status.put(name,Status.UNKNOWN);
      }
    }
  }
  void record(String name,Status evidence){
    if(!teams.containsKey(name)||evidence==Status.UNKNOWN)return;
    if(evidence==Status.ZERO||evidence==Status.USED)w.spent.add(teams.get(name));
    if(status.get(name)!=Status.ZERO&&status.get(name)!=Status.USED)status.put(name,evidence);
  }
  Status member(int slot) {
    if(slot<0||slot>5)return Status.UNKNOWN;
    int first=255,used=255;
    for(int dy:new int[]{0,-6,6,-12,12})for(int dx:new int[]{0,-6,6}){
      first=Math.min(first,s.error("freshMember",155*slot+dx,dy));
      used=Math.min(used,s.error("usedMember",155*slot+dx,dy));
    }
    if(used<=27&&used+6<first)return Status.USED;
    return first<=21&&first+8<used?Status.FIRST:Status.UNKNOWN;
  }
  boolean firstTeam(String code)throws Exception{
    if(!w.fresh()||!w.ready(code)||w.used.contains(code)||w.spent.contains(code))return false;
    JSONArray members=w.members(code,w.pompeiiFirst);
    for(int i=0;i<members.length();i++){
      String name=members.getString(i);
      Status state=member(i);record(name,state);
      if(state!=Status.FIRST||w.spent.contains(code))return false;
    }
    return true;
  }
  private boolean blocked(int x,int y){
    return s.error("lockedMember",x-569,y-153)<=16||s.error("lockedBottom",x-1001,y-460)<=16;
  }
  private int band(int x,int y){
    return Math.min(s.error("remainingStrip",x-1036,y-153),s.error("remainingAlt",x-569,y-153));
  }
  // Find the caption first, then inspect its digit, never a green background alone.
  Status count(int x,int row){
    if(x<511||x>1223)return Status.UNKNOWN;
    int best=255,bx=0,by=0;
    for(int dy:new int[]{0,-6,6,-12,12})for(int dx:new int[]{0,-6,6,-12,12}){
      int e=band(x+dx,row+dy);
      if(e<best){best=e;bx=x+dx;by=row+dy;}
    }
    if(best>24)return Status.UNKNOWN;
    if(blocked(bx,by))return Status.USED;
    int green=0,left=100,right=-1,top=100,bottom=-1;
    int[] lines=new int[22];
    for(int j=0;j<22;j++)for(int i=0;i<26;i++){
      int c=s.color(bx+33+i,by+90+j);
      if(Color.green(c)<=100||Color.green(c)-Color.red(c)<=36||Color.blue(c)-Color.red(c)<=30)continue;
      green++;lines[j]++;
      left=Math.min(left,i);right=Math.max(right,i);top=Math.min(top,j);bottom=Math.max(bottom,j);
    }
    int zero=s.error("digit0",bx-1180,by-153);
    if(green<8)return zero<=14?Status.ZERO:Status.UNKNOWN;
    int one=s.error("digit1",bx-1036,by-153),two=s.error("digit2",bx-892,by-460);
    int height=bottom-top+1,width=right-left+1;
    if(height<10||height>19||green<17||green>105||width<3||width>14)return Status.UNKNOWN;
    int foot=Math.max(lines[bottom],lines[bottom-1]);
    if(width<=8&&foot<=5&&one<=24&&one<=two+3)return Status.ONE;
    if(width>=8&&foot>=6&&two<=24&&two+2<one)return Status.TWO;
    return Status.UNKNOWN;
  }
  static boolean selectable(Status value){return value==Status.ONE||value==Status.TWO;}
  // Include bright "already in this stage" ribbons as well as dark zero cards.
  void readVisible()throws Exception{
    if(!w.list())return;
    for(int row:new int[]{153,460}){
      for(int cx=515;cx<=1220;cx+=5){
        if(!blocked(cx,row))continue;
        String actual=RoleLabel.at(w.r.v,s.pos(cx,row+180).x,s.pos(cx,row+180).y,123,26);
        for(String name:teams.keySet())if(RoleLabel.key(name).equals(actual))record(name,Status.USED);
        cx+=70;
      }
      Rect strip=w.r.v.anchored(new Rect(457,row+155,1279,row+206),640,360);
      for(Ocr.Word word:w.r.v.words(strip)){
        for(String name:teams.keySet()){
          if(!RoleLabel.key(name).equals(RoleLabel.key(word.text)))continue;
          int x=640+Math.round((word.box.centerX()-640)/w.r.v.unitX());
          record(name,count(x,row));
        }
      }
    }
  }
  String report(){
    List<String> known=new ArrayList<>();int unresolved=0;
    for(Map.Entry<String,Status> item:status.entrySet()){
      String label;
      switch(item.getValue()){
        case FIRST:label="首次参赛";break;
        case USED:label="已参赛";break;
        case ZERO:label="0 次";break;
        case ONE:label="剩 1 次";break;
        case TWO:label="剩 2 次";break;
        default:unresolved++;continue;
      }
      known.add(item.getKey()+" "+label);
    }
    if(unresolved>0)known.add(unresolved+" 人未核实");
    return String.join("、",known);
  }
  static String week(long time){
    Calendar c=Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
    c.setTimeInMillis(time-4L*3600000);
    c.add(Calendar.DAY_OF_YEAR,-((c.get(Calendar.DAY_OF_WEEK)+5)%7));
    return c.get(Calendar.YEAR)+"/"+c.get(Calendar.DAY_OF_YEAR);
  }
  private String historyKey(){
    if(!w.r.scope.owns(w.r)||Store.accountKey(w.r.p).isEmpty())return "";
    return "winter.entry/"+Store.accountKey(w.r.p)+"/"+runWeek;
  }
  void restore(int stage){
    String key=historyKey();if(key.isEmpty()||stage<2)return;
    for(int i=1;i<stage;i++){
      String code=w.r.store.prefs.getString(key+"/"+i,"");
      if(code.matches("[A-F]")&&!w.used.contains(code))w.spent.add(code);
    }
  }
  void won(int stage,String team){
    String key=historyKey();
    if(key.isEmpty()||stage<1||stage>4||!team.matches("[A-F]"))return;
    w.r.store.prefs.edit().putString(key+"/"+stage,team).apply();
  }
}