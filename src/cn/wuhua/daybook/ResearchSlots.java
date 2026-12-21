package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Read all six slots. An unreadable slot is not an occupied portrait. */
final class ResearchSlots {
  enum Slot { OPEN, RESTRICTED, MEMBER, UNKNOWN }
  final ResearchScreen s;
  final Vision v;
  ResearchSlots(ResearchScreen s){this.s=s;v=s.v;}
  boolean member(Point center){
    int texture=0,light=0,level=0;
    for(int y=-125;y<=104;y+=5)for(int x=-48;x<=48;x+=4){
      int i=center.x+Math.round(x*v.unitX()),j=center.y+Math.round(y*v.unitY());
      if(i<0||i>=1280||j<0||j>=718)return false;
      int a=v.pixels[j*1280+i],b=v.pixels[(j+2)*1280+i];
      if(Math.max(Color.green(a),Math.max(Color.red(a),Color.blue(a)))>142)light++;
      if(Math.abs(Color.green(a)-Color.green(b))>23)texture++;
    }
    for(int y=-179;y<=-135;y+=2)for(int x=1;x<=59;x+=2){
      int i=center.x+Math.round(x*v.unitX()),j=center.y+Math.round(y*v.unitY());
      if(!Vision.ALL.contains(i,j))return false;
      int c=v.pixels[j*1280+i];
      if(Math.min(Color.green(c),Math.min(Color.red(c),Color.blue(c)))>182)level++;
    }
    return light>=240&&texture>=67&&level>=28;
  }
  Slot slot(Point center)throws Exception{
    TargetLocator.Hit open=TargetLocator.find(v,s.scaled("prepVacant"),center,22,29,.819);
    TargetLocator.Hit restricted=TargetLocator.find(v,s.scaled("prepRestricted"),center,22,29,.809);
    if(open!=null&&restricted!=null)return Slot.UNKNOWN;
    if(open!=null)return Slot.OPEN;
    if(restricted!=null)return Slot.RESTRICTED;
    return member(center)?Slot.MEMBER:Slot.UNKNOWN;
  }
  private final List<Point> members=new ArrayList<>();
  private int nameY;
  private int light(int y){
    int n=0;
    for(Point p:members)for(int dx=-60;dx<=60;dx+=4){
      int x=p.x+Math.round(dx*v.unitX());
      if(!Vision.ALL.contains(x,y))continue;
      int c=v.pixels[y*1280+x];
      if(Math.min(Color.red(c),Math.min(Color.green(c),Color.blue(c)))>=175)n++;
    }
    return n;
  }
  // The name strip is attached to the card. It can move independently of
  // the screen centre and of the Quick Formation footer on a tablet.
  private int stripCenter(){
    int peak=0,edge=-1;
    Set<Integer> rows=new HashSet<>();
    for(Point p:members){
      int y=p.y+Math.round(126*v.unitY());
      if(!rows.add(y))continue;
      for(int line=y-38;line<=y+38;line++){
        int above=light(line-2),below=light(line+2);
        int rise=light(line)+below-2*above;
        if(rise>peak&&below>=members.size()*22){peak=rise;edge=line;}
      }
    }
    if(peak<members.size()*28)return -1;
    return edge+Math.round(16*v.unitY());
  }
  // Slots and name plates move with the measured board, not the physical screen.
  // A mid-run party must contain exactly the imported prefix, in any combat order.
  List<String> lineup(int expected,String[] team)throws Exception{
    if(read(expected)!=0||members.size()>team.length||members.isEmpty())return null;
    Set<String> wanted=new HashSet<>();
    for(int i=0;i<members.size();i++)if(!wanted.add(RoleLabel.key(team[i])))return null;
    List<String> seen=new ArrayList<>();
    nameY=stripCenter();
    if(nameY<0)return null;
    for(Point p:members){
      int y=nameY;
      String name=RoleLabel.at(v,p.x,y,144,23);
      if(!wanted.contains(name)){
        String second=RoleLabel.at(v,p.x,y,142,29);
        if(!wanted.contains(second))return null;
        for(String candidate:team)if(name.equals(RoleLabel.key(candidate)))return null;
        name=second;
      }
      if(!wanted.remove(name))return null;
      seen.add(name);
    }
    return wanted.isEmpty()?seen:null;
  }
  Point[] evidence(){
    Point[] result=new Point[members.size()];
    for(int i=0;i<result.length;i++){
      Point p=members.get(i);
      result[i]=new Point(p.x,nameY);
    }
    return result;
  }
  int read(int expected)throws Exception{
    members.clear();
    Point quick=s.control("quick");
    if(quick==null)return -1;
    int count=0,locked=0;
    Point ref=s.center("quick");
    for(int i=0;i<6;i++){
      int x=quick.x+Math.round((868-ref.x+(i-5)*153.75f)*v.unitX());
      // Card centres follow the board, not the footer, on a full-height tablet.
      Point p=new Point(x,v.middleY(358));
      Slot state=slot(p);
      if(state==Slot.UNKNOWN&&v.unitY()<.985f){
        p=new Point(x,quick.y+Math.round((358-ref.y)*v.unitY()));
        state=slot(p);
      }
      if(state==Slot.UNKNOWN)return -1;
      if(state==Slot.RESTRICTED)locked++;
      else if(state==Slot.MEMBER){count++;members.add(p);}
    }
    return count==0&&locked==6?-1:Math.max(0,Math.min(expected,6-locked)-count);
  }
}