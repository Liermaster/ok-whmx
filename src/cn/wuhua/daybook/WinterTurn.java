package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import java.util.regex.*;

/** Evidence for releasing the last action. Animation or a moving camera alone
 * cannot make an old target actionable again. */
final class WinterTurn {
  private static final Pattern ROUND=Pattern.compile("^(\\d{1,2})/15轮?$");
  final String actor;
  final int round,foes,fill,queue;
  private List<Point> locations;
  private long geometry;
  private boolean aligned(WinterTurn prior){
    if(geometry!=prior.geometry)return false;
    if(locations==null||prior.locations==null)return true;
    // Equal empty gauge observations are stable only. They never prove a new turn.
    if(locations.isEmpty())return prior.locations.isEmpty();
    for(Point p:locations){
      boolean found=false;
      for(Point q:prior.locations)if(ScreenGeometry.close(p,q,9)){found=true;break;}
      if(!found)return false;
    }
    return true;
  }
  WinterTurn(String a,int n,int count,int hp,int q){actor=a;round=n;foes=count;fill=hp;queue=q;}
  static WinterTurn read(WinterBattle b)throws Exception{
    Vision v=b.r.v;
    int n=0;
    String tag=RoleLabel.line(v,v.anchored(new Rect(3,686,84,719),0,720))
        .replace(" ","").replace('／','/');
    Matcher m=ROUND.matcher(tag);
    if(m.matches())n=Integer.parseInt(m.group(1));
    if(n>15)n=0;
    int hp=0;
    List<Point> units=b.enemies();
    for(Point u:units){
      for(int x=u.x-30;x<u.x+30;x++)if(WinterBattle.red(b.rgb(x,u.y-94)))hp++;
    }
    WinterTurn result=new WinterTurn(b.identity.active(),n,units.size(),hp,badges(v));
    result.locations=units;result.geometry=v.layoutVersion;
    return result;
  }
  static int badges(Vision v){
    int queue=0;
    for(int i=0;i<7;i++){
      int red=0;
      for(int dy=-4;dy<=4;dy+=2)for(int x=6;x<17;x+=2){
        int c=v.topLeft.pixel(x,151+i*82+dy);
        if(Color.red(c)>Color.green(c)+28&&Color.red(c)>Color.blue(c)+21)red++;
      }
      if(red>=15)queue|=1<<i;
    }
    return queue;
  }
  boolean agrees(WinterTurn other){
    return !actor.isEmpty()&&actor.equals(other.actor)&&round==other.round&&queue==other.queue
        &&foes==other.foes&&aligned(other)&&Math.abs(fill-other.fill)<=Math.max(4,foes*2);
  }
  boolean advancedFrom(WinterTurn old){
    if(old==null)return true;
    if(actor.isEmpty())return false;
    if(round>0&&old.round>0&&round<old.round)return false;
    if(!actor.equals(old.actor)||round>0&&old.round>0&&round==old.round+1)return true;
    // A repeat action may be granted to the same character. Require a changed
    // queue with a stable wait panel, a casualty or a clear loss of HP.
    boolean nextQueue=queue!=0&&old.queue!=0&&Integer.bitCount(queue^old.queue)>=2;
    // Losing a bar outside the viewport is not proof of a kill. On the same
    // turn require stable positions plus independent HP or queue evidence.
    if(foes<1||!aligned(old))return false;
    return foes==old.foes&&old.fill-fill>=Math.max(8,foes*3)||nextQueue;
  }
  static int pursuitCost(int mask){
    // More imminent opposing badges make a setup move less attractive.
    int first=mask&7;
    return 2*Integer.bitCount(first)+((first&1)==0?0:2);
  }
}