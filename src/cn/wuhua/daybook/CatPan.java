package cn.wuhua.daybook;

/** Horizontal room search. Compare the background above the floor, away from the HUD and chibis. */
final class CatPan {
  private static final int COLS = 148, ROWS = 10;
  private final int[] before = new int[COLS * ROWS], after = new int[COLS * ROWS];
  private boolean pending,moved,still;
  private int rejected,uncertain,expected;
  private long layout;
  private static final int[] TRACKS={505,126,445,196};
  private final boolean workshop,patrol;
  private int direction, stationary, advances, passes;
  CatPan(boolean workshop, int visit) {
    this(workshop,visit,false);
  }
  CatPan(boolean workshop,int visit,boolean patrol) {
    this.patrol=patrol;
    this.workshop = workshop;
    direction = workshop && visit % 2 == 0 ? -1 : 1;
  }
  private int peekDirection, peeksLeft;
  private boolean peekTried, checkingPeek, retryPeek;

  void noteCover(int x) {
    if (peekTried) return;
    peekTried = true;
    peekDirection = x < 640 ? -1 : 1;
    peeksLeft = 2;
  }

  private static void sample(int[] frame, int[] grid) {
    for (int row = 0; row < ROWS; row++) {
      int at = (104 + row * 29) * 1280 + 48;
      for (int col = 0; col < COLS; col++, at += 8) {
        int p = frame[at], q = frame[at + 3];
        grid[row * COLS + col] = (luma(p) + luma(q)) / 2;
      }
    }
  }

  private static int luma(int p) {
    return ((p >> 16 & 255) + 2 * (p >> 8 & 255) + (p & 255)) / 4;
  }

  enum Motion { MOVED, STILL, UNKNOWN }

  // A cat or a visitor normally moves in only a few columns. Demand an
  // improvement over the unshifted picture across the width of the room.
  private static boolean distributed(int[] a,int[] b,int row,int shift){
    int start=Math.max(0,-shift),end=Math.min(COLS,COLS-shift),support=0;
    for(int part=0;part<5;part++){
      int l=start+(end-start)*part/5,h=start+(end-start)*(part+1)/5;
      int same=0,aligned=0;
      for(int col=l;col<h;col++){
        int i=row*COLS+col;
        same+=Math.min(60,Math.abs(a[i]-b[i]));
        aligned+=Math.min(60,Math.abs(a[i]-b[i+shift]));
      }
      if(same-aligned>=4*(h-l)&&aligned*4<same*3)support++;
    }
    return support>=3;
  }

  static Motion measure(int[] before,int[] after,int direction){
    int[] offsets=new int[ROWS];int calm=0;
    for(int row=0;row<ROWS;row++){
      int offset=row*COLS,bestGain=0,bestShift=0,quiet=0;
      for(int i=offset;i<offset+COLS;i++)if(Math.abs(before[i]-after[i])<12)quiet++;
      if(quiet*4>=COLS*3)calm++;
      for(int shift=-75;shift<=75;shift++){
        if(shift==0)continue;
        int start=Math.max(0,-shift),end=Math.min(COLS,COLS-shift);
        int same=0,aligned=0,n=0;
        for(int col=start;col<end;col+=2){
          int i=offset+col;
          same+=Math.min(60,Math.abs(before[i]-after[i]));
          aligned+=Math.min(60,Math.abs(before[i]-after[i+shift]));
          n++;
        }
        int gain=(same-aligned)/n;
        if(gain>bestGain&&aligned*4<same*3){bestGain=gain;bestShift=shift;}
      }
      if(bestGain>=5&&bestShift*direction<0&&distributed(before,after,row,bestShift))
        offsets[row]=bestShift;
    }
    // Tolerate perspective, but require one coherent direction and displacement
    // in non-adjacent strips. A conflicting animation is not an edge.
    for(int shift:offsets)if(shift!=0){
      int count=0,first=ROWS,last=-1;
      for(int row=0;row<ROWS;row++){
        if(offsets[row]==0||Math.abs(offsets[row]-shift)>Math.max(3,Math.abs(shift)/3))continue;
        count++;first=Math.min(first,row);last=row;
      }
      if(count>=5&&last-first>=4)return Motion.MOVED;
    }
    return calm>=7?Motion.STILL:Motion.UNKNOWN;
  }

  void observe(Vision v){
    if(!pending)return;
    if(v.layoutVersion!=layout){
      pending=false;stationary=advances=uncertain=0;
      checkingPeek=retryPeek=peekTried=false;peeksLeft=0;
      return;
    }
    observe(v.pixels);
  }
  void observe(int[] frame){
    if(!pending)return;
    sample(frame,after);
    Motion motion=measure(before,after,expected);
    moved=motion==Motion.MOVED;still=motion==Motion.STILL;
  }

  String directionLabel() {
    if (checkingPeek) return "共振场域 · 换角度守候";
    return direction > 0 ? "向右搜" : "向左搜";
  }
  boolean complete() { return !patrol && passes >= 2; }
  int circuit() {return 1+passes/2;}

  // A failed drag gets another track promptly. Keep overlapping views on both
  // directions of every pass, including when a cat stays hidden for over a minute.
  int dwell() {
    if(rejected>0||stationary>0||uncertain>0)return 1;
    if(checkingPeek)return 4;
    return passes%2==0?6:8;
  }

  String finishStep() {
    if (!pending) return "";
    pending = false;
    String label = directionLabel();
    if (checkingPeek) {
      checkingPeek = false;
      if (!moved && !retryPeek) { peeksLeft++; retryPeek = true; }
      else retryPeek = false;
      return label + (moved ? " · 镜头已移动" : " · 镜头未移动");
    }
    String result;
    if (moved) {
      stationary=uncertain=0;
      advances++;
      result = label + " · 镜头已移动";
    } else if(still){
      uncertain=0;stationary++;
      result=label+" · 未检测到镜头移动";
    } else {
      stationary=0;uncertain++;
      result=label+" · 背景变化不一致，换位置复查";
    }
    // Retry a missed drag on a different track before reversing at an apparent boundary.
    // A long animated panorama must also eventually be searched in the other direction.
    if(stationary>=2||advances>=9||uncertain>=3){
      if(uncertain<3)passes++;
      else result=label+" · 连续无法判断，反向复查";
      uncertain=0;
      if(patrol)peekTried=false;
      direction = -direction;
      stationary = 0;
      advances = 0;
    }
    return result;
  }

  void drag(Runner runner,String room)throws Exception{
    sample(runner.v.pixels,before);
    layout=runner.v.layoutVersion;
    moved=still=pending=false;
    checkingPeek=peeksLeft>0;
    expected=checkingPeek?(peeksLeft==2?peekDirection:-peekDirection):direction;
    int start=expected>0?(checkingPeek?1050:1090):(checkingPeek?230:190);
    int distance=checkingPeek?(peeksLeft==2?165:315):470;
    int track=(rejected+(checkingPeek?(retryPeek?1:0):stationary+uncertain))%TRACKS.length;
    runner.progress(room+" · "+directionLabel()+(track==0?"":" · 换位置重试"));
    try{
      runner.swipe(start,TRACKS[track],start-expected*distance,TRACKS[track]);
      pending=true;rejected=0;
      if(checkingPeek)peeksLeft--;
    }catch(FrameGuard.SlideBusy|FrameGuard.NotSent busy){
      if(busy instanceof FrameGuard.NotSent){
        runner.watch();
        int index=java.util.Arrays.asList(CompanyDoors.NAMES).indexOf(room);
        if(index<0||CompanyDoors.title(runner,index)==null)throw busy;
      }
      // No gesture was issued. A local animation is not a failed camera move.
      checkingPeek=false;rejected++;
      if(rejected==1)runner.log("抓猫 · "+room+"滑动路径有动画，重读后换高度");
    }
  }
}
