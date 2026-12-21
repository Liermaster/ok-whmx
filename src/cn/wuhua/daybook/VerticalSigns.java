package cn.wuhua.daybook;
import android.graphics.*;
import java.util.*;

/** Read upright four-character plaques from normalised game frames.
 * Content is a navigation candidate only on a corroborated overview. */
final class VerticalSigns {
  static List<Rect> panels(Vision v){
    int[] p=v.pixels;int w=1280,h=720;
    byte[] open=v.scratch().mask;int[] queue=v.scratch().pixels;
    float ux=v.unitX(),uy=v.unitY();
    ArrayList<Rect> out=new ArrayList<>();
    for(int value:new int[]{217,220,211,205,196}){
      for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){
        int i=w*y+x,c=p[i],r=(c>>16)&255,g=(c>>8)&255,b=c&255;
        open[i]=(byte)(Math.min(Math.min(r,g),b)>value?1:0);
      }
      int[] steps={1,-1,w,-w};
      for(int i=0;i<open.length;i++)if(open[i]!=0){
        int left=w,right=0,top=h,bottom=0,n=1;
        queue[0]=i;open[i]=0;
        for(int j=0;j<n;j++){
          int index=queue[j],x=index%w,y=index/w;
          left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bottom=Math.max(bottom,y);
          for(int step:steps)if(open[index+step]!=0){open[index+step]=0;queue[n++]=index+step;}
        }
        Rect a=new Rect(left,top,right+1,bottom+1);
        int dx=Math.round(a.width()/ux),dy=Math.round(a.height()/uy);
        if(dx<27||dx>49||dy<95||dy>130||dy<dx*2.55||dy>dx*3.55||n<a.width()*a.height()*.39||n>a.width()*a.height()*.82)continue;
        boolean duplicate=false;
        for(Rect prior:out)if(Math.abs(a.centerX()-prior.centerX())<24&&Math.abs(a.centerY()-prior.centerY())<36)duplicate=true;
        if(!duplicate)out.add(a);
      }
      if(out.size()>9)return Collections.emptyList();
    }
    out.sort(Comparator.comparingInt(Rect::centerX));return out;
  }
  static String read(Vision v, Rect b)throws Exception{
    Map<String,Integer> votes=new LinkedHashMap<>();
    int x=b.centerX();
    if(x<18||x>1262||b.top<5||b.bottom>715)return "";
    int half=Math.round(12*v.unitX());
    for(int dy:new int[]{-2,0,2})for(int size:new int[]{21,22,23}){
      int top=b.centerY()+dy-Math.round(2*size*v.unitY());
      Bitmap line=Bitmap.createBitmap(108,26,Bitmap.Config.ARGB_8888);
      Canvas cv=new Canvas(line);cv.drawColor(Color.WHITE);
      for(int i=0;i<4;i++){
        int y=top+Math.round(size*i*v.unitY()),end=top+Math.round(size*(i+1)*v.unitY());
        cv.drawBitmap(v.image,new Rect(x-half,y,x+half,end),new Rect(6+24*i,2,30+24*i,24),null);
      }
      String word;try{word=EventLayout.clean(v.ocr.line(line));}finally{line.recycle();}
      if(word.matches("[\\p{IsHan}]{4}")&&votes.merge(word,1,Integer::sum)>=5)return word;
    }
    for(String word:votes.keySet())if(votes.get(word)>=5)return word;
    return "";
  }
}