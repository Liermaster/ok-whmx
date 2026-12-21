package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

final class OfficeMachine {
  private static final Rect KIOSK = new Rect(0, 235, 1280, 345);
  private static final Rect NOTICE = new Rect(484, 249, 1088, 520);
  private static final Rect COUNT = new Rect(849, 548, 1058, 579);
  private static final Rect BUTTON = new Rect(810, 314, 1063, 465);
  private static final String SPENT = "跳过 · 今日易物机次数已用完";
  private final Runner r;
  private final Vision v;

  OfficeMachine(Runner runner) {
    r = runner;
    v = runner.v;
  }

  private Point office() throws Exception {
    return CompanyDoors.title(r,0);
  }

  private float zoom=1f;
  private Point kiosk() throws Exception {
    // The 3-D cabinet can be zoomed even when the sign and currency HUD are 1:1.
    zoom=1f;
    Point face=v.matchLayout("machineKioskFace",KIOSK);
    if(face==null)face=v.matchLayout("resonanceKiosk",KIOSK);
    if(face!=null)return face;
    for(float z:new float[]{v.sceneZoom,1.11f,1.23f,1.34f,.92f,1.05f,1.17f,1.29f,1.40f,1.46f}){
      if(z==1f)continue;
      Rect area=new Rect(0,178,1280,360);
      face=v.scaledMatch("machineKioskFace",area,v.unitX()*z,v.unitY()*z);
      if(face!=null){zoom=z;return face;}
    }
    return null;
  }

  private static boolean blue(int c) {
    int red=c>>16&255,green=c>>8&255,b=c&255;
    return b>115 && b-red>75 && b-green>20 && green-red>48;
  }
  private static boolean pale(int c) {
    return (c>>16&255)>151 && (c>>8&255)>158 && (c&255)>142;
  }

  // 可升级 is a circular blue badge containing an arrow and a horizontal bar.
  // It can cover the shelf. It never authorizes a tap or proves a purchase.
  private boolean upgrade(Point face) {
    float sx=v.unitX(), sy=v.unitY();
    int x=face.x-Math.round(6*sx);
    int y=face.y-Math.round((192+319*(zoom-1))*sy);
    for(int cy=Math.max(19,y-23);cy<=Math.min(180,y+23);cy++)
      for(int cx=Math.max(21,x-15);cx<=Math.min(1258,x+15);cx++){
        int center=1280*cy+cx;
        if(!pale(v.pixels[center-Math.round(5*sy)*1280]))continue;
        int edge=0,tip=0,line=0;
        for(int sign=-1;sign<=1;sign+=2){
          for(int dy=-8;dy<=10;dy+=3)
            if(blue(v.pixels[center+Math.round(dy*sy)*1280+sign*Math.round(13*sx)]))edge++;
          for(int dx=1;dx<7;dx+=2){
            int off=sign*Math.round(dx*sx);
            if(pale(v.pixels[center+off-Math.round(4*sy)*1280]))tip++;
            int bar=v.pixels[center+off+Math.round(8*sy)*1280];
            if((bar>>16&255)>102 && (bar>>8&255)>163 && (bar&255)>162)line++;
          }
        }
        if(edge>=10 && tip>=5 && line>=5 && blue(v.pixels[center-Math.round(13*sy)*1280]))return true;
      }
    return false;
  }

  // When the camera is parked on the right, the central monitor has moved
  // to the left. Require its label before panning; never guess a cabinet tap.
  private boolean rightView()throws Exception{
    Point monitor=v.text("博行总控",new Rect(10,0,620,160),false);
    return monitor!=null && monitor.x<492;
  }

  private Point purchaseBadge(Point face) throws Exception {
    // The kiosk position has already been measured in this frame.
    // Only scale the offset, never project the absolute point a second time.
    return v.match("yiwujigoumai",v.anchored(
        new Rect(face.x - 89, face.y - 242, face.x + 78, face.y - 138),face.x,face.y));
  }

  private Point labelledBadge() throws Exception {
    Point mark=v.match("yiwujigoumai",new Rect(0,20,1280,166));
    if(mark==null)return null;
    Rect area=v.anchored(new Rect(mark.x-134,mark.y+54,mark.x+132,mark.y+155),mark.x,mark.y);
    area.intersect(Vision.ALL);
    return v.text("博行易物机",area,false)!=null ? mark : null;
  }

  // The shelf behind the badge must actually be visible. A visitor or a loading
  // frame can hide the gift without using the daily purchase.
  private boolean bareShelf(Point face) throws Exception {
    if(zoom!=1f){
      float sx=v.unitX()*zoom,sy=v.unitY()*zoom;
      int y=face.y-Math.round(195*sy);
      Rect bay=new Rect(face.x-64,y-50,face.x+58,y+50);
      return v.scaledMatch("machineShelfDefault",bay,sx,sy)!=null ||
          v.scaledMatch("machineShelfShift",bay,sx,sy)!=null;
    }
    Rect area = new Rect(face.x - 46, face.y - 231, face.x + 37, face.y - 159);
    area=v.anchored(area,face.x,face.y);
    return v.match("machineShelfDefault", area) != null || v.match("machineShelfShift", area) != null;
  }

  // Only the kiosk body can open the non-consuming information panel.
  // Require a matching machine label in the same frame if its badge is unclear.
  private boolean labelledKiosk(Point face)throws Exception {
    int w=Math.round(152*v.unitX()), h=Math.round(156*v.unitY()*zoom);
    Rect region=new Rect(face.x-w,face.y-h,face.x+w,face.y-Math.round(45*v.unitY()));
    if(!region.intersect(Vision.ALL))return false;
    Point name=v.text("博行易物机",region,false);
    return name!=null && Math.abs(name.x-face.x)<94*v.unitX();
  }

  private boolean exhaustedNotice() throws Exception {
    return r.first(NOTICE, "次数已用尽", "次数已用完", "明日再来") != null;
  }

  private int remaining() throws Exception {
    int count = r.number(v.anchored(COUNT,640,360));
    if (count >= 0) return count;
    return r.has("machineRemainingOne") ? 1 : -1;
  }

  private Point coin() throws Exception {
    Rect area=v.anchored(BUTTON,640,360);
    Point hit = v.match("dianjitoubi", area);
    if (hit == null) hit = v.text("点击投币", area,false);
    if (hit == null) return null;
    // The template spans both the teal coin slot and the caption. Only
    // the disc is actionable. Measure the disc in this same captured frame.
    int minX=1280,maxX=-1,minY=720,maxY=-1;
    int left=Math.max(area.left,hit.x-Math.round(130*v.unitX()));
    int right=Math.min(area.right,hit.x+Math.round(12*v.unitX()));
    int above=Math.max(area.top,hit.y-Math.round(57*v.unitY()));
    int below=Math.min(area.bottom,hit.y+Math.round(53*v.unitY()));
    int total=0;
    for(int y=above;y<below;y++){
      int lo=1280,hi=-1,n=0;
      for(int x=left;x<right;x++){
        int z=v.pixels[y*1280+x],red=z>>16&255,green=z>>8&255,blue=z&255;
        if(green>=81 && green-red>29 && blue-red>19){
          lo=Math.min(x,lo);hi=x;n++;
        }
      }
      if(n<28*v.unitX() || hi-lo>94*v.unitX())continue;
      total+=n;minX=Math.min(minX,lo);maxX=Math.max(maxX,hi);
      minY=Math.min(minY,y);maxY=Math.max(maxY,y);
    }
    int w=maxX-minX,h=maxY-minY;
    if(w<48*v.unitX()||w>98*v.unitX()||h<42*v.unitY()||h>97*v.unitY()
        ||total<w*h*.34)return null;
    Point center=new Point((minX+maxX)/2,(minY+maxY)/2);
    return center.x<hit.x && area.contains(center.x,center.y)?center:null;
  }

  String run() throws Exception {
    r.watch();
    if (r.machinePanel() == null && office() == null) {
      r.company();
      CompanyDoors.open(r,0,this::office);
    }
    r.progress("检查易物机可购买标记和今日余次");
    int clear = 0, zeroFrames = 0, badgeTaps = 0, lastTap = -8;
    Point previousFace = null, previousSlot=null, previousBadge=null;
    long slotEpoch=-1;
    boolean submitted = false, panelSeen = false, inspectOnly = false;
    int unclear=0;
    int positive = 0, previousCount=-1, upgradeFrames=0, pans=0, sideFrames=0;
    for (int frame = 0; frame < 28; frame++) {
      r.watch();
      if (submitted && r.rewardVisible()) {
        r.dismissReward();
        return "已投币并结算";
      }
      if (r.machinePanel() != null) {
        sideFrames=upgradeFrames=unclear=0;
        clear = 0;
        panelSeen = true;
        if (exhaustedNotice()) return SPENT;
        int count = remaining();
        if (count == 0) {
          zeroFrames++;
          if (!submitted && zeroFrames>=2) return SPENT;
          // The balance can update before the reward animation is visible.
          if (submitted && zeroFrames>=6) break;
        } else zeroFrames = 0;
        positive = count > 0 ? (count==previousCount ? positive+1 : 1) : 0;
        previousCount=count;
        if(!submitted && count>0){
          if(inspectOnly && positive>=2)throw new Exception("易物机剩余 "+count+" 次，未核实购买标记，未投币");
          Point button=inspectOnly?null:coin();
          if(positive>=2 && button!=null && previousSlot!=null && slotEpoch==r.svc.focusEpoch
              && Math.abs(previousSlot.x-button.x)<=5 && Math.abs(previousSlot.y-button.y)<=5){
            submitted=true;
            r.submit(button);
            r.log("易物机 · 已核对投币孔和余次，等待结算");
            r.progress("等待易物机结算");
          }
          previousSlot=button;slotEpoch=r.svc.focusEpoch;
        }else previousSlot=null;
      } else if(submitted){
        // Do not interpret a disappearing panel as authorization to navigate again.
        previousSlot=null;
      } else if (r.has("machineInfoTitle") && r.has("machineInfoConfirm")) {
        sideFrames=upgradeFrames=unclear=positive=0;
        previousSlot=null;
        clear = 0;
        if (frame - lastTap >= 6) {
          r.navigate(r.tpl("machineInfoConfirm"));
          lastTap = frame;
        }
      } else {
        zeroFrames = 0;
        positive=0;
        boolean inside=office()!=null;
        Point face = inside ? kiosk() : null;
        Point badge = face == null ? null : purchaseBadge(face);
        if (badge==null && inside) badge=labelledBadge();
        boolean stableBadge=ScreenGeometry.close(badge,previousBadge,7);
      previousBadge=badge;
      boolean looking=!inspectOnly&&!submitted&&!panelSeen&&badgeTaps==0 && inside && badge==null;
        boolean upgradeOnly=looking && face!=null && upgrade(face);
        boolean same=face!=null && previousFace!=null && Math.abs(face.x-previousFace.x)<=7
            && Math.abs(face.y-previousFace.y)<=7;
        if(!looking||!same||upgradeOnly)unclear=0;
        if(!upgradeOnly)upgradeFrames=0;
        if(looking && face==null && pans<2 && rightView()){
          if(++sideFrames>=2){
            r.progress("易物机在视野左侧，调回办公室镜头");
            r.listDrag(()->office()!=null&&rightView(),v.middleX(442),v.middleY(187),v.middleX(816),v.middleY(187),520);
            pans++;
            sideFrames=0;
            r.sleep(620);
            continue;
          }
        } else sideFrames=0;
        if(upgradeOnly){
          clear=0;
          if(!same)upgradeFrames=0;
          if(++upgradeFrames>=3)return "跳过 · 易物机仅显示可升级，未见可购买标记，未投币";
        } else if (face != null && badge == null && bareShelf(face)) {
          unclear=0;
          if (!same) clear = 0;
          clear++;
          if (!submitted && clear >= 3) return SPENT;
          if (submitted && clear >= 6) break;
        } else {
          clear = 0;
          if(looking && same && ++unclear>=4 && frame<20 && labelledKiosk(face)){
            // Keep this path read-only even if a subsequent frame displays a coin button.
            inspectOnly=true;
            lastTap=frame;
            r.navigate(face);
            r.log("易物机 · 购买标记不清，只打开机身核对余次");
          } else if (!inspectOnly && !submitted && stableBadge && badge != null && badgeTaps < 3 && frame - lastTap >= 6) {
            // Both the badge and the machine screen open the non-consuming panel.
            // Use the body only if the same kiosk and badge are still present.
            Point target=badgeTaps==1 && face!=null ? face : badge;
            r.navigate(target);
            r.log("易物机 · 已点"+(target==face?"机身":"可购买标记")+"，等待面板");
            lastTap = frame;
            badgeTaps++;
          }
        }
        previousFace = face;
      }
      r.sleep(350);
    }
    throw new Exception(submitted ? "投币已提交，未确认结算" :
        panelSeen ? "未能确认易物机剩余次数或投币按钮" :
        inspectOnly ? "易物机仅核对余次，未读到面板，未投币" :
        badgeTaps>0 ? "未能确认易物机面板已打开，未投币" : "未能确认易物机购买标记，未投币");
  }
}
