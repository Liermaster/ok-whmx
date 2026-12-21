package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

/** The 3-D map may fill the display while HUD controls are fitted to the short edge. */
final class CompanyDoors {
  static final String[] NAMES = {"办公室", "工作间", "博览厅", "茶室"};
  private static final String[] TITLES={"officeRoomTitle","workshopRoomTitle","hallRoomTitle","teaRoomMark"};
  private static final Rect HEADER=new Rect(0,0,320,100);

  static Point title(Runner r,int room)throws Exception{
    Vision v=r.v;
    String key=TITLES[room];
    Point p=r.tpl(key);
    if(p==null && room==0)p=r.tpl("officeRoomLight");
    if(p!=null)return p;
    float ux=v.unitX(),uy=v.unitY();
    if(ux<.985f || uy<.985f){
      p=v.scaledMatch(key,HEADER,1/uy,1/ux);
      if(p!=null)return p;
      p=v.match(key,HEADER);
      if(p!=null)return p;
    }
    p=v.text(NAMES[room],HEADER,true);
    return p!=null?p:r.txt(NAMES[room],new Rect(62,5,237,65));
  }

  static Point back(Runner r)throws Exception{
    Vision v=r.v;
    Rect area=new Rect(0,0,194,102);
    Point arrow=v.match("readEventBack",area);
    if(arrow!=null)return arrow;
    if(v.unitY()<.985f){
      arrow=v.scaledMatch("readEventBack",area,1/v.unitY(),1);
      if(arrow!=null)return arrow;
      throw new Exception("房间返回箭头未读清，未点击屏幕边缘");
    }
    return r.pageBack();
  }

  // Room entry is non-consuming. Retry only a sign seen on the current overview.
  static void open(Runner r,int room,Runner.ScreenButton destination)throws Exception{
    String name=NAMES[room];
    final boolean[] located={false};
    try {
      r.openPage(name,()->{
        if(!r.companyOverview())return null;
        Point p=sign(r.v,room);
        if(p==null && room==3)
          p=r.first(new Rect(668,137,1280,671),"@chashi_rukou","=茶室");
        if(p!=null)located[0]=true;
        return p;
      },destination,20000);
    } catch(Runner.PageTimeout e) {
      throw new Exception(located[0] ? name+"门牌已识别，未确认进入房间" :
          "派遣公司未读到"+name+"门牌 · "+r.v.viewW+"×"+r.v.viewH,e);
    }
  }

  private static final int[][] SIGNS = {
    {492,187,-42,53}, {350,373,-51,45}, {910,236,-57,57}, {1036,468,-53,50}
  };
  private static final String[] PRINTS = {"doorPrint1","pawOffice","pawWorkshop","doorPrint0","doorPrint2"};
  final Point[] entry = new Point[SIGNS.length];
  private final float[] scaleX = new float[4], scaleY = new float[4];
  private final boolean[] searched = new boolean[4];
  private boolean scanned;
  int marked = -1, seen, clear;
  boolean allClear;
  TargetLocator.State pawState(){
    return marked>=0?TargetLocator.State.PRESENT:
        allClear?TargetLocator.State.ABSENT:TargetLocator.State.UNKNOWN;
  }

  private static CompanyDoors frame(Vision v) {
    if (v.doors == null) v.doors = new CompanyDoors();
    return v.doors;
  }

  static Point sign(Vision v, int i) throws Exception {
    CompanyDoors doors=frame(v);
    if (doors.searched[i]) return doors.entry[i];
    doors.searched[i]=true;
    int[] s=SIGNS[i];
    // Use the measured mat only as a scale candidate. The text on the
    // sign has to match even if the game used the full-surface camera.
    float fit=Math.min(1.48f,1/Math.min(v.unitX(),v.unitY()));
    if(doors.zoom>0 && doors.locate(v,i,doors.zoom))return doors.entry[i];
    if(v.sceneZoom!=doors.zoom && doors.locate(v,i,v.sceneZoom))return doors.entry[i];
    if(v.sceneZoom>1 && doors.zoom!=1 && doors.locate(v,i,1))return doors.entry[i];
    int steps=Math.max(1,Math.round((fit-1)/.038f));
    for(int k=steps;k>0 && fit>1;k--){
      float z=1+(fit-1)*k/steps;
      if(z!=doors.zoom && doors.locate(v,i,z))return doors.entry[i];
    }
    // A window capture can omit the mat. Search the camera scale separately
    // from the HUD and reuse the first verified scale only within this frame.
    for(float z:RECOVERY) {
      if((z>1.04f && z<fit) || Math.abs(doors.zoom-z)<.017f) continue;
      if(doors.locate(v,i,z))return doors.entry[i];
    }
    doors.scaleX[i]=doors.scaleY[i]=1;
    return doors.entry[i]=v.match("doorTitle"+i,new Rect(s[0]-90,s[1]-86,s[0]+90,s[1]+86));
  }

  private static final float[] RECOVERY={1.11f,1.23f,1.34f,1.45f,.91f,1.055f,1.17f,1.29f,1.395f};
  private float zoom;

  private boolean locate(Vision v,int i,float z)throws Exception{
    float sx=v.unitX()*z, sy=v.unitY()*z;
    int x=640+Math.round((SIGNS[i][0]-640)*sx), y=360+Math.round((SIGNS[i][1]-360)*sy);
    Point p=v.scaledMatch("doorTitle"+i,new Rect(x-71,y-69,x+71,y+69),sx,sy);
    if(p==null)return false;
    scaleX[i]=sx;scaleY[i]=sy;
    entry[i]=p;
    zoom=z;
    return true;
  }

  static boolean hasMapSigns(Vision v) throws Exception {
    int n=0;
    for (int i=0;i<SIGNS.length;i++) if(sign(v,i)!=null && ++n==2) return true;
    return false;
  }

  private boolean print(Vision v, int i, float sx, float sy, boolean empty) throws Exception {
    int x=entry[i].x+Math.round(SIGNS[i][2]*sx), y=entry[i].y+Math.round(SIGNS[i][3]*sy);
    int w=Math.round((empty?10:34)*sx)+8,h=Math.round((empty?10:31)*sy)+7;
    Rect area=new Rect(x-w,y-h,x+w,y+h);
    if(empty) return v.scaledMatch("doorClear"+i,area,sx,sy)!=null;
    for(String shape:PRINTS) if(v.scaledMatch(shape,area,sx,sy)!=null)return true;
    return false;
  }

  static CompanyDoors read(Vision v) throws Exception {
    CompanyDoors doors=frame(v);
    if (doors.scanned) return doors;
    for (int i=0;i<SIGNS.length;i++) {
      if (sign(v,i)==null) continue;
      doors.seen++;
      float sx=doors.scaleX[i],sy=doors.scaleY[i];
      if (doors.print(v,i,sx,sy,false) ||
          (sx!=1 || sy!=1) && doors.print(v,i,1,1,false)) {
        if(doors.marked<0) doors.marked=i;
      } else if (doors.print(v,i,sx,sy,true)) doors.clear++;
    }
    doors.allClear=doors.clear==SIGNS.length;
    doors.scanned=true;
    return doors;
  }
}
