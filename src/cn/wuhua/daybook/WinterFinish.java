package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Compare reversible damage previews after a route ends. One selected
 * attack is submitted; shields/revives are verified by the next live frame. */
final class WinterFinish {
  private final WinterBattle b;
  private final WinterRun w;
  private final Runner r;
  private final String who;
  private final Point normal;
  private final int enemies;
  private final String skill;
  WinterFinish(WinterBattle battle,Point target){
    b=battle;w=b.w;r=b.r;who=b.identity.active();normal=target;
    enemies=Math.max(1,Math.max(remaining(),b.enemies().size()));
    skill=damage();
  }
  // Stance changes, support, follow and guard skills are not finishers.
  private String damage(){
    switch(who){
      case "law":return w.match("skill.law")?"技":"";
      case "C":return w.match("lit.C")||w.match("ult.C2")?"绝":"";
      case "song":return w.match("lit.song")?"绝":"";
      case "pom":return w.match("lit.pom")?"绝":"";
      case "A":
        // The ultimate spends HP. Only consider it with visible HP in reserve.
        int c=r.v.topLeft.pixel(228,56);
        return w.match("ult.A")&&Color.green(c)-Color.red(c)>61?"绝":"";
      default:return "";
    }
  }
  int remaining(){
    // Count hostile queue badges, independently of the camera's field of view.
    int opponents=0;boolean hidden=false;
    for(int slot=0;slot<7;slot++){
      int y=151+slot*82,red=0;
      for(int j=-4;j<=4;j+=2)for(int x=6;x<17;x+=2){
        Point p=r.v.anchored(x,y+j,0,0);
        int c=r.v.pixels[p.y*1280+p.x];
        if(Color.red(c)>Color.green(c)+28&&Color.red(c)>Color.blue(c)+21)red++;
      }
      if(red>=15)opponents++;
      else if(slot==1){
        Point p=r.v.anchored(15,y,0,0);
        int c=r.v.pixels[p.y*1280+p.x];
        hidden=Color.green(c)>Color.red(c)+26&&Color.blue(c)>Color.red(c)+16;
      }
    }
    // A floating Stop button can obscure the third queue badge. When more
    // enemies are queued below it, avoid declaring a premature full clear.
    return Math.min(6,opponents+(opponents>=2&&hidden?1:0));
  }
  private boolean white(int x,int y){
    int c=b.rgb(x,y);
    return Color.red(c)>202&&Color.green(c)>185&&Color.blue(c)>174;
  }
  private boolean cross(int x,int y){
    int rim=0;
    for(int dx:new int[]{-25,-18,-12,12,18,25}){
      int c=b.rgb(x+dx,y);
      if(Color.red(c)>48&&Color.red(c)>Color.green(c)+34&&Color.red(c)>Color.blue(c)+27&&
         Color.green(c)<112)rim++;
    }
    if(rim<5)return false;
    for(int a:new int[]{-1,1})for(int d:new int[]{-1,1}){
      int hits=0;
      for(int i=4;i<=8;i++)if(white(x+i*a,y+i*d)||white(x+i*a,y+(i-1)*d))hits++;
      if(hits<3)return false;
    }
    return !white(x-9,y)&&!white(x+9,y);
  }
  int kills(){
    if(!w.match("confirm"))return 0;
    b.axes();
    List<Point> marks=new ArrayList<>();
    for(int y=12;y<616;y++)for(int x=143;x<1120;x++){
      if(!white(x,y)||!cross(x,y))continue;
      boolean seen=false;
      for(Point p:marks)if(Math.abs(p.x-x)<26&&Math.abs(p.y-y)<20)seen=true;
      if(!seen)marks.add(new Point(x,y));
      x+=10;
    }
    return marks.size();
  }
  private boolean same(){return who.equals(b.identity.active());}
  private int preview()throws Exception{
    w.await("补刀预览",9,()->w.won()||w.match("confirm")&&same());
    if(w.won())return enemies;
    r.sleep(260);r.shot();
    if(!w.match("confirm")||!same())throw new Exception("补刀预览变化，已暂停");
    int n=kills();
    r.sleep(190);r.shot();
    if(!w.match("confirm")||!same())throw new Exception("未确认当前行动人");
    return Math.min(n,kills());
  }
  private void cancel()throws Exception{
    if(!same()||!w.match("undoPreview")||(!w.match("confirm")&&!w.match("target")))
      throw new Exception("未确认取消预览按钮，保留当前选择");
    for(int tries=0;;tries++){
      try{w.press(1003,639,1280,720);break;}
      catch(FrameGuard.NotSent busy){
        if(tries>=3)throw busy;
        r.sleep(260);r.shot();
        if(!same()||!w.match("undoPreview")||(!w.match("confirm")&&!w.match("target")))throw busy;
      }
    }
    w.await("返回当前行动人",9,()->same()&&w.match("wait")&&b.finishPose());
  }
  private void basic()throws Exception{
    Point p=b.cleanupTarget();
    if(!same()||p==null||Math.abs(normal.x-p.x)>7||Math.abs(normal.y-p.y)>7)
      throw new Exception("补刀目标已变化，未确认攻击");
    b.action("普",p.x,p.y);
  }
  private boolean ability()throws Exception{
    if(!same()||!w.match("wait")||!skill.equals(damage()))return false;
    b.action(skill,0,0);
    w.await("技能目标或预览",8,()->same()&&(w.match("confirm")||w.match("target")));
    if(w.match("confirm"))return true;
    for(int attempt=0;attempt<6;attempt++){
      if(!same()||!w.match("target"))throw new Exception("技能选取页变化，未点击");
      List<Point> foes=b.enemies();
      Point point=null;
      if(who.equals("pom")){
        if(!foes.isEmpty())point=b.bestCell(foes,3,1,5);
        if(point!=null&&b.density(point,foes,3)==0)point=null;
      }else if(who.equals("C")||who.equals("song")){
        point=b.target(foes,2,true);
      }
      if(point!=null)try{
        b.action("选",point.x,point.y);
        return true;
      }catch(FrameGuard.NotSent busy){
        r.progress("补刀选取未发出，重新核对技能和目标");
      }
      r.sleep(270);r.shot();
    }
    cancel();return false;
  }
  static boolean compareSkill(int basic,int living,boolean ready){
    return ready&&living>0&&basic<living;
  }
  static boolean preferSkill(int basic,int special){return special>basic;}
  boolean available(){return !skill.isEmpty()&&same()&&w.match("wait")&&b.finishPose();}
  boolean skillOnly()throws Exception{
    if(!available()||!ability())throw new Exception("无法核对补刀技能与目标，未确认");
    int count=preview();
    if(w.won())return true;
    if(count<1||count<enemies){
      cancel();
      return false;
    }
    if(!same()||!w.match("confirm"))throw new Exception("补刀预览变化，未确认");
    r.log("冬谷补刀 · 技能可覆盖全部可核对残敌 · 预览击败 "+count);
    b.action("确认",0,0);return true;
  }
  void execute()throws Exception{
    r.progress(b.identity.roles.optString(who)+" · 核对残敌和击败预览");
    basic();
    int base=preview();
    if(w.won())return;
    String selected="常击";
    int predicted=base;
    if(compareSkill(base,enemies,!skill.isEmpty())){
      cancel();
      if(ability()){
        int alternative=preview();
        if(w.won())return;
        if(preferSkill(base,alternative)){
          selected=skill.equals("技")?"职业技能":"绝技";
          predicted=alternative;
        }else{
          cancel();basic();predicted=preview();
        }
      }else{basic();predicted=preview();}
    }
    if(w.won())return;
    if(!same()||!w.match("confirm"))throw new Exception("补刀确认前画面不符");
    r.log("冬谷补刀 · "+selected+" · 预览击败 "+predicted+"，场上目标约 "+Math.max(predicted,enemies)+"，等待实际结算");
    b.action("确认",0,0);
  }
}