package cn.wuhua.daybook;

import java.util.*;

/** Helpers for a confirmed character demo. Coordinates refer to the current 1280 x 720 frame.
 * No stage scripts or recognition of a particular guest, costume or skill are needed. */
final class DemoField {
  static final int W=1280,H=720;
  final int[] rgb;
  final float ux,uy;
  DemoField(int[] rgb,float x,float y){this.rgb=rgb;ux=x;uy=y;}
  static class Spot {
    final int x,y;
    int score;
    Spot(int x,int y,int score){this.x=x;this.y=y;this.score=score;}
    int dist(Spot p){return Math.abs(x-p.x)+Math.abs(y-p.y);}
    public String toString(){return x+","+y+"("+score+")";}
  }
  int dx(int v){return Math.round(v*ux);}
  int dy(int v){return Math.round(v*uy);}
  int pixel(int x,int y){return x<0||x>=W||y<0||y>=H?0:rgb[x+W*y];}
  static int red(int p){return p>>16&255;}
  static int green(int p){return p>>8&255;}
  static int blue(int p){return p&255;}
  static int max(int p){return Math.max(red(p),Math.max(green(p),blue(p)));}
  static boolean paper(int p){
    int r=red(p),g=green(p),b=blue(p);
    return r>174&&g>168&&b>160&&Math.abs(r-g)<17&&r-b>=-5&&r-b<25;
  }
  static boolean ice(int p){return red(p)>147&&green(p)>158&&blue(p)>155&&blue(p)+14>=red(p);}
  static boolean arrowWhite(int p){return red(p)>232&&green(p)>224&&blue(p)>199;}
  // The pointer swings and rotates around its tip. Its broad end can be gold instead of white.
  // Fit the vertical span and taper; project from the tip onto the indicated control.
  Spot pointer(){
    Spot best=null;
    int left=W-dx(389);
    for(int x=left;x<W-4;x+=3){
      int run=0;
      for(int y=dy(80);y<H-dy(54);y++){
        if(arrowWhite(rgb[y*W+x])){run++;continue;}
        if(run>=dy(24)){
          int mx=x,my=y-run/2;
          int l=mx,r=mx;
          while(l>left&&arrowWhite(pixel(l-1,my)))l--;
          while(r<W-1&&arrowWhite(pixel(r+1,my)))r++;
          if(r-l>dx(64)||r-l<dx(7)){run=0;continue;}
          mx=(l+r)/2;
          int top=my,bt=my,wide=0,thin=0;
          for(int j=my;j>=my-dy(98)&&j>=dy(68);j--){
            int k=width(mx,j);
            if(k<2||k>dx(65))break;
            top=j;wide=Math.max(k,wide);
          }
          for(int j=my;j<=my+dy(98)&&j<H-dy(42);j++){
            int k=width(mx,j);
            if(k<2||k>dx(65))break;
            bt=j;wide=Math.max(k,wide);
          }
          if(bt-top>=dy(50)&&bt-top<dy(139)&&wide>=dx(11)){
            thin=width(mx,bt-dy(8));
            int mid=width(mx,(top+bt)/2);
            int high=width(mx,top+(bt-top)*33/100);
            int sum=bt-top+wide;
            if(high>=dx(8)&&mid>=dx(7)&&thin<Math.max(mid,high)&&
                (best==null||sum>best.score)){
              int sx=0,num=0;
              for(int i=mx-dx(22);i<=mx+dx(22);i++)if(arrowWhite(pixel(i,bt-dy(4)))){sx+=i;num++;}
              best=new Spot(num>0?sx/num:mx,Math.min(H-dy(27),bt+dy(81)),sum);
            }
          }
        }
        run=0;
      }
    }
    return best;
  }
  int width(int x,int y){
    int count=0;
    for(int i=x-dx(32);i<=x+dx(32);i++)if(arrowWhite(pixel(i,y)))count++;
    return count;
  }
  // Four hollow inward-facing triangles. Test all four bases and slopes at the same radius.
  // A single ring, enemy cursor, damage text or a highlighted portrait is not a target.
  Spot target(){
    Spot best=null;
    for(int y=dy(12);y<H-dy(100);y++){
      int start=-1;
      for(int x=dx(55);x<W-dx(55);x++){
        if(ice(rgb[y*W+x])){if(start<0)start=x;continue;}
        if(start>=0&&x-start>=dx(14)&&x-start<=dx(48)){
          int cx=(x+start)/2;
          for(int radius=41;radius<=57;radius++){
            int cy=y+dy(radius);
            if(!ice(pixel(cx,cy+dy(radius)))&&!ice(pixel(cx,cy+dy(radius)+1)))continue;
            for(int off=-2;off<=2;off++){
              int k=rings(cx+off,cy,radius);
              if(k>=51&&(best==null||k>best.score))best=new Spot(cx+off,cy,k);
            }
          }
        }
        start=-1;
      }
    }
    return best;
  }
  int rings(int x,int y,int radius){
    int score=0;
    for(int i=0;i<4;i++){
      int nx=i==0?1:i==1?-1:0,ny=i==2?1:i==3?-1:0;
      int base=0,sides=0;
      for(int a=-9;a<=9;a+=3)if(near(x+dx(nx*radius+ny*a),y+dy(ny*radius+nx*a)))base++;
      if(base<4)return 0;
      int blank=0;
      for(int a=-9;a<=9;a+=3)if(!ice(pixel(x+dx(nx*(radius+6)+ny*a),y+dy(ny*(radius+6)+nx*a))))blank++;
      if(blank<3)return 0;
      for(int j=1;j<=5;j++)for(int side=-1;side<=1;side+=2){
        int r=radius-4*j,t=side*(12-j*2);
        if(near(x+dx(nx*r+ny*t),y+dy(ny*r+nx*t)))sides++;
      }
      if(sides<4)return 0;
      score+=base+sides;
    }
    return score;
  }
  boolean near(int x,int y){
    for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(ice(pixel(x+i,y+j)))return true;
    return false;
  }
  // Explanatory speech always has a wide parchment and the blue assistant card at its left.
  Spot speech(){
    for(int y=dy(94);y<H-dy(83);y+=4){
      int n=0;
      for(int x=640-dx(146);x<=640+dx(170);x+=9)if(paper(pixel(x,y)))n++;
      if(n<26*ux)continue;
      for(int x=640-dx(425);x<=640+dx(52);x+=4){
        int dark=0,snow=0,pale=0;
        for(int j=-28;j<=28;j+=6)for(int i=-34;i<=34;i+=6){
          int p=pixel(x+dx(i),y+dy(j));
          if(blue(p)>red(p)+16&&green(p)>red(p)+7&&red(p)<105&&blue(p)>59)dark++;
          if(ice(p))snow++;
          if(paper(pixel(x+dx(i+124),y+dy(j))))pale++;
        }
        if(dark>=50&&snow>=14&&pale>=69)return new Spot(x+dx(181),y+dy(30),dark+snow);
      }
    }
    return null;
  }
  static boolean health(int p){
    int r=red(p),g=green(p),b=blue(p);
    return r>=158&&r<=250&&g>=31&&g<=85&&Math.abs(g-b)<14&&r>g*2.32;
  }
  // A nearly empty bar can lose its red fill to rounding. Its class emblem still has
  // a narrow red right edge, alongside a black strip of the same width as a full bar.
  boolean rim(int p){
    int r=red(p),g=green(p),b=blue(p);
    return r>92&&r<182&&g<28&&b<33;
  }
  void depleted(List<Spot> list){
    for(int y=dy(17);y<H-dy(105);y++)for(int x=dx(87);x<W-dx(158);x++){
      if(!rim(rgb[y*W+x])||!rim(pixel(x,y-dy(6)))||!rim(pixel(x,y+dy(6))))continue;
      if(rim(pixel(x,y-dy(9)))||rim(pixel(x,y+dy(9)))||y<dy(95)&&x<dx(353))continue;
      int dark=0,white=0;
      for(int i=4;i<67;i+=3)for(int j=-4;j<=4;j+=4)if(max(pixel(x+dx(i),y+dy(j)))<108)dark++;
      if(dark<56)continue;
      for(int i=-27;i<-3;i+=2)for(int j=-8;j<=8;j+=2)if(ice(pixel(x+dx(i),y+dy(j))))white++;
      if(white<9)continue;
      Spot f=new Spot(x+dx(30),y+dy(83),0);
      boolean seen=false;
      for(Spot old:list)if(old.dist(f)<dx(52)){seen=true;break;}
      if(!seen)list.add(f);
    }
  }
  // Find the beginning of the red fill, including a one-segment enemy at very low health.
  List<Spot> enemies(){
    List<Spot> list=new ArrayList<>();
    for(int y=dy(15);y<H-dy(67);y++){
      for(int x=dx(89);x<W-dx(86);x++){
        if(!health(rgb[y*W+x])||health(rgb[y*W+x-1]))continue;
        if(y<dy(87)&&(x<dx(339)||x>W-dx(311))||y>H-dy(310)&&x>W-dx(315))continue;
        if(!health(pixel(x,y-dy(2)))||!health(pixel(x,y+dy(2))))continue;
        int top=0,bottom=0,bar=0,life=0,icon=0;
        for(int i=0;i<60;i+=3){
          int a=x+dx(i),p=pixel(a,y);
          if(max(pixel(a,y-dy(5)))<102)top++;
          if(max(pixel(a,y+dy(5)))<102)bottom++;
          if(max(p)<117||health(p))bar++;
          if(health(p))life++;
          if(i<30&&max(pixel(x-dx(i+2),y))<99)icon++;
        }
        if(bar<16||top<13||bottom<13||icon<2||life<1)continue;
        Spot foe=new Spot(x+dx(25),y+dy(85),life);
        boolean near=false;
        for(Spot f:list)if(Math.abs(f.x-foe.x)<dx(56)&&Math.abs(f.y-foe.y)<dy(16)){near=true;break;}
        if(!near)list.add(foe);
      }
    }
    depleted(list);
    // Prioritize bright target squares, then weaker enemies and the distance to the active unit.
    Spot hot=highlight();
    for(Spot p:list){
      int fire=0;
      for(int i=-43;i<=43;i+=4)for(int j=-6;j<=42;j+=3){
        int c=pixel(p.x+dx(i),p.y+dy(j));
        if(red(c)>194&&red(c)>green(c)+66&&green(c)>blue(c)-15)fire++;
      }
      p.score=Math.min(88,fire)*10-p.score*7-Math.abs(640-p.x)/3-Math.abs(p.y-341)/3;
      if(hot!=null&&Math.abs(p.x-hot.x)<dx(39)&&hot.y>=p.y-dy(38)&&hot.y<=p.y+dy(87))p.score+=1200;
    }
    Collections.sort(list,(a,b)->b.score-a.score);
    return list;
  }
  // A ready ultimate has cyan animated brackets outside its artwork. Cooldown digits
  // and portraits alone must not trigger it, even for a blue or white skill icon.
  boolean charged(){
    int count=0;
    for(int y=382;y<=513;y+=2)for(int x=1145;x<=1276;x+=2){
      if(Math.abs(x-1208)<38&&Math.abs(y-451)<38)continue;
      int p=pixel(W-dx(W-x),H-dy(H-y));
      if(blue(p)>211&&green(p)>149&&red(p)+29<green(p))count++;
    }
    return count>174;
  }
  // A lit icon and a pale cooldown numeral are both bright. A countdown
  // spans the middle of the button from top to bottom even if its art is dark.
  boolean cooling(){
    int rows=0,ink=0;
    for(int j=516;j<=550;j++){
      int line=0;
      for(int i=1084;i<=1106;i++){
        int p=pixel(W-dx(W-i),H-dy(H-j));
        if(red(p)>194&&green(p)>180&&blue(p)>127&&
            Math.abs(red(p)-green(p))<19&&red(p)>blue(p)+14)line++;
      }
      if(line>=2)rows++;
      ink+=line;
    }
    return rows>=29&&ink>157&&ink<478;
  }
  boolean jobReady(){
    int bright=0;
    for(int j=503;j<557;j+=2)for(int i=1064;i<1121;i+=2){
      int p=pixel(W-dx(W-i),H-dy(H-j));
      if(max(p)>155&&Math.max(green(p),red(p))>122)bright++;
    }
    // White strokes on a fully lit icon can resemble a digit. The dim layer
    // behind a real countdown also suppresses most of the surrounding art.
    return bright>228||bright>73&&!cooling();
  }
  // Eligible allies light up green on the floor. Prefer the highlighted cell, never a
  // fixed team slot. The current character/screen centre is only a fallback for self casts.
  Spot greenCell(){
    int[] bins=new int[W/8*H/8];
    for(int y=dy(98);y<H-dy(64);y+=2)for(int x=dx(145);x<W-dx(173);x+=2){
      int p=rgb[y*W+x];
      if(green(p)>138&&green(p)>red(p)+58&&green(p)>blue(p)+18)bins[(y/8)*160+x/8]++;
    }
    Spot best=null;
    for(int y=8;y<82;y++)for(int x=16;x<140;x++){
      if(bins[y*160+x]==0)continue;
      int mass=0,sx=0,sy=0;
      for(int j=-5;j<=5;j++)for(int i=-7;i<=7;i++){
        int n=bins[(y+j)*160+x+i];
        mass+=n;sx+=n*(8*(x+i)+4);sy+=n*(8*(y+j)+4);
      }
      if(mass>212*ux*uy&&(best==null||mass>best.score))best=new Spot(sx/mass,sy/mass,mass);
    }
    return best;
  }
  // Ground casts show a yellow outline, distinct from the thin orange range grid.
  // Find open diamonds by fitting all four edges, then prefer a cell by several foes.
  // A ring of adjacent yellow cells selects a direction, not a destination.
  // Project each visible health bar to its tile and score the four diagonals.
  // A body can obscure the very tile that points towards the greatest number of enemies.
  Spot direction(List<Spot> foes){
    if(foes.isEmpty())return null;
    Spot best=null;
    int visible=0;
    for(int h=-1;h<=1;h+=2)for(int v=-1;v<=1;v+=2){
      int x=640+dx(69*h),y=360+dy(47*v),core=0,rim=0;
      for(int i=-23;i<=23;i+=4)for(int j=-15;j<=15;j+=4){
        int p=pixel(x+dx(i),y+dy(j));
        if(red(p)>99&&red(p)>green(p)+6&&green(p)>blue(p)+36)core++;
      }
      for(int u=-1;u<=1;u+=2)for(int w=-1;w<=1;w+=2)
        for(int i=1;i<=7;i++)for(int delta=-6;delta<=6;delta+=2)
          if(gold(pixel(x+dx(u*6*i),y+dy(w*(37-i*4)+delta)))){rim++;break;}
      if(core>=62&&rim>=11)visible++;
      int score=0;
      for(Spot foe:foes){
        float a=h*(foe.x-640)/ux,b=v*((foe.y-360)/uy+40)*1.5f;
        if(a+b<59)continue;
        int offset=(int)Math.abs(a-b);
        score+=Math.max(0,145-offset)+(offset<66?235:0);
      }
      if(score>0&&(best==null||score>best.score))best=new Spot(x,y,score);
    }
    if(visible<2||best==null)return null;
    int outside=0;
    for(int i=-300;i<=300;i+=4)for(int j=-173;j<=173;j+=4)
      if((Math.abs(i)>145||Math.abs(j)>103)&&gold(pixel(640+dx(i),360+dy(j))))outside++;
    return outside<368?best:null;
  }
  Spot ground(List<Spot> foes){
    Spot axis=direction(foes);
    if(axis!=null)return axis;
    Spot best=null;
    for(int y=dy(108);y<H-dy(74);y+=4)for(int x=dx(144);x<W-dx(202);x+=4){
      if(Math.abs(x-640)<dx(43)&&Math.abs(y-360)<dy(48))continue;
      if(!gold(pixel(x,y-dy(32)))&&!gold(pixel(x,y-dy(36))))continue;
      int fill=0;
      for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
        int p=pixel(x+dx(i*10),y+dy(j*6));
        if(red(p)>99&&red(p)>green(p)+6&&green(p)>blue(p)+36)fill++;
      }
      if(fill<17)continue;
      int edges=0;
      for(int h=-1;h<=1;h+=2)for(int v=-1;v<=1;v+=2){
        int count=0;
        for(int i=1;i<=7;i++)for(int d=-4;d<=4;d+=2)
          if(gold(pixel(x+dx(h*i*6),y+dy(v*(35-4*i+d))))){count++;break;}
        if(count>=4)edges++;
      }
      if(edges<3)continue;
      int score=edges*15+fill-(Math.abs(x-640)+Math.abs(y-360))/12;
      for(Spot foe:foes)score+=Math.max(0,275-Math.abs(foe.x-x)-Math.abs(foe.y+dy(32)-y));
      if(best==null||score>best.score)best=new Spot(x,y,score);
    }
    return best;
  }
  static boolean gold(int p){
    return red(p)>204&&green(p)>154&&red(p)>green(p)+7&&red(p)-green(p)<70&&green(p)>blue(p)+76;
  }
  // Visible orange corners on a selectable enemy cell also work when the health bar
  // has scrolled behind the top rail. Require both diagonal edges of the diamond.
  Spot highlight(){
    Spot best=null;
    for(int y=dy(94);y<H-dy(107);y+=4)for(int x=dx(138);x<W-dx(175);x+=4){
      int a=0,b=0;
      for(int i=1;i<11;i++){
        int row=y+dy(45-4*i);
        if(hot(x-dx(i*6),row))a++;
        if(hot(x+dx(i*6),row))b++;
      }
      if(a>=4&&b>=4&&(best==null||a+b>best.score))best=new Spot(x,y,a+b);
    }
    return best;
  }
  boolean hot(int x,int y){
    for(int d=-2;d<=2;d+=2){
      int c=pixel(x,y+d);
      if(red(c)>202&&red(c)>green(c)+59&&green(c)>44&&green(c)>=blue(c)+7)return true;
    }
    return false;
  }
  // Look for open reachable tiles when a normal strike is out of range.
  // A translucent blue tile can look teal above grass. Test the luminous
  // perimeter as well as the floor; isolated blue characters are not walkable.
  boolean border(int x,int y){
    for(int j=-6;j<=6;j+=2){
      int p=pixel(x,y+dy(j));
      if(blue(p)>174&&blue(p)>green(p)+24&&green(p)>red(p)+56)return true;
    }
    return false;
  }
  int openCell(int x,int y){
    int edges=0,total=0;
    for(int h=-1;h<=1;h+=2)for(int v=-1;v<=1;v+=2){
      int side=0;
      for(int i=1;i<=7;i++)
        if(border(x+dx(i*h*7),y+dy(v*(39-i*5))))side++;
      total+=side;
      if(side>=4)edges++;
    }
    if(edges<2||total<15)return 0;
    int hits=0;
    for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
      if(Math.abs(i)+Math.abs(j)>3)continue;
      int p=pixel(x+dx(i*12),y+dy(j*8));
      if(blue(p)>100&&blue(p)>green(p)-7&&green(p)>red(p)+33)hits++;
    }
    return hits>=11?total+hits:0;
  }
  Spot approach(Spot foe){
    Spot best=null;
    for(int y=dy(126);y<H-dy(80);y+=5)for(int x=dx(157);x<W-dx(230);x+=5){
      int p=pixel(x,y);
      if(blue(p)<88||green(p)<red(p)+22)continue;
      int cell=openCell(x,y);
      if(cell==0)continue;
      int score=cell*2-Math.abs(x-foe.x)-Math.abs(y-foe.y-dy(38))*3/2;
      if(best==null||score>best.score)best=new Spot(x,y,score);
    }
    if(best!=null)return best;
    return plainCell(foe);
  }
  Spot plainCell(Spot foe){
    Spot best=null;
    for(int y=dy(134);y<H-dy(93);y+=8)for(int x=dx(169);x<W-dx(260);x+=8){
      if(!tile(pixel(x,y)))continue;
      int hits=0;
      for(int i=-4;i<=4;i++)for(int j=-3;j<=3;j++){
        if(Math.abs(i)+Math.abs(j)<=4&&tile(pixel(x+dx(i*11),y+dy(j*8))))hits++;
      }
      if(hits<28)continue;
      int score=hits*3-Math.abs(x-foe.x)-Math.abs(y-foe.y)*3/2;
      if(best==null||score>best.score)best=new Spot(x,y,score);
    }
    return best;
  }
  // The portrait and the title are variable. The two ruled lines at the right
  // of the trial overlay are independent of the art and the length of the name.
  boolean instructions(){
    for(int offset=-14;offset<=14;offset+=2){
      int matches=0;
      for(int u=162;u<=511;u+=15){
        int x=640+dx(u);
        int a=pixel(x,360+dy(offset-221)),b=pixel(x,360+dy(offset+244));
        int c=pixel(x,360+dy(offset-236));
        if(trim(a)&&trim(b)&&red(c)<67&&green(c)>red(c)+21&&blue(c)>red(c)+25)matches++;
      }
      if(matches>=16)return true;
    }
    return false;
  }
  boolean trim(int p){
    return Math.abs(red(p)-143)<22&&Math.abs(green(p)-125)<20&&Math.abs(blue(p)-100)<23;
  }
  // A self-centred attack can offer Confirm even when the whole red area is empty.
  // Ignore blue support fields. Retain attacks with a visible damage forecast.
  boolean emptyArea(){
    int area=0,damage=0;
    for(int y=360-dy(280);y<360+dy(165);y+=2)for(int x=640-dx(308);x<640+dx(308);x+=2){
      int p=pixel(x,y),r=red(p),g=green(p),b=blue(p);
      if(Math.abs(y-360)<dy(162)&&Math.abs(x-640)<dx(221)
          &&r>=106&&r<184&&g>=38&&g<=112&&r>g+43&&Math.abs(g-b)<16)area++;
      if(r>212&&g>=153&&r-g>10&&r-g<72&&g-b>74)damage++;
    }
    return area>3000*ux*uy&&damage<52*ux*uy;
  }
  // Track the actual horizontal list handle. Clearing a trial can send the list
  // back to its beginning, with exactly the same names as before a previous swipe.
  int scrollEnd(){
    int run=0,best=0,right=-1;
    int row=H-dy(17);
    for(int x=dx(36);x<W-dx(36);x++){
      int p=pixel(x,row);
      if(red(p)>=229&&Math.abs(red(p)-green(p))<9&&Math.abs(red(p)-blue(p))<11){
        if(++run>best){best=run;right=x;}
      }else run=0;
    }
    return best>=dx(69)?right:-1;
  }
  static boolean tile(int p){
    return blue(p)>130&&blue(p)>green(p)+25&&green(p)>red(p)+37;
  }
}
