package cn.wuhua.daybook;

import android.graphics.*;
import android.os.SystemClock;

/** Bind a click to the physical frame and the local panel from which it was read. */
final class FrameGuard {
  private final Rect game=new Rect(),panel=new Rect(),crop=new Rect(),window=new Rect();
  private long epoch=-1,time;
  private int display,windowId;
  private boolean captured;
  void remember(Rect whole,Rect task,Rect input){
    game.set(whole);panel.set(task);crop.set(input);
  }
  void capture(DailyService service){
    captured=true;
    epoch=service.frameEpoch;time=service.frameUptime;
    display=service.shotDisplay;windowId=service.shotWindowId;window.set(service.shotWindow);
  }
  boolean same(DailyService svc){
    return epoch==svc.focusEpoch&&epoch==svc.frameEpoch&&display==svc.shotDisplay&&
        windowId==svc.shotWindowId&&window.equals(svc.shotWindow)&&crop.equals(svc.shotCrop);
  }
  static boolean stable(int[] before,int[] after){
    if(before.length!=after.length||before.length==0)return false;
    int changed=0;long sum=0;
    for(int i=0;i<before.length;i++){
      int x=before[i],y=after[i];
      int diff=Math.abs((x>>16&255)-(y>>16&255))+Math.abs((x>>8&255)-(y>>8&255))+Math.abs((x&255)-(y&255));
      if(diff>141)changed++;
      sum+=diff;
    }
    return changed*4<=before.length&&sum<=81L*before.length;
  }
  static boolean samePatch(Vision v,Bitmap current,Rect panel,Point p){
    return samePatch(v,current,panel,p,false);
  }
  private static boolean samePatch(Vision v,Bitmap current,Rect panel,Point p,boolean detail){
    Rect area=ScreenGeometry.visible(new Rect(p.x-28,p.y-18,p.x+29,p.y+19));
    if(area.isEmpty())return false;
    int width=area.width(),height=area.height();
    if(panel.isEmpty()||!new Rect(0,0,current.getWidth(),current.getHeight()).contains(panel)
        ||!area.contains(p.x,p.y))return false;
    Bitmap patch=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
    try{
      // Project the entire viewport before clipping. Rounding the two corners
      // independently causes false movement on high-contrast text and thin icons.
      Canvas c=new Canvas(patch);
      c.translate(-area.left,-area.top);
      c.drawBitmap(current,panel,Vision.ALL,new Paint(Paint.FILTER_BITMAP_FLAG));
      int[] a=new int[width*height],b=new int[a.length];
      v.image.getPixels(a,0,width,area.left,area.top,width,height);
      patch.getPixels(b,0,width,0,0,width,height);
      if(!stable(a,b))return false;
      if(detail){
        // One changed digit can be much smaller than the enclosing control.
        for(int row=0;row<height;row+=8)for(int col=0;col<width;col+=8){
          int changes=0;
          for(int j=row;j<Math.min(height,row+8);j++)for(int i=col;i<Math.min(width,col+8);i++){
            int k=j*width+i;
            if(delta(a[k],b[k])>145)changes++;
          }
          if(changes>=9)return false;
        }
      }
      int cx=p.x-area.left,cy=p.y-area.top;
      // A small overlay can cover the hit point while most of the button stays unchanged.
      // Check the core and four surrounding glyph/edge regions independently.
      for(int[] region:new int[][]{{0,0,7,6},{-16,0,8,9},{16,0,8,9},{0,-12,10,5},{0,12,10,5}}){
        int changed=0,n=0;
        for(int y=Math.max(0,cy+region[1]-region[3]);y<=Math.min(height-1,cy+region[1]+region[3]);y++)
          for(int x=Math.max(0,cx+region[0]-region[2]);x<=Math.min(width-1,cx+region[0]+region[2]);x++){
            int i=y*width+x;
            if(Math.abs(Color.red(a[i])-Color.red(b[i]))+Math.abs(Color.green(a[i])-Color.green(b[i]))
                +Math.abs(Color.blue(a[i])-Color.blue(b[i]))>126)changed++;
            n++;
          }
        if(n>=20 && changed*100>n*(region[2]==7?19:32))return false;
      }
      return true;
    }finally{patch.recycle();}
  }
  // Compare the surrounding label and button outline separately from the hit
  // point. A scrolling list can leave an identical red check under the cursor.
  static boolean neighborhood(Vision v,Bitmap current,Rect panel,Point p){
    int dx=Math.max(44,Math.round(92*v.unitX())),dy=Math.max(29,Math.round(49*v.unitY()));
    Rect box=ScreenGeometry.visible(new Rect(p.x-dx,p.y-dy,p.x+dx+1,p.y+dy+1));
    if(box.isEmpty())return false;
    int w=box.width(),h=box.height();
    Bitmap cut=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
    int[] values=new int[w*h];
    try{
      Canvas canvas=new Canvas(cut);
      canvas.translate(-box.left,-box.top);
      canvas.drawBitmap(current,panel,Vision.ALL,new Paint(Paint.FILTER_BITMAP_FLAG));
      cut.getPixels(values,0,w,0,0,w,h);
    }finally{cut.recycle();}
    int cells=0,busy=0,centerEdges=0,changedEdges=0;
    for(int row=0;row<h;row+=16)for(int col=0;col<w;col+=16){
      int n=0,changed=0;
      for(int j=row;j<Math.min(row+16,h);j+=2)for(int i=col;i<Math.min(col+16,w);i+=2){
        int idx=(j+box.top)*1280+box.left+i,at=j*w+i;
        int a=v.pixels[idx],b=values[at];
        int d=delta(a,b);
        n++;if(d>125)changed++;
        if(i+2<w&&j+2<h&&Math.abs(i+box.left-p.x)<=36&&Math.abs(j+box.top-p.y)<=16){
          int edge=Math.max(delta(a,v.pixels[idx+2]),delta(a,v.pixels[idx+2560]));
          int next=Math.max(delta(b,values[at+2]),delta(b,values[at+2*w]));
          if(Math.max(edge,next)>=180){
            centerEdges++;
            if(d>115&&Math.abs(edge-next)>100)changedEdges++;
          }
        }
      }
      if(n>=28){cells++;if(changed*3>=n)busy++;}
    }
    return busy<=Math.max(3,cells/6)&&(changedEdges<9||changedEdges*4<=centerEdges);
  }
  // A small rigid shift can preserve a control. Require an actual textured
  // match, including the centre; a new digit or a popup cannot qualify.
  static boolean jitter(Vision v,Bitmap current,Rect panel,Point p){
    final int w=99,h=59;
    int left=p.x-w/2,top=p.y-h/2;
    if(left<0||top<0||left+w>1280||top+h>720)return false;
    Bitmap tile=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
    int[] pixels=new int[w*h];
    try{
      Canvas c=new Canvas(tile);c.translate(-left,-top);
      c.drawBitmap(current,panel,Vision.ALL,new Paint(Paint.FILTER_BITMAP_FLAG));
      tile.getPixels(pixels,0,w,0,0,w,h);
    }finally{tile.recycle();}
    int raw=0,features=0;
    for(int y=3;y<h-3;y+=2)for(int x=3;x<w-3;x+=2){
      int i=(y+top)*1280+x+left;
      raw+=delta(v.pixels[i],pixels[y*w+x]);
      if(delta(v.pixels[i],v.pixels[i+1])>96)features++;
    }
    if(features<12||raw<3000)return false;
    for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++){
      if(dx==0&&dy==0)continue;
      int diff=0,damaged=0,center=0;
      for(int y=3;y<h-3&&diff*2<raw;y+=2)for(int x=3;x<w-3;x+=2){
        int d=delta(v.pixels[(y+top)*1280+x+left],pixels[(y+dy)*w+x+dx]);
        diff+=d;
        if(d>110){damaged++;if(Math.abs(x-w/2)<18&&Math.abs(y-h/2)<14)center++;}
      }
      if(diff*2>=raw||diff>28000||damaged>29||center>4)continue;
      boolean clean=true;
      for(int y=h/2-17;y<=h/2+17&&clean;y+=6)for(int x=w/2-28;x<=w/2+28;x+=6){
        int mismatch=0;
        for(int j=0;j<6;j++)for(int i=0;i<6;i++){
          int a=(y+j+top)*1280+x+i+left,b=(y+j+dy)*w+x+i+dx;
          if(delta(v.pixels[a],pixels[b])>130)mismatch++;
        }
        if(mismatch>=6){clean=false;break;}
      }
      if(clean)return true;
    }
    return false;
  }

  private static int delta(int a,int b){
    return Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))
        +Math.abs(Color.blue(a)-Color.blue(b));
  }
  // Reject a page replacement even if a persistent footer is visually unchanged.
  // Local animations in one area do not count as a page replacement.
  static boolean sameScene(Vision v,Bitmap next,Rect panel){
    if(panel.width()<=0||panel.height()<=0||panel.left<0||panel.top<0
        ||panel.right>next.getWidth()||panel.bottom>next.getHeight())return false;
    int affected=0;
    for(int by=0;by<4;by++)for(int bx=0;bx<6;bx++){
      int changed=0;
      for(int j=0;j<5;j++)for(int i=0;i<6;i++){
        int x=(bx*6+i)*1280/36+17,y=(by*5+j)*36+18;
        int xx=panel.left+(int)((x+.5f)*panel.width()/1280f);
        int yy=panel.top+(int)((y+.5f)*panel.height()/720f);
        if(delta(v.pixels[y*1280+x],next.getPixel(xx,yy))>126)changed++;
      }
      if(changed>=13)affected++;
    }
    return affected<9;
  }
  static final class NotSent extends DailyService.ScreenChanged {
    NotSent(){super("按钮或页面仍在变化，未发出点击");}
  }
  private void cancelLocal(boolean strict)throws DailyService.ScreenChanged{
    // The source window is unchanged. An old frame or an unsettled control
    // is a pre-dispatch cancellation, not evidence that the user switched apps.
    throw new NotSent();
  }
  private void reject(boolean strict)throws Exception{
    if(strict)throw new TouchCheck.Failure("提交前画面或布局变化，未点击，请重新核对");
    throw new DailyService.ScreenChanged();
  }
  boolean mapped(Vision v){
    return v.left==crop.left+panel.left&&v.top==crop.top+panel.top
        &&v.viewW==panel.width()&&v.viewH==panel.height()&&game.contains(panel);
  }
  boolean trackedFrame(Runner r,Point p){
    return p!=null&&Vision.ALL.contains(p.x,p.y)&&
        (captured?time==r.svc.frameUptime&&same(r.svc)&&mapped(r.v):!r.svc.active);
  }
  boolean tracking(Runner r,Point p){
    if(!trackedFrame(r,p))return false;
    long age=SystemClock.uptimeMillis()-time;
    return !captured||CatTrack.current(age,CatTrack.MOVING);
  }
  // A local animation is recoverable only before dispatch. It must never
  // swallow a window change, a lost gesture receipt, or a user stop.
  static final class SlideBusy extends Exception {
    SlideBusy(){super("滑动路径仍在变化，未发送手势");}
  }
  void verifySlide(Runner r,Point from,Point to)throws Exception{
    review(r,from,false,true,true,r.listReview,new Point((from.x+to.x)/2,(from.y+to.y)/2),to);
  }
  void verify(Runner r,Point at,boolean strict,boolean fresh,Point... evidence)throws Exception{
    review(r,at,strict,fresh,false,false,evidence);
  }
  void reviewNavigation(Runner r,Point at)throws Exception{
    review(r,at,false,false,false,true);
  }
  private void review(Runner r,Point at,boolean strict,boolean fresh,boolean slide,boolean relaxed,Point... evidence)throws Exception{
    if(!captured){
      if(r.svc.active)reject(strict);
      return; // offline replays replace captureFrame and the touch transport
    }
    DailyService svc=r.svc;
    svc.check(r.token);
    if(!same(svc)){reject(strict);return;}
    if(!mapped(r.v)){cancelLocal(strict);return;}
    // Also review fast navigation. Fresh recognition can still be mid-animation.
    // Submissions must survive two distinct observations after recognition.
    long previous=time;
    int required=strict||fresh?2:1,clean=0;
    int limit=slide||strict||fresh?4:relaxed?3:required;
    for(int i=0;i<limit;i++){
      Bitmap next=r.reviewFrame();
      try{
        svc.check(r.token);
        if(!same(svc)){reject(strict);return;}
        if(!mapped(r.v)){cancelLocal(strict);return;}
        if(svc.frameUptime<=previous){
          if(i+1==limit){cancelLocal(strict);return;}
          clean=0;continue;
        }
        previous=svc.frameUptime;
        Rect whole=Vision.viewport(next);
        if(!game.equals(whole)){cancelLocal(strict);return;}
        Rect task=whole;
        if(r.stockViewport!=null)task=r.stockViewport.locate(next,whole);
        if(r.researchViewport!=null)task=r.researchViewport.locate(next,task);
        if(!panel.equals(task)){cancelLocal(strict);return;}
        if(!sameScene(r.v,next,panel)){
          if(relaxed&&!slide&&i==0){clean=0;required=2;continue;}
          cancelLocal(strict);return;
        }
        boolean steady=at==null||samePatch(r.v,next,panel,at);
        // A list scroll is not a button press. A character moving just outside
        // its path cannot change the three actual touch samples. For a plain
        // navigation button retain a second centre check when its border animates.
        if(steady&&at!=null&&!(slide&&relaxed)&&!neighborhood(r.v,next,panel,at)){
          if(relaxed)required=2;
          else steady=false;
        }
        if(!steady&&at!=null&&!slide)steady=jitter(r.v,next,panel,at);
        for(Point q:evidence)if(q==null||!samePatch(r.v,next,panel,q,strict)
            &&(!strict||!jitter(r.v,next,panel,q)))steady=false;
        if(!steady){
          if(!slide)required=2;
          clean=0;continue;
        }
        if(++clean>=required)return;
      }finally{next.recycle();}
    }
    if(!slide)throw new NotSent();
    throw new SlideBusy();
  }
}
