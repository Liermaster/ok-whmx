package cn.wuhua.daybook;

import android.graphics.Bitmap;
import android.graphics.Point;
import org.json.JSONArray;

/** A weak appearance hint for tightly cropped room sprites. Never authorizes an invitation. */
final class SpriteHint {
  private static final int N=10;
  private static int average(int[] pixels,int stride,int x,int y){
    int at=y*stride+x,red=0,green=0,blue=0;
    for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2){
      int c=pixels[at+i*stride+j];
      red+=(c>>16)&255;green+=(c>>8)&255;blue+=c&255;
    }
    return (red/4<<16)|(green/4<<8)|blue/4;
  }
  static JSONArray sample(Bitmap b){
    int h=b.getHeight(),w=b.getWidth();
    if(h<80||w<h*.46||w>h*.92)return null;
    int[] pixels=new int[w*h];
    b.getPixels(pixels,0,w,0,0,w,h);
    int side=Math.round(h*.4f),cy=Math.round(h*.24f);
    JSONArray out=new JSONArray();
    for(int j=0;j<N;j++)for(int i=0;i<N;i++){
      int x=w/2+offset(i,side),y=cy+offset(j,side);
      if((pixels[y*w+x]>>>24)<100)return null;
      out.put(average(pixels,w,x,y));
    }
    return out;
  }
  private static int offset(int index,int size){
    return Math.round((index-4.5f)*size/N);
  }
  private static int diff(int a,int b){
    return Math.abs((a>>16)-(b>>16))+Math.abs(((a>>8)&255)-((b>>8)&255))+Math.abs((a&255)-(b&255));
  }
  static double error(JSONArray reference,int[] pixels,int width,int cx,int cy,float sx,float sy){
    if(reference==null||reference.length()!=N*N)return Double.POSITIVE_INFINITY;
    int[] ref=new int[N*N];
    for(int i=0;i<ref.length;i++)ref[i]=reference.optInt(i);
    int best=Integer.MAX_VALUE;
    int[] dx=new int[N],dy=new int[N];
    for(int size=24;size<=64;size+=4){
      for(int i=0;i<N;i++){
        dx[i]=offset(i,Math.round(size*sx));dy[i]=offset(i,Math.round(size*sy));
      }
      for(int ty=-24;ty<=24;ty+=4)for(int tx=-16;tx<=16;tx+=4){
        int x=cx+Math.round(tx*sx),y=cy+Math.round(ty*sy);
        if(x+dx[0]<1||y+dy[0]<1||x+dx[N-1]>=width-1||y+dy[N-1]>=pixels.length/width-1)continue;
        int normal=0,flip=0;
        for(int j=0;j<N&&(normal<best||flip<best);j++)for(int i=0;i<N;i++){
          int c=average(pixels,width,x+dx[i],y+dy[j]);
          normal+=diff(c,ref[j*N+i]);flip+=diff(c,ref[j*N+N-1-i]);
        }
        best=Math.min(best,Math.min(normal,flip));
      }
    }
    return best/(3.0*N*N);
  }
  static double bonus(Vision v,Point bubble,JSONArray head){
    if(head==null)return 0;
    float sx=v.unitX(),sy=v.unitY();
    double distance=error(head,v.pixels,1280,bubble.x-Math.round(44*sx),bubble.y+Math.round(55*sy),sx,sy);
    return Math.max(0,Math.min(.24,(30-distance)*.05));
  }

  static JSONArray body(Bitmap b){
    int h=b.getHeight(),w=b.getWidth();
    if(h<80||w<h*.46||w>h*.92)return null;
    int side=Math.round(h*.4f),size=Math.round(side*.74f);
    int cx=w/2,cy=Math.round(h*.24f)+Math.round(side*.85f);
    int[] p=new int[w*h];b.getPixels(p,0,w,0,0,w,h);
    JSONArray row=new JSONArray();
    for(int y=0;y<N;y++)for(int x=0;x<N;x++){
      int i=cx+offset(x,size),j=cy+offset(y,size);
      if((p[j*w+i]>>>24)<100)return null;
      row.put(average(p,w,i,j));
    }
    return row;
  }

  private static int luminance(int c){return ((c>>>16)+2*((c>>>8)&255)+(c&255))/4;}
  private static double correlation(double xx,double yy,double xy){
    return xx<=0||yy<=0?0:Math.max(-1,Math.min(1,xy/Math.sqrt(xx*yy)));
  }
  // Match both orientations. Small windows can match a blank patch of hair;
  // include contrast and local gradients to distinguish the outline from the palette.
  private static double texture(int[] a,int[] b,boolean flip){
    long x=0,y=0,xx=0,yy=0,xy=0,dx=0,dy=0,dxy=0;
    int sum=0,sign=flip?-1:1;
    for(int i=0;i<100;i++){
      int j=flip?i+9-2*(i%10):i;
      int l=luminance(a[i]),r=luminance(b[j]);
      x+=l;y+=r;xx+=l*l;yy+=r*r;xy+=l*r;
      sum+=diff(a[i],b[j]);
      if(i%10==9||i>=90)continue;
      int ax=l-luminance(a[i+1]),ay=l-luminance(a[i+10]);
      int bx=r-luminance(b[j+sign]),by=r-luminance(b[j+10]);
      dx+=ax*ax+ay*ay;dy+=bx*bx+by*by;dxy+=ax*bx+ay*by;
    }
    return sum/300.0+12*(1-correlation(100*xx-x*x,100*yy-y*y,100*xy-x*y))
        +6*(1-correlation(dx,dy,dxy));
  }
  static double shape(Vision v,Point bubble,JSONArray head,JSONArray body){
    if(head==null||head.length()!=100)return 0;
    int[] ref=new int[100],patch=new int[100],dx=new int[10],dy=new int[10];
    for(int i=0;i<100;i++)ref[i]=head.optInt(i);
    float sx=v.unitX(),sy=v.unitY();
    double best=Double.POSITIVE_INFINITY;
    int bestX=0,bestY=0,bestSize=0;boolean mirror=false;
    for(int size=24;size<=64;size+=4){
      for(int i=0;i<N;i++){dx[i]=offset(i,Math.round(size*sx));dy[i]=offset(i,Math.round(size*sy));}
      double penalty=Math.max(0,48-size)*.35;
      for(int y=-24;y<=24;y+=4)for(int x=-16;x<=16;x+=4){
        int cx=bubble.x+Math.round((x-44)*sx),cy=bubble.y+Math.round((55+y)*sy);
        if(cx+dx[0]<1||cy+dy[0]<1||cx+dx[9]>=1279||cy+dy[9]>=719)continue;
        int a=0,b=0;
        for(int j=0;j<10&&Math.min(a,b)<300*(best-penalty);j++)for(int k=0;k<10;k++){
          int c=average(v.pixels,1280,cx+dx[k],cy+dy[j]);
          patch[j*10+k]=c;a+=diff(c,ref[j*10+k]);b+=diff(c,ref[j*10+9-k]);
        }
        if(Math.min(a,b)>=300*(best-penalty))continue;
        double normal=a>=300*(best-penalty)?best:texture(ref,patch,false)+penalty;
        double reversed=b>=300*(best-penalty)?best:texture(ref,patch,true)+penalty;
        if(Math.min(normal,reversed)<best){
          best=Math.min(normal,reversed);mirror=reversed<normal;bestX=cx;bestY=cy;bestSize=size;
        }
      }
    }
    if(best>=52)return 0;
    double similarity=Math.min(1,(52-best)/30);
    int torso=bestY+Math.round(bestSize*.85f*sy);
    if(body!=null&&body.length()==100&&torso+bestSize/2<719){
      int total=0;
      for(int j=0;j<10;j++)for(int k=0;k<10;k++){
        int x=bestX+offset(mirror?9-k:k,Math.round(bestSize*.74f*sx));
        int y=torso+offset(j,Math.round(bestSize*.74f*sy));
        total+=diff(average(v.pixels,1280,x,y),body.optInt(j*10+k));
      }
      similarity=similarity*.85+.15*Math.max(0,1-total/27000.0);
    }
    return similarity;
  }
}
