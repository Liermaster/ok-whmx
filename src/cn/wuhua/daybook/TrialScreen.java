package cn.wuhua.daybook;

import android.graphics.*;
import android.util.Base64;
import java.util.*;
import org.json.*;

/** Colour samples of controls, independent of seasonal artwork and character names. */
final class TrialScreen {
  final Vision v;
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
    return v.pixels[p.y*1280+p.x];
  }

  // Look for a small translation around the projected control. Keep RGB differences
  // so a dimmed button behind a modal can't pass as the foreground action.
  // Full-width phone builds can inset the HUD without moving the board.
  // Calibrate only on distinctive controls, then apply the same inset to taps.
  private int inset,viewWidth,viewHeight;
  private Bitmap lastFrame;
  private final Map<String,Integer> scores=new HashMap<>();
  Point edge(int x,int y,int px,int py){
    return v.anchored(x+(px==1280?-inset:inset),y,px,py);
  }
  int error(String key,int dx,int dy){
    Marker m=refs.get(key);
    if(m.px==640||!refs.containsKey("trialSection")||v.unitX()>.985f||dx!=0||dy!=0)
      return sample(key,dx,dy);
    if(viewWidth!=v.viewW||viewHeight!=v.viewH){inset=0;viewWidth=v.viewW;viewHeight=v.viewH;}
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
      int max=Math.min(110,Math.round(640/v.unitX()-640));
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
  private int sample(String key,int dx,int dy) {
    Marker m=refs.get(key);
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

  boolean has(String key){return error(key,0,0)<=23;}
  boolean rewards(){return has("reward");}
  boolean overview(){return has("prize") && !rewards() && !has("quick");}
  boolean roster(){return has("quick") && has("rules");}
  boolean fullRoster(){
    // Filled cards have a pale name strip. Use its background, not the level
    // badge, the printed name, or how many eligibility rules this season has.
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
  boolean picker(){
    // The floating progress panel can cover the sort controls during a swipe.
    // The two distinct buttons at the bottom and trial rules heading stay visible.
    return has("tick") && (has("filter") || (has("rules") && has("rosterCancel")));
  }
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
