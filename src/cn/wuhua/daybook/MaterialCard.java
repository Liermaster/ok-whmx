package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.*;
import java.io.InputStream;
import java.util.*;
import org.json.*;

/** Independent evidence from a material detail popup. No access to the planned
 * recipe, requested profession, quantity, or the item under the popup. */
final class MaterialCard {
  private static final String[] TIERS={"I","II","III","IV","V"};
  private static final int[] RIM={0xff919191,0xff6ba731,0xff1fa9ac,0xffefce48,0xffed3939};
  private static final int N=17,RADIUS=6,SIZE=(N-1)*4+1+2*RADIUS;
  private static int smooth(int a,int b,int c,int d){
    // Bring crisp PNGs and downsampled screenshots to a comparable resolution.
    return 0xff000000|(((a&0xfcfcfc)+(b&0xfcfcfc)+(c&0xfcfcfc)+(d&0xfcfcfc))>>>2);
  }
  private static List<Art> library;
  final int x,y,tier;
  final String name;

  private MaterialCard(int x,int y,int tier,String name){
    this.x=x;this.y=y;this.tier=tier;this.name=name;
  }

  private static final class Art {
    final String name;
    final int grade;
    final int[] samples=new int[N*N];
    int count;
    Art(Context c,String name,int grade,String path,boolean stock)throws Exception{
      this.name=name;this.grade=grade;
      try(InputStream in=c.getAssets().open(path)){
        Bitmap b=BitmapFactory.decodeStream(in);
        if(b==null)throw new java.io.IOException(path);
        try{
          // Warehouse thumbnails omit the outer frame. Transparent certificate
          // artwork has a different canvas origin from a full square card.
          boolean transparent=!stock&&b.getWidth()==128;
          float scale=stock?.91f:transparent?1.02f:1f;
          float cx=(b.getWidth()-1)/2f+(transparent?6:0),cy=(b.getHeight()-1)/2f-(transparent?7:0);
          for(int i=0;i<N*N;i++){
            int x=Math.round(cx+(i%N-8)*4*scale),y=Math.round(cy+(i/N-8)*4*scale);
            int color=b.getPixel(x,y);
            if(Color.alpha(color)<225)continue;
            samples[i]=smooth(color,b.getPixel(x+1,y),b.getPixel(x,y+1),b.getPixel(x+1,y+1));
            count++;
          }
        }finally{b.recycle();}
      }
    }
    int score(int[] patch){
      if(count<N*N/2)return 999;
      int best=115;
      // Allow for thumbnail cropping and rounding at fractional display scales.
      for(int dy=0;dy<=2*RADIUS;dy++)for(int dx=0;dx<=2*RADIUS;dx++){
        int sum=0;
        for(int i=0;i<N*N&&sum<best*count;i++)if(samples[i]!=0)
          sum+=StockShelf.diff(samples[i],patch[(dy+i/N*4)*SIZE+dx+i%N*4]);
        best=Math.min(best,sum/count);
      }
      return best;
    }
  }

  static int grade(String name){
    for(int i=0;i<TIERS.length;i++)
      if(name.endsWith("核定牌"+TIERS[i])||name.equals("资质证明"+TIERS[i]))return i+1;
    return 0;
  }

  private static synchronized List<Art> library(Context c)throws Exception{
    if(library!=null)return library;
    Store store=new Store(c);
    JSONObject art=store.asset("ui-art.json");
    JSONArray items=store.asset("stock.json").getJSONArray("items");
    List<Art> result=new ArrayList<>();
    for(int i=0;i<items.length();i++){
      String key=items.getJSONArray(i).getString(1);
      if(grade(key)==0&&!key.equals("建立档案")&&!items.getJSONArray(i).getString(2).equals("突破材料"))continue;
      JSONArray ref=art.optJSONArray(key);
      boolean stock=ref==null||!ref.getString(1).equals("seal");
      int rim=key.equals("建立档案")?5:grade(key);
      for(int t=0;t<GrowthPlan.MATERIALS.length;t++)
        if(Arrays.asList(GrowthPlan.MATERIALS[t]).contains(key))rim=t+1;
      result.add(new Art(c,key,rim,stock?String.format(Locale.ROOT,"stock/%03d.png",i):ref.getString(0),stock));
    }
    for(Iterator<String> it=art.keys();it.hasNext();){
      String key=it.next(),normal=GrowthPlan.normal(key);
      if(normal.startsWith("资质证明")&&grade(normal)>0)
        result.add(new Art(c,normal,grade(normal),art.getJSONArray(key).getString(0),false));
    }
    library=result;
    return library;
  }

  // Detect the top of the teal title strip below the inventory badge. Short
  // popups and popups with a list of sources have different widths and heights.
  private static Point locate(GamePanel p,List<Ocr.Word> words){
    Point found=null;
    for(Ocr.Word w:words){
      if(!w.text.contains("库")&&!w.text.contains("存"))continue;
      if(!GrowthStock.key(w.text).matches("(?:库存|库|存)[0-9,，.万亿]*"))continue;
      int row=p.localY(w.box.centerY()),col=p.localX(w.box.centerX());
      if(row<60||row>330||col<680)continue;
      Point hit=null;
      for(int y=row+14;y<=row+39;y++){
        int run=0;
        for(int x=310;x<=665;x++){
          if(StockShelf.diff(p.pixel(x,y),0xff21786c)>55){run=0;continue;}
          if(++run<80)continue;
          int left=x-run+1;
          if(StockShelf.diff(p.pixel(left+9,y+34),0xff21786c)>80)continue;
          hit=new Point(left-76,y+38);
          break;
        }
        if(hit!=null)break;
      }
      if(hit!=null){
        if(found!=null&&!found.equals(hit))return null;
        found=hit;
      }
    }
    return found;
  }

  // Require a consistent hue along at least three sides, including a vertical
  // and a horizontal edge. The illustration itself is checked independently.
  static int rim(GamePanel p,int x,int y){
    int[] votes=new int[RIM.length];
    for(int side=0;side<4;side++){
      int best=91,which=-1;
      for(int k=48;k<=55;k++){
        int[] sums=new int[RIM.length];
        int offset=(side%2==0?k:-k);
        for(int t=-30;t<=30;t+=5){
          int c=p.pixel(x+(side<2?t:offset),y+(side<2?offset:t));
          for(int i=0;i<RIM.length;i++)sums[i]+=StockShelf.diff(c,RIM[i]);
        }
        for(int i=0;i<RIM.length;i++)if(sums[i]/13<best){best=sums[i]/13;which=i;}
      }
      if(which>=0)votes[which]++;
    }
    for(int i=0;i<votes.length;i++)if(votes[i]>=3)return i+1;
    return 0;
  }

  static MaterialCard find(Vision v,List<Ocr.Word> words)throws Exception{
    GamePanel p=v.middle;
    Point at=locate(p,words);
    if(at==null)return null;
    int tier=rim(p,at.x,at.y);
    if(tier==0)return null;
    int[] patch=new int[SIZE*SIZE];
    for(int i=0;i<patch.length;i++){
      int x=at.x+i%SIZE-SIZE/2,y=at.y+i/SIZE-SIZE/2;
      patch[i]=smooth(p.pixel(x,y),p.pixel(x+1,y),p.pixel(x,y+1),p.pixel(x+1,y+1));
    }
    int best=115,second=115;
    String name="";
    for(Art art:library(v.ctx)){
      if(art.grade!=tier)continue;
      int score=art.score(patch);
      if(score<best){second=best;best=score;name=art.name;}
      else second=Math.min(score,second);
    }
    if(best>67||second-best<13)name="";
    return new MaterialCard(at.x,at.y,tier,name);
  }

  // null lets unrelated inventory items use their existing readers. An empty
  // string denotes a conflict and must not fall through to another text line.
  String resolve(Vision v,List<Ocr.Word> words)throws Exception{
    GamePanel p=v.middle;
    List<Ocr.Word> parts=new ArrayList<>();
    for(Ocr.Word w:words){
      int dx=p.localX(w.box.centerX())-x,dy=p.localY(w.box.centerY())-y;
      if(dx>=76&&dx<=400&&Math.abs(dy+18)<=17)parts.add(w);
    }
    parts.sort(Comparator.comparingInt(w->w.box.left));
    StringBuilder label=new StringBuilder();
    for(Ocr.Word w:parts)label.append(w.text);
    String raw=GrowthStock.key(label.toString());
    if(name.isEmpty()){
      int level=grade(GrowthPlan.normal(label.toString()).toUpperCase(Locale.ROOT));
      return level>0&&level!=tier?"":null;
    }
    String key=GrowthStock.key(name);
    if(grade(name)==0)return raw.isEmpty()||key.contains(raw)?name:"";
    String stem=key.substring(0,key.length()-TIERS[tier-1].length());
    String body=GrowthAudit.printed(v,stem,words,p.x(x+90),p.y(y-18));
    if(body==null||!body.isEmpty()&&!body.equals(key))return "";
    if(raw.isEmpty()||key.equals(raw)||stem.contains(raw)||raw.contains("牌")&&key.endsWith(raw))return name;
    // A plausible but different Roman numeral requires independent evidence.
    if(!raw.startsWith(stem))return "";
    if(body.equals(key))return name;
    for(Ocr.Word w:parts)if(GrowthAudit.reread(v,w,key))return name;
    return "";
  }
}
