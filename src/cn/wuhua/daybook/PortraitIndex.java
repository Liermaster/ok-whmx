package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Read the named square portraits in 器者调整. Drag only the list, never a slot or a team button. */
final class PortraitIndex {
  final Runner r;
  final String target;
  final Set<String> confirmed=new HashSet<>();
  PortraitIndex(Runner r,String target){this.r=r;this.target=target;}

  private int strip(TrialScreen s,int x,int y,boolean light){
    int count=0;
    for(int d=-32;d<=32;d+=4){
      int c=s.color(x+d,y);
      if(light?Math.min(Color.red(c),Math.min(Color.green(c),Color.blue(c)))>135
               :Math.max(Color.red(c),Math.max(Color.green(c),Color.blue(c)))<98)count++;
    }
    return count;
  }

  // Each card ends with a black nameplate, then a pale gutter. A drag can end between rows.
  List<Integer> rows(TrialScreen s){
    List<Integer> out=new ArrayList<>();
    for(int y=296;y<=496;y++){
      int votes=0;
      for(int col=0;col<5;col++){
        int x=578+94*col;
        if(strip(s,x,y+10,true)<13||strip(s,x,y+12,true)<13)continue;
        if(Math.max(strip(s,x,y-6,false),strip(s,x,y-7,false))<13)continue;
        if(Math.max(strip(s,x,y+6,false),strip(s,x,y+7,false))>=14)votes++;
      }
      if(votes>=2||votes>0&&strip(s,578,y+10,true)>14&&strip(s,578,y+6,false)>=14){
        out.add(y);y+=90;
      }
    }
    return out;
  }

  Map<String,byte[]> read(TrialFaces f)throws Exception{
    Map<String,byte[]> entries=new LinkedHashMap<>();
    for(int y:rows(f.s))for(int i=0;i<5;i++){
      int x=578+94*i;
      if(strip(f.s,x,y-6,false)<10&&strip(f.s,x,y-7,false)<10)continue;
      if(f.selected(x,y-51))continue;
      Point p=f.s.pos(x,y);
      String name=f.lookup(RoleLabel.at(r.v,p.x,p.y,84,18));
      if(name==null)name=f.lookup(RoleLabel.at(r.v,p.x,p.y+1,82,16));
      if(name==null||confirmed.contains(name))continue;
      entries.put(name,f.face(x+1,y-51,1f));
    }
    return entries;
  }

  private byte[] signature(TrialFaces f){
    byte[] frame=new byte[3*327];
    for(int i=0;i<3;i++)System.arraycopy(f.face(579+188*i,262+i*90,.75f),0,frame,i*327,327);
    return frame;
  }

  void scan(TrialFaces f)throws Exception{
    byte[] last=null;
    int still=0;
    for(int page=0;page<46;page++){
      if(BattleFavor.cancelAdjustment(r)==null)throw new Exception("器者调整页已关闭，停止读取头像");
      byte[] now=signature(f);
      int delta=0;
      if(last!=null)for(int i=0;i<now.length;i++)delta+=Math.abs((now[i]&255)-(last[i]&255));
      if(last!=null&&delta<now.length*4){
        if(++still>=2)break;
      }else{
        still=0;
        Map<String,byte[]> first=read(f);
        if(!first.isEmpty()){
          r.sleep(150);r.watch();
          if(BattleFavor.cancelAdjustment(r)==null)throw new Exception("未确认器者调整页");
          Map<String,byte[]> second=read(f);
          for(Map.Entry<String,byte[]> e:first.entrySet()){
            String n=e.getKey();
            if(!second.containsKey(n)||TrialFaces.distance(e.getValue(),second.get(n))>9)continue;
            f.learn(n,e.getValue());
            confirmed.add(n);
          }
        }
      }
      if(confirmed.contains(target))break;
      last=now;
      r.progress("核对茶室头像 · "+confirmed.size()+" 位");
      Point from=f.s.pos(819,415),to=f.s.pos(819,294);
      r.listDrag(()->BattleFavor.cancelAdjustment(r)!=null,from.x,from.y,to.x,to.y,770);r.sleep(930);r.watch();
    }
  }
}
