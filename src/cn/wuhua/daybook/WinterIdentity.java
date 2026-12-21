package cn.wuhua.daybook;

import android.graphics.*;
import android.util.Base64;
import java.util.*;
import org.json.*;

/** Match the printed HUD name, independently of the portrait, level and HP.
 * Bench references come only from this attempt's verified preparation screen. */
final class WinterIdentity {
  final TrialScreen s;
  final Vision v;
  final JSONObject roles,actors,skins;
  final Map<String,byte[]> prints=new LinkedHashMap<>();
  final Map<String,int[]> party=new HashMap<>();
  final Map<String,byte[]> titles=new LinkedHashMap<>();
  private Bitmap frame;
  private String actor="";

  WinterIdentity(TrialScreen screen,Store store)throws Exception{
    s=screen;v=s.v;
    JSONObject data=store.asset("winter/identity.json");
    roles=data.getJSONObject("roles");actors=data.getJSONObject("actorByFrame");skins=data.getJSONObject("skins");
    JSONObject labels=data.getJSONObject("prints"),marks=data.getJSONObject("marks");
    for(Iterator<String> it=labels.keys();it.hasNext();){
      String key=it.next();
      prints.put(key,Base64.decode(labels.getString(key),Base64.DEFAULT));
      titles.put(roles.getString(key),Base64.decode(data.getJSONObject("detail").getString(key),Base64.DEFAULT));
    }
    for(Iterator<String> it=marks.keys();it.hasNext();){
      String key=it.next();
      s.refs.put(key,new TrialScreen.Marker(marks.getJSONArray(key)));
    }
  }
  private int ink(int c){return Math.max(0,c-153);}
  private double similarity(int[] row,byte[] ref){
    long common=0,aa=0,bb=0;
    for(int i=0;i<ref.length;i++){
      int a=row[i],b=ink(ref[i]&255);
      common+=a*b;aa+=a*a;bb+=b*b;
    }
    return aa<350000||bb==0?0:common/Math.sqrt((double)aa*bb);
  }
  String active(){
    if(v.image==frame)return actor;
    frame=v.image;actor="";
    actor=recognize(2,2);
    if(actor.isEmpty())actor=recognize(15,10);
    return actor;
  }
  private String recognize(int rangeX,int rangeY){
    String actor="";
    int[] row=new int[56*18];
    double[] top=new double[prints.size()];
    float ux=v.unitX(),uy=v.unitY();
    for(int dy=-rangeY;dy<=rangeY;dy++)for(int dx=-rangeX;dx<=rangeX;dx++){
      int at=0;
      for(int y=20;y<38;y++){
        int line=Math.round((y+dy)*uy)*1280+v.margin();
        for(int x=166;x<278;x+=2)
          row[at++]=ink(Color.red(v.pixels[line+Math.round((x+dx)*ux)]));
      }
      int i=0;
      for(byte[] ref:prints.values()){
        top[i]=Math.max(top[i],similarity(row,ref));i++;
      }
    }
    double best=0,next=0;int j=0;
    for(String name:prints.keySet()){
      double value=top[j++];
      if(value>best){next=best;best=value;actor=name;}else next=Math.max(next,value);
    }
    if(best<(rangeX>2?.80:.78)||best-next<.075)actor="";
    return actor;
  }
  boolean selected(String hero){
    int[] row=new int[82*24];
    double best=0,other=0;
    for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++){
      int j=0;
      for(int y=258;y<282;y++)for(int x=76;x<240;x+=2)
        row[j++]=ink(Color.green(s.color(x+dx,y+dy)));
      for(Map.Entry<String,byte[]> item:titles.entrySet()){
        double e=similarity(row,item.getValue());
        if(hero.equals(item.getKey()))best=Math.max(best,e);else other=Math.max(other,e);
      }
    }
    return best>=.74&&best>=other+.08;
  }
  boolean matches(String team,String ref){
    String who=active();
    String expected=actors.optString(ref,team);
    if(!who.isEmpty())return who.equals(expected);
    return s.refs.containsKey(ref+"-actor")&&s.error(ref+"-actor",0,0)<30;
  }

  // Only darkened zero-entry cards reach this reader. Normalise the
  // dimmed nameplate and accept an exact roster name, never a substring.
  String exhaustedName(int cx,int row)throws Exception{
    int[] label=new int[122*25];int sum=0;
    for(int y=0;y<25;y++)for(int x=0;x<122;x++){
      int green=Color.green(s.color(cx-61+x,row+168+y));
      sum+=green;
      int g=Math.max(0,Math.min(255,(green-57)*5));
      label[y*122+x]=Color.rgb(g,g,g);
    }
    int mean=sum/label.length;
    if(mean<73||mean>120)return "";
    Bitmap paper=Bitmap.createBitmap(label,122,25,Bitmap.Config.ARGB_8888);
    try{
      String key=RoleLabel.key(v.ocr.line(paper));
      for(Iterator<String> i=skins.keys();i.hasNext();){
        String hero=i.next();
        if(key.equals(RoleLabel.key(hero)))return hero;
      }
    }finally{paper.recycle();v.recognized();}
    return "";
  }

  // Uniformly sampled colour patches keep equipment and the level badge out of
  // the comparison. No images persist outside this run.
  void remember(JSONArray team)throws Exception{
    party.clear();
    for(int i=0;i<team.length();i++){
      int[] sample=new int[140*149];
      for(int y=0;y<149;y++)for(int x=0;x<140;x++)
        sample[140*y+x]=s.color(26+155*i+x,176+y);
      party.put(team.getString(i),sample);
    }
  }
  boolean bench(String name,int slot){
    if(!party.containsKey(name)||slot<0||slot>=6)return false;
    if(s.error("emptyBench",120*(slot-1),0)<=24)return false;
    int[] current=new int[100];
    int at=0;
    for(int y=0;y<10;y++)for(int x=0;x<10;x++){
      Point p=v.anchored(304+120*slot+x*5,611+y*5,640,720);
      current[at++]=v.pixels[p.y*1280+p.x];
    }
    int best=255,second=255;String found="";
    for(Map.Entry<String,int[]> item:party.entrySet()){
      int score=distance(current,item.getValue());
      if(score<best){second=best;best=score;found=item.getKey();}else second=Math.min(second,score);
    }
    return name.equals(found)&&best<37&&second>=best+5;
  }
  private static int distance(int[] current,int[] sample){
    int best=76500;
    for(int width=40;width<=84;width+=4){
      int[] pos=new int[10];
      for(int i=0;i<10;i++)pos[i]=Math.round((2+i*5)*width/50f);
      for(int y=7;y+width<=148&&y<=54;y+=3)for(int x=15;x+width<=140&&x<=69;x+=3){
        int total=0,at=0;
        for(int j=0;j<10&&total<best;j++){
          int offset=(y+pos[j])*140+x;
          for(int i=0;i<10;i++){
            int a=current[at++],b=sample[offset+pos[i]];
            total+=Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))+Math.abs(Color.blue(a)-Color.blue(b));
          }
        }
        best=Math.min(best,total);
      }
    }
    return best/300;
  }
}