package cn.wuhua.daybook;

import android.graphics.*;
import android.view.View;
import android.widget.*;
import java.io.InputStream;
import java.util.*;
import org.json.*;

/** Presentation assets only. Never reuse recognition crops or an image at a matching list position. */
final class ItemArt {
  final DashboardUi ui;
  private JSONObject index;
  private final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<String,Bitmap>(5*1024*1024){
    protected int sizeOf(String key, Bitmap value){return value.getByteCount();}
  };
  ItemArt(DashboardUi ui){this.ui=ui;}

  Bitmap load(String name){
    if(name==null||name.isEmpty())return null;
    try{
      if(index==null){
        JSONObject entries=new Store(ui).asset("ui-art.json");
        JSONObject byKey=new JSONObject();
        for(Iterator<String> it=entries.keys();it.hasNext();){
          String n=it.next();byKey.put(TradeBook.key(n),entries.getJSONArray(n));
        }
        index=byKey;
      }
      JSONArray asset=index.optJSONArray(TradeBook.key(name));
      if(asset==null)return null;
      String file=asset.getString(0);
      Bitmap art=cache.get(file);
      if(art!=null)return art;
      try(InputStream in=ui.getAssets().open(file)){
        Bitmap b=BitmapFactory.decodeStream(in);
        if(b==null)return null;
        art=fit(b,asset.getString(1));
        if(art!=b)b.recycle();
      }
      cache.put(file,art);
      return art;
    }catch(Exception ignored){return null;}
  }

  boolean add(LinearLayout parent,String name,int size){
    Bitmap image=load(name);
    if(image==null)return false;
    ImageView icon=new ImageView(ui);
    icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
    icon.setAdjustViewBounds(false);
    int inset=ui.dp(size>45?2:1);icon.setPadding(inset,inset,inset,inset);
    icon.setImageBitmap(image);
    if(name.startsWith("核定牌自选包")){
      FrameLayout stack=new FrameLayout(ui);
      stack.addView(icon,new FrameLayout.LayoutParams(-1,-1));
      TextView level=ui.text(name.substring("核定牌自选包".length()),10,true);
      level.setTextColor(DashboardUi.white);level.setBackground(ui.shape(DashboardUi.brand,4,false));
      ui.pad(level,3,1);
      stack.addView(level,new FrameLayout.LayoutParams(-2,-2,android.view.Gravity.BOTTOM|android.view.Gravity.END));
      parent.addView(stack,ui.lp(size,size));
    }else parent.addView(icon,ui.lp(size,size));
    ui.space(parent,10);return true;
  }

  // Frame art has the game's dark starburst tile. Suppress the peripheral tile in
  // the display layer only, preserving enclosed details and the original aspect ratio.
  static Bitmap fit(Bitmap b,String style){
    int w=b.getWidth(),h=b.getHeight(),len=w*h;
    int[] px=new int[len];b.getPixels(px,0,w,0,0,w,h);
    boolean framed=!style.equals("rgba");
    if(framed&&w>=32&&h>=32){
      boolean gear="gear".equals(style);
      byte[] mask=new byte[len];
      int[] next=new int[len];int end=0;
      for(int p=0;p<len;p++){
        int x=p%w,y=p/w,c=px[p];
        float fx=(x+.5f)/w,fy=(y+.5f)/h;
        float dx=Math.min(fx,1-fx),dy=Math.min(fy,1-fy);
        int r=Color.red(c),g=Color.green(c),blue=Color.blue(c);
        int value=Math.max(r,Math.max(g,blue)),chroma=value-Math.min(r,Math.min(g,blue));
        boolean edge=dx<.091f||dy<.091f||dx+dy<.193f;
        if(style.equals("memory")){
          boolean ring=Math.hypot(fx-.5,fy-.288)<.199;
          boolean base=fy>.415&&fy<.81&&Math.abs(fx-.5)<.148||fy>.77&&fy<.852&&Math.abs(fx-.5)<.191;
          if(!ring&&!base)edge=true;
        }
        if(style.equals("seal")&&Math.hypot(fx-.5,fy-.5)<.308)continue;
        if(style.equals("token")&&fx<.37f&&fy<.37f&&Math.hypot(fx-.17,fy-.17)<.188)edge=true;
        if(style.equals("choice")&&fx>.799f&&fy>.819f)edge=true;
        if(edge){
          mask[p]=2;next[end++]=p;
        }else if((value<60&&chroma<12&&(!gear||value>=31))||
          (value<123&&chroma<17&&(dx<.157f||dy<.157f))||
          (style.equals("chip")&&value<117&&chroma<27)){
          mask[p]=1;
        }
      }
      for(int k=0;k<end;k++){
        int p=next[k],x=p%w;
        if(x>0&&mask[p-1]==1){next[end++]=p-1;mask[p-1]=2;}
        if(x<w-1&&mask[p+1]==1){next[end++]=p+1;mask[p+1]=2;}
        if(p>=w&&mask[p-w]==1){next[end++]=p-w;mask[p-w]=2;}
        if(p+w<len&&mask[p+w]==1){next[end++]=p+w;mask[p+w]=2;}
      }
      for(int p=0;p<len;p++){
        if(mask[p]==2){px[p]=0;continue;}
        if(mask[p]==1)continue;
        int alpha=(mask[p-1]==2?1:0)+(mask[p+1]==2?1:0)+(mask[p-w]==2?1:0)+(mask[p+w]==2?1:0);
        if(alpha>0){
          int c=px[p],v=Math.max(Color.red(c),Math.max(Color.blue(c),Color.green(c)));
          int a=v<70?72:v<93?142:alpha>2?176:230;
          px[p]=(c&0xffffff)|(a<<24);
        }
      }
      removeMarks(px,w,h,next,mask);
    }
    int left=w,right=-1,top=h,bottom=-1;
    for(int i=0;i<len;i++)if(Color.alpha(px[i])>=32){
      int x=i%w,y=i/w;left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);
    }
    if(right<left||bottom<top)return b;
    left=Math.max(0,left-1);right=Math.min(w-1,right+1);
    top=Math.max(0,top-1);bottom=Math.min(h-1,bottom+1);
    return Bitmap.createBitmap(px,top*w+left,w,right-left+1,bottom-top+1,Bitmap.Config.ARGB_8888);
  }
  // Tiny detached marks belong to the decorative dotted line on card frames.
  private static void removeMarks(int[] px,int w,int h,int[] queue,byte[] state){
    Arrays.fill(state,(byte)0);
    for(int p=0;p<px.length;p++){
      if(px[p]==0||state[p]!=0)continue;
      int n=1,x1=w,x2=0,y1=h,y2=0;queue[0]=p;state[p]=1;
      for(int i=0;i<n;i++){
        int at=queue[i],x=at%w,y=at/w;
        x1=Math.min(x1,x);x2=Math.max(x2,x);y1=Math.min(y1,y);y2=Math.max(y2,y);
        for(int yy=y-1;yy<=y+1;yy++)for(int xx=x-1;xx<=x+1;xx++){
          int k=yy*w+xx;
          if(xx>=0&&xx<w&&yy>=0&&yy<h&&px[k]!=0&&state[k]==0){
            state[k]=1;queue[n++]=k;
          }
        }
      }
      boolean peripheral=x2<w*.17||x1>w*.83||y2<h*.17||y1>h*.83;
      if(n<=w*h/1250||peripheral&&(n<w*h/118||x2-x1<w*.04||y2-y1<h*.04))
        for(int i=0;i<n;i++)px[queue[i]]=0;
    }
  }
}
