package cn.wuhua.daybook;

import android.graphics.*;
import android.util.Base64;
import java.util.*;
import org.json.*;

/** Match the same face in the scrolling list, the bench and the deployed party.
 * Only name-confirmed samples can be added to the local skin library. */
final class TrialFaces {
  static final String KEY="trialPortraitsV1";
  final Store store;
  final TrialScreen s;
  final Vision v;
  final Map<String,List<byte[]>> samples=new LinkedHashMap<>();
  final JSONObject learned;
  final Map<String,String> catalog=new HashMap<>();
  final String[] team;

  TrialFaces(Runner r,TrialScreen s) throws Exception {
    this(r.store,s,TrialProject.team(r.p));
  }

  TrialFaces(Store store,TrialScreen s,String[] team) throws Exception {
    this.store=store; this.s=s; v=s.v; this.team=team;
    JSONObject built=store.asset("trial/faces.json");
    learned=new JSONObject(store.prefs.getString(KEY,"{}"));
    Set<String> all=new LinkedHashSet<>(Arrays.asList(team));
    JSONArray people=new GameData(store).people;
    for(int i=0;i<people.length();i++)all.add(people.getJSONObject(i).getString("name"));
    for(String name:all){
      catalog.put(RoleLabel.key(name),name);
      List<byte[]> a=new ArrayList<>();
      if(built.has(name))a.add(Base64.decode(built.getString(name),Base64.DEFAULT));
      JSONArray more=learned.optJSONArray(name);
      if(more!=null)for(int i=0;i<more.length();i++)a.add(Base64.decode(more.getString(i),Base64.DEFAULT));
      samples.put(name,a);
    }
  }

  void learn(String name,byte[] face) throws Exception {
    List<byte[]> a=samples.get(name);
    if(a==null || a.stream().anyMatch(f->distance(f,face)<12))return;
    JSONArray more=learned.optJSONArray(name);
    if(more==null)learned.put(name,more=new JSONArray());
    more.put(Base64.encodeToString(face,Base64.NO_WRAP));
    a.add(face);
    store.prefs.edit().putString(KEY,learned.toString()).apply();
  }

  // Keep the original sample layout so installed users keep their learned
  // portraits. Ignore the entire level and class badge areas in every comparison.
  static final int[] FACE_BYTES=faceBytes();
  private static int[] faceBytes(){
    int[] indices=new int[363];
    int offset=0,count=0;
    for(int y=-30;y<=30;y+=6)for(int x=-30;x<=30;x+=6){
      if(x+y>=44 || x+y<=-48)continue;
      if(!(x>=-6 && y>=12) && !(x<=-12 && y<=-12)){
        for(int c=0;c<3;c++)indices[count++]=offset+c;
      }
      offset+=3;
    }
    return Arrays.copyOf(indices,count);
  }

  // Average patches to smooth scaling noise.
  byte[] face(int x,int y) {return face(x,y,1f);}

  // The same artwork appears in smaller squares in the sweep and battle reports.
  byte[] face(int x,int y,float scale) {
    int radius=scale<.8f?1:2,area=(2*radius+1)*(2*radius+1);
    byte[] out=new byte[363]; int n=0;
    for(int j=-30;j<=30;j+=6)for(int i=-30;i<=30;i+=6){
      if(i+j>=44 || i+j<=-48)continue;
      int red=0,g=0,b=0;
      int cx=x+Math.round(i*scale),cy=y+Math.round(j*scale);
      for(int y1=-radius;y1<=radius;y1++)for(int x1=-radius;x1<=radius;x1++){
        int c=s.color(cx+x1,cy+y1);
        red+=Color.red(c);g+=Color.green(c);b+=Color.blue(c);
      }
      out[n++]=(byte)(red/area);out[n++]=(byte)(g/area);out[n++]=(byte)(b/area);
    }
    return Arrays.copyOf(out,n);
  }

  static int distance(byte[] a,byte[] b) {
    if(a.length!=327 || b.length!=327)return 255;
    int n=0;
    for(int i:FACE_BYTES)n+=Math.abs((a[i]&255)-(b[i]&255));
    return n/FACE_BYTES.length;
  }

  String match(int x,int y) {
    String result=identify(x,y);
    return Arrays.asList(team).contains(result)?result:null;
  }

  String identify(int x,int y) {
    List<byte[]> probes=new ArrayList<>();
    for(int dy=-4;dy<=4;dy+=2)probes.add(face(x,y+dy));
    return identify(probes);
  }

  String identify(List<byte[]> probes) {
    int best=255,other=255;
    String found=null;
    for(Map.Entry<String,List<byte[]>> e:samples.entrySet()){
      int score=255;
      for(byte[] a:e.getValue())for(byte[] b:probes)score=Math.min(score,distance(a,b));
      if(score<best){other=best;best=score;found=e.getKey();}
      else other=Math.min(other,score);
    }
    return best<=20 && best+6<=other ? found:null;
  }

  static int column(int i){return 510+110*i;}

  // A fling need not stop on a row boundary. Ignore clipped and faded rows, and
  // overlap the next scroll so that each portrait is seen without the bottom mask.
  List<Integer> rows() {
    List<Integer> rows=new ArrayList<>();
    int start=0,last=0;
    for(int y=123;y<=613;y++) {
      int sum=0;
      for(int col=0;col<4;col++)for(int dx=-32;dx<=32;dx+=8) {
        int c=s.color(column(col)+dx,y);
        sum+=Color.red(c)+Color.green(c)+Color.blue(c);
      }
      if(y<613 && sum>34*108) {
        if(start==0)start=y;
        last=y;
      }else if(start!=0 && (y-last>=3 || y==613)){
        if(last-start>=78 && last-start<99)rows.add((start+last+1)/2);
        start=0;
      }
    }
    return rows;
  }

  // The last row can hold fewer than four cards. A black cell is not
  // an unknown skin. Check content inside the frame, ignoring its border.
  boolean occupied(int x,int y) {
    int lit=0;
    for(int j=-32;j<=32;j+=8)for(int i=-32;i<=32;i+=8){
      int c=s.color(x+i,y+j);
      if(Color.red(c)+Color.green(c)+Color.blue(c)>75)lit++;
    }
    return lit>=23;
  }

  boolean selected(int x,int y) {
    int count=0;
    for(int d=-36;d<=36;d+=3) for(int side:new int[]{-1,1}) {
      boolean cyan=false;
      for(int a=37;a<=44;a++){
        int c=s.color(x+side*a,y+d);
        if(Color.green(c)>161 && Color.blue(c)>154 && Color.green(c)-Color.red(c)>54)cyan=true;
      }
      if(cyan)count++;
    }
    return count>=26;
  }

  String readName() throws Exception {
    Rect box=v.anchored(new Rect(71,244,300,297),640,360);
    StringBuilder label=new StringBuilder();
    for(Ocr.Word w:v.words(box))label.append(w.text);
    String n=lookup(label.toString());
    if(n!=null)return n;
    // Some ornate letterforms are missed by the text detector. Read only the
    // printed line, trimming the empty gradient at the right of short names.
    int last=0;
    for(int x=81;x<289;x++)for(int y=258;y<=281;y++){
      int c=s.color(x,y);
      if(Color.red(c)>193 && Color.green(c)>186 && Color.blue(c)>163)last=x;
    }
    if(last<104)return null;
    Rect line=v.anchored(new Rect(74,251,last+5,290),640,360);
    String labelName=lookup(RoleLabel.line(v,line));
    if(labelName!=null)return labelName;
    for(int h:new int[]{14,18}){
      Rect tight=v.anchored(new Rect(77,269-h,last+3,269+h),640,360);
      labelName=lookup(RoleLabel.line(v,tight));
      if(labelName!=null)return labelName;
    }
    return null;
  }

  String lookup(String text) {
    return catalog.get(RoleLabel.key(text));
  }
}
