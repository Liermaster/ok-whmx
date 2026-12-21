package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.List;

/** Screen-space candidates are generated only on tiles already confirmed by the HUD.
 * The diamond board uses 65/48 half-steps; inverse projection gives its two axes. */
final class WinterGeometry {
  static int axis(int x,int y,int sign){
    return Math.round((x/65f+sign*y/48f)/2);
  }
  static boolean stoneHit(Point origin,Point aim,Point enemy){
    int u=axis(aim.x-origin.x,aim.y-origin.y,1),v=axis(aim.x-origin.x,aim.y-origin.y,-1);
    int a=axis(enemy.x-origin.x,enemy.y-origin.y,1),b=axis(enemy.x-origin.x,enemy.y-origin.y,-1);
    if(Math.abs(u)==Math.abs(v))return false;
    int along=Math.abs(u)>Math.abs(v)?a*Integer.signum(u):b*Integer.signum(v);
    int across=Math.abs(u)>Math.abs(v)?b:a;
    return along>=1&&along<=3&&Math.abs(across)<=2;
  }
  static int hits(Point start,Point aim,List<Point> foes,boolean stone,int radius){
    int n=0;
    for(Point foe:foes){
      if(stone?stoneHit(start,aim,foe):WinterBattle.dist(aim,foe)<=radius)n++;
    }
    return n;
  }
  static int afterMove(Point cell,List<Point> foes,boolean stone,int range){
    if(!stone)return hits(cell,cell,foes,false,range);
    int n=0;
    for(Point foe:foes)n=Math.max(n,hits(cell,foe,foes,true,range));
    return n;
  }
}