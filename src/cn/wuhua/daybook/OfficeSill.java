package cn.wuhua.daybook;

import android.graphics.Point;

/** Small seated cat beside the bright office window. The tail can be
 * outside the game surface. Only the visible face and ledge are used. */
final class OfficeSill {
  private static final int W=1280,H=720;

  private static boolean eye(int z){
    int r=z>>16&255,g=z>>8&255,b=z&255;
    return r>=145&&g>=145&&b>=145&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<56;
  }

  private static int light(int c){
    return ((c>>16&255)+2*(c>>8&255)+(c&255))>>2;
  }

  private static boolean red(int z){
    int r=z>>16&255;
    return r>=89&&r-(z>>8&255)>46&&r-(z&255)>35;
  }

  private static int sample(int[] pixels,int x,int y,int dx,int dy,float sx,float sy){
    int xx=x+Math.round(dx*sx),yy=y+Math.round(dy*sy);
    return xx<0||xx>=W||yy<0||yy>=H?0:pixels[yy*W+xx];
  }

  private static boolean ear(int[] p,int x,int y,float sx,float sy,boolean far){
    int hits=0;
    for(int dy=-3;dy>=-23;dy--){
      int yy=y+Math.round(dy*sy);
      if(yy<0)break;
      int lo=far?15:-17,hi=far?26:-2;
      for(int dx=lo;dx<=hi;dx++){
        int xx=x+Math.round(dx*sx);
        if(xx>=0 && xx<W && red(p[yy*W+xx]) && ++hits>=3)return true;
      }
    }
    return false;
  }

  private static boolean seated(int[] p,int x,int y,float sx,float sy){
    // Light forehead, dark sloping jaw, and a lighter surface immediately below.
    int brow=0,chin=0,wood=0,contrast=0;
    for(int dx=0;dx<=15;dx+=3){
      int high=sample(p,x,y,dx,-10,sx,sy);
      int low=sample(p,x,y,dx,9,sx,sy);
      int shelf=sample(p,x,y,dx-5,22,sx,sy);
      if(high==0||low==0||shelf==0)continue;
      int a=light(high),b=light(low);
      if(a>=76&&a<=169&&Math.abs((high>>16&255)-(high&255))<38)brow++;
      if(b>=18&&b<78&&(low>>16&255)>(low>>8&255)+5)chin++;
      if(a-b>=37)contrast++;
      if(light(shelf)>107&&(shelf>>16&255)>(shelf&255)+12)wood++;
    }
    if(brow<4||chin<4||contrast<4||wood<4)return false;
    // A row of similar marks on clothing or a display can look like a
    // face. Verify the uninterrupted window and wooden ledge beside it.
    int background=0;
    for(int dx=-35;dx>=-75;dx-=8){
      int glass=sample(p,x,y,dx,-14,sx,sy);
      int ledge=sample(p,x,y,dx,25,sx,sy);
      int warmth=(ledge>>16&255)-(ledge&255);
      if(light(glass)>=166 && light(ledge)>=119 && warmth>=12 && warmth<85)background++;
    }
    if(background<4)return false;
    // Both small white eyes have dark surrounds. Do not accept a white
    // sign, two characters of a caption, or only the red tips.
    int whites=0,left=0,right=0;
    for(int dx=-7;dx<=7;dx++)
      for(int dy=-3;dy<=3;dy++)
        if(eye(sample(p,x,y,dx,dy,sx,sy))){
          whites++;
          if(dx<0)left++;
          if(dx>0)right++;
        }
    return left>=4&&right>=4&&whites>=11&&whites<=65&&ear(p,x,y,sx,sy,true)&&ear(p,x,y,sx,sy,false);
  }

  static Point locate(int[] p,float ratio,Point reject){
    if(!Float.isFinite(ratio)||ratio<.5f||ratio>2f)return null;
    // Work from each pair of eye whites, independent of camera translation.
    for(int y=54;y<432;y++){
      int row=y*W, last=0,previous=0;
      for(int x=0;x<W;){
        while(x<W && !eye(p[row+x]))x++;
        int start=x;
        while(x<W && eye(p[row+x]))x++;
        int len=x-start, gap=start-last;
        // Open eyes may shrink to one bright pixel at the outer edges.
        // Both eye patches still need support in neighbouring scanlines.
        if(previous>=1&&previous<=12&&len>=1&&len<=12&&gap>=1&&gap<=17){
          int left=last-(previous+1)/2,right=(start+x-1)/2;
          int cx=(left+right)/2, span=right-left;
          if(span>=5&&span<=22&&light(p[row+cx])<140){
            // Half-closed eyes show two broad whites. Open eyes expose the
            // narrow outer crescents, whose separation is larger.
            for(int pose=0;pose<2;pose++){
              float scale=span/(pose==0?8f:12f);
              if(scale<.54f||scale>1.95f)continue;
              float sy=scale*ratio;
              int cy=y+Math.round(sy);
              if(light(p[(cy+Math.round(8*sy))*W+cx])>82)continue;
              for(int direction=1;direction>=-1;direction-=2){
                float sx=direction*scale;
                int tx=cx+Math.round(8*sx),ty=cy+Math.round(sy);
                if(tx<2||tx>=W-2)continue;
                if(reject!=null && Math.abs(tx-reject.x)<25 && Math.abs(ty-reject.y)<20)continue;
                int c=p[ty*W+tx];
                if(light(c)>134||light(c)<21)continue;
                if(seated(p,cx,cy,sx,sy))return new Point(tx,ty);
              }
            }
          }
        }
        previous=len;last=x;
      }
    }
    return null;
  }
}
