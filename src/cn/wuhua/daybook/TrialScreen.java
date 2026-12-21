package cn.wuhua.daybook;

import android.graphics.*;
import android.util.Base64;
import java.util.*;
import org.json.*;

/** Colour samples of controls, independent of seasonal artwork and character names. */
final class TrialScreen {
  final Vision v;
  final TargetLocator.Marks marks=new TargetLocator.Marks(this);
  Point button(String name,int x,int y,int px,int py)throws Exception{
    Point p=marks.at(name,x,y,px,py,23);
    if(p==null||!Vision.ALL.contains(p.x,p.y))throw new Exception("试炼按钮未定位，未点击");
    return p;
  }
  final Map<String,Marker> refs=new HashMap<>();

  static final class Marker {
    final int[] x=new int[140], y=new int[140];
    final int px,py;
    final byte[] data;
    Marker(JSONArray a) throws Exception {
      int l=a.getInt(0), t=a.getInt(1), w=a.getInt(2)-l, h=a.getInt(3)-t;
      px=a.getInt(4); py=a.getInt(5);
      data=Base64.decode(a.getString(6),Base64.DEFAULT);
      for(int i=0;i<x.length;i++) {
        x[i]=l+(i%14*2+1)*w/28;
        y[i]=t+(i/14*2+1)*h/20;
      }
    }
  }

  TrialScreen(Runner r) throws Exception {
    this(r.v,r.store);
  }
  TrialScreen(Vision vision,Store store) throws Exception {
    this(vision, store, "trial/markers.json");
  }
  TrialScreen(Vision vision,Store store,String file) throws Exception {
    v=vision;
    JSONObject o=store.asset(file);
    for(Iterator<String> it=o.keys();it.hasNext();) {
      String k=it.next();
      refs.put(k,new Marker(o.getJSONArray(k)));
    }
  }

  Point pos(int x,int y) {return v.anchored(x,y,640,360);}
  int color(int x,int y) {
    Point p=pos(x,y);
    return Vision.ALL.contains(p.x,p.y)?v.pixels[p.y*1280+p.x]:0;
  }

  // Look for a small translation around the projected control. Keep RGB differences
  // so a dimmed button behind a modal can't pass as the foreground action.
  // Full-width phone builds can inset the HUD without moving the board.
  // Calibrate only on distinctive controls, then apply the same inset to taps.
  private int inset,viewWidth,viewHeight,lastMargin=-1;
  private Bitmap gridFrame;
  private TrialGrid grid;
  TrialGrid grid(){
    if(gridFrame!=v.image){
      gridFrame=v.image;
      TrialGrid next=new TrialGrid(this);
      grid=next.locate()?next:null;
    }
    return grid;
  }
  void resetEdge(){
    if(viewWidth!=v.viewW||viewHeight!=v.viewH||lastMargin!=v.margin()){
      viewWidth=v.viewW;viewHeight=v.viewH;lastMargin=v.margin();
      inset=Math.round(lastMargin/v.unitX());scores.clear();
    }
  }
  private Bitmap lastFrame;
  private final Map<String,Integer> scores=new HashMap<>();
  Point edge(int x,int y,int px,int py){
    resetEdge();
    return v.rawAnchor(x+(px==1280?-inset:px==0?inset:0),y,px,py);
  }
  int error(String key,int dx,int dy){
    Marker m=refs.get(key);
    if(m.px==640||!refs.containsKey("trialSection")||v.unitX()>.985f||dx!=0||dy!=0)
      return sample(key,dx,dy);
    resetEdge();
    if(lastFrame!=v.image){scores.clear();lastFrame=v.image;}
    if(scores.containsKey(key))return scores.get(key);
    int sign=m.px==0?1:-1;
    int best=sample(key,0,0),margin=0;
    if(inset!=0){
      int n=sample(key,inset*sign,0);
      if(n<best){best=n;margin=inset;}
    }
    boolean anchor=key.equals("training")||key.equals("deploy")||key.equals("prize")||key.equals("start")||
        key.equals("pause")||key.equals("title")||key.equals("prep");
    if(anchor&&best>23){
      int max=Math.round(640/v.unitX()-640);
      for(int shift=4;shift<=max;shift+=4){
        int n=sample(key,shift*sign,0);
        if(n<best){best=n;margin=shift;}
      }
    }
    if(anchor&&(best<=22||key.equals("pause")&&best<=32)&&inset!=margin){
      inset=margin;scores.clear();
    }
    scores.put(key,best);
    return best;
  }
  // Edge controls can be outside a centred board. Two separated marks must
  // agree on the same offset. Refuse two equally plausible copies.
  private Bitmap edgeFrame;
  private boolean aligned;
  boolean alignRight(String top,String bottom){
    if(v.unitX()>.985f)return true;
    if(v.image==edgeFrame)return aligned;
    edgeFrame=v.image;aligned=false;
    int current=Math.round(v.rightMargin()/v.unitX());
    int max=Math.round(640/v.unitX()-640);
    int best=255,other=255,offset=0;
    for(int step=-2;step<=max/5;step++){
      int d=step==-2?current:step==-1?max:5*step;
      int a=sample(top,current-d,0);
      if(a>25)continue;
      int b=sample(bottom,current-d,0);
      if(b>25)continue;
      int score=a+b;
      if(score<best){
        if(Math.abs(offset-d)>18)other=Math.min(other,best);
        offset=d;best=score;
      }else if(Math.abs(offset-d)>18)other=Math.min(other,score);
    }
    if(best==255){
      // The caller may still find a small common translation, using its own marks.
      return aligned=true;
    }
    if(other<=best+5)return false;
    v.rightMargin(Math.round(offset*v.unitX()));aligned=true;
    return true;
  }
  private int sample(String key,int dx,int dy) {
    Marker m=refs.get(key);
    if(!refs.containsKey("trialSection")&&m.px!=640)
      dx+=m.px==0?Math.round(v.margin()/v.unitX()):-Math.round(v.rightMargin()/v.unitX());
    float ux=v.unitX(),uy=v.unitY();
    int best=255, range=3;
    int[] offsets=new int[m.x.length];
    for(int i=0;i<offsets.length;i++) {
      int x=Math.round(m.px+(m.x[i]+dx-m.px)*ux);
      int y=Math.round(m.py+(m.y[i]+dy-m.py)*uy);
      if(x<range||y<range||x>=1280-range||y>=720-range)return 255;
      offsets[i]=1280*y+x;
    }
    for(int j=-range;j<=range;j++)for(int i=-range;i<=range;i++) {
      int sum=0,k=0;
      for(int p:offsets) {
        int c=v.pixels[p+j*1280+i];
        sum+=Math.abs(Color.red(c)-(m.data[k++]&255))
            +Math.abs(Color.green(c)-(m.data[k++]&255))
            +Math.abs(Color.blue(c)-(m.data[k++]&255));
        if(sum>=best*m.data.length) break;
      }
      best=Math.min(best,sum/m.data.length);
    }
    return best;
  }

  boolean has(String key){
    if(!refs.containsKey(key))return false;
    if(error(key,0,0)<=23)return true;
    switch(key){
      case "start":case "confirm":case "deploy":case "dialOK":
        return marks.offset(key,23)!=null;
      default:return false;
    }
  }
  boolean rewards(){return has("reward");}
  private Bitmap quickFrame;
  private Point quickPoint;
  Point quick(){
    if(quickFrame!=v.image){
      quickFrame=v.image;quickPoint=null;
      if(has("quick"))quickPoint=pos(831,71);
      else if(v.unitX()<.985f&&has("rules")){
        int spread=Math.round(640/v.unitX()-640)+22;
        int shift=new TrialGrid(this).find("quick",-spread,spread);
        if(shift!=Integer.MIN_VALUE)quickPoint=pos(831+shift,71);
      }
    }
    return quickPoint;
  }
  boolean overview(){return has("prize") && !rewards() && quick()==null;}
  boolean roster(){return quick()!=null && has("rules");}
  boolean fullRoster(){
    // Filled cards have a pale name strip. Use its background, not the level
    // badge, the printed name, or how many eligibility rules this season has.
    if(v.unitX()<.985f) {
      // Count contiguous name bands in the actual roster pane. Require all
      // twelve filled cards in addition to the unlocked start control.
      Point q=quick();
      if(q==null)return false;
      int total=0,limit=v.middle.localX(q.x)+84;
      for(int y:new int[]{361,675}){
        int span=0,hole=0;
        for(int x=v.middle.localX(v.leftX(6));x<=limit;x++){
          int n=0;
          for(int j=-10;j<=10;j+=3){
            int c=color(x,y+j);
            if(Color.red(c)>155&&Color.green(c)>155&&Color.blue(c)>145)n++;
          }
          if(n>=3&&x<limit){span+=1+hole;hole=0;}
          else if(span>0 && (x==limit||++hole>3)){
            if(span>=72&&span<=160)total++;
            span=hole=0;
          }
        }
      }
      return total==12;
    }
    for(int i=0;i<12;i++){
      int light=0;
      int x=85+Math.round(148.5f*(i%6)),y=i<6?361:675;
      for(int dx=-54;dx<=54;dx+=6)for(int dy=-9;dy<=9;dy+=3){
        int c=color(x+dx,y+dy);
        if(Color.red(c)>155 && Color.green(c)>155 && Color.blue(c)>145)light++;
      }
      if(light<58)return false;
    }
    return true;
  }
  boolean picker(){return grid()!=null;}
  // The rule heading stays visible, while the rules and level limits change.
  boolean trialPicker(){return picker() && (has("rules") || has("title"));}
  boolean field(){return has("field") && (has("enable") || has("disable"));}
  boolean bench(){return has("prep") && has("enemy") && !field();}
  boolean stats(){return has("results") && has("confirm");}
  boolean deploy(){return has("deploy") && error("pause",0,0)<40;}
  boolean empty(int i){return error("empty",col(i)-101,0)<17;}
  int col(int i){return Math.round(101+(i%6)*106.1f);}
  int stage(){
    int n=0;
    // Each cleared moon bears the same red seal, even when the halo of the
    // next moon changes its background. A gap indicates a transitioning frame.
    for(int i=0;i<5;i++){
      int red=0;
      int x=Math.round(74+104.4f*i);
      for(int j=131;j<168;j+=2)for(int k=x-20;k<x+20;k+=2){
        int c=color(k,j);
        if(Color.red(c)>60 && Color.red(c)-Color.green(c)>42 &&
            Color.red(c)-Color.blue(c)>25)red++;
      }
      if(red>=56){
        if(n!=i)return -1;
        n++;
      }
    }
    return n+1;
  }
  int activeField(){
    int found=-1;
    for(int i=0;i<4;i++) {
      int light=0;
      for(int x=255;x<=388;x+=6)for(int y=172;y<=208;y+=6) {
        int c=color(x,y+i*78);
        if(Color.red(c)>149 && Color.green(c)>148)light++;
      }
      if(light>80){
        if(found!=-1)return -1;
        found=i;
      }
    }
    return found;
  }
  // A with the green arc is already on. A slash can also occur during the
  // transition into auto, so the duty banner always takes precedence.
  enum Auto { ON, OFF, UNKNOWN }
  // The duty banner covers the bottom legend. In the spring position the
  // right edge of the clock has two red rings, the left edge has blue ones.
  boolean spring(){
    if(error("springWheel",0,0)>17)return false;
    int red=0;
    for(int y=46;y<104;y+=2)for(int x=692;x<723;x+=2){
      Point p=v.anchored(x,y,640,0);
      int c=v.pixels[p.y*1280+p.x];
      if(Color.red(c)>Color.green(c)+20 && Color.red(c)>Color.blue(c)+12)red++;
    }
    return red>=22;
  }
  boolean canDial(){return spring() && has("spring") && has("dial") && has("wait");}
  boolean toSummer(){return has("springFrom") && has("summerTo") && has("dialOK");}
  Auto auto(){
    if(error("duty",0,0)<24)return Auto.ON;
    if(error("pause",0,0)>43)return Auto.UNKNOWN;
    int a=error("auto",0,0),off=error("manual",0,0);
    if(a<31 && a+3<off)return Auto.ON;
    if(off<31 && off+3<a)return Auto.OFF;
    return Auto.UNKNOWN;
  }
}
