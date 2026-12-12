package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Fast pass over known faces, then inspect unfamiliar skins in the name panel. */
final class TrialPicker {
  final Runner r;
  final TrialScreen s;
  final TrialFaces faces;
  final Set<String> missing;
  final List<byte[]> inspected=new ArrayList<>();

  TrialPicker(Runner r,TrialScreen s,TrialFaces faces){
    this.r=r;this.s=s;this.faces=faces;
    missing=new LinkedHashSet<>(Arrays.asList(faces.team));
  }

  void choose() throws Exception {
    stableList();
    // Search from the current position, even when the picker opened mid-list.
    sweep(true,false);
    if(!missing.isEmpty()){
      r.log("试炼 · 向上回找并按名称核对 · "+String.join("、",missing));
      sweep(false,true);
    }
    if(!missing.isEmpty()){
      r.log("试炼 · 缩短滑动距离，从上往下补查 · "+String.join("、",missing));
      inspected.clear();
      sweep(true,true);
    }
    if(!missing.isEmpty())throw new Exception("往返查找后仍未确认："+String.join("、",missing)+"。未开始试炼");
    if(!s.picker())throw new Exception("快速上阵页面变化，未提交名单");
    r.touch(s.pos(788,659));
    r.sleep(1050);
  }

  // A transient frame during a swipe or reconnect is not a page change.
  // Only return coordinates after two matching picker frames.
  byte[] stableList() throws Exception {
    byte[] previous=null;
    for(int pass=0;pass<18;pass++){
      if(s.picker() && !faces.rows().isEmpty()){
        byte[] current=listSample();
        if(previous!=null && listDistance(previous,current)<5)return current;
        previous=current;
      }else previous=null;
      r.sleep(340);r.shot();
    }
    throw new Exception("等待快速上阵列表稳定超时，未提交名单");
  }

  // Measure the white thumb rather than assuming a swipe moved the list.
  // Some themes hide the thumb. Consecutive unchanged swipes are a fallback.
  int thumb(){
    int length=0,top=-1,best=0;
    for(int y=123;y<=616;y+=2){
      boolean white=false;
      for(int x=898;x<=906;x++){
        int c=s.color(x,y);
        if(Color.red(c)>156 && Color.green(c)>156 && Color.blue(c)>156){white=true;break;}
      }
      if(!white){length=0;continue;}
      length+=2;
      if(length>best){best=length;top=y+2-length;}
    }
    return best>=14 && best<470?top:-1;
  }

  boolean scroll(boolean down,int distance) throws Exception {
    byte[] before=listSample();
    int start=thumb();
    for(int attempt=0;attempt<3;attempt++){
      int x=attempt==0?685:attempt==1?572:781;
      int dy=(down?1:-1)*distance;
      Point a=s.pos(x,356+dy/2),b=s.pos(x,356-dy/2);
      r.drag(a.x,a.y,b.x,b.y,920);
      r.sleep(820);r.shot();
      byte[] after=stableList();
      int end=thumb();
      if(start>=0 && end>=0 && Math.abs(end-start)>2)return true;
      if(listDistance(before,after)>=5)return true;
      if(!down && end>=0 && end<=127)return false;
    }
    return false;
  }

  void sweep(boolean down,boolean inspect) throws Exception {
    int stride=!inspect?205:down?125:165;
    for(int page=0;page<64 && !missing.isEmpty();page++){
      r.progress((down?"向下查找":"向上回找")+" · 已选 "+(12-missing.size())+"/12");
      scanPage(inspect);
      if(missing.isEmpty()||!scroll(down,stride))return;
    }
  }

  void scanPage(boolean inspect) throws Exception {
    next:while(!missing.isEmpty()){
      List<Integer> rows=faces.rows();
      if(rows.isEmpty())throw new Exception("未识别到完整的器者头像行");
      for(int y:rows)for(int i=0;i<4;i++){
        if(missing.isEmpty())return;
        int x=TrialFaces.column(i);
        if(!faces.occupied(x,y)||faces.selected(x,y))continue;
        String name=faces.identify(x,y);
        if(name!=null && !missing.contains(name))continue;
        if(name==null && !inspect)continue;
        byte[] face=faces.face(x,y);
        if(name==null && inspected.stream().anyMatch(a->TrialFaces.distance(a,face)<10))continue;
        r.progress("快速上阵 "+(12-missing.size())+"/12 · "+(name==null?"核对陌生皮肤":name));
        toggle(x,y,true);
        // Confirm the new name panel after the selection animation. Never
        // learn a portrait from a single frame or a previously selected card.
        String seen=faces.readName();
        if(name==null || (seen!=null && !name.equals(seen))){
          name=null;
          for(int read=0;read<3;read++){
            r.sleep(320);r.shot();
            if(!s.picker()){
              stableList();
              seen=null;
            }
            if(!faces.selected(x,y))throw new Exception("读名时头像位置变化");
            String again=faces.readName();
            if(again!=null && again.equals(seen)){name=again;break;}
            seen=again;
          }
          if(name!=null)faces.learn(name,face);
          if(name==null || !missing.contains(name)){
            toggle(x,y,false);
            inspected.add(face);
            continue;
          }
          r.log("试炼 · 已按名称记住头像 · "+name);
        }
        missing.remove(name);
        continue next;
      }
      return;
    }
  }

  static int listDistance(byte[] a,byte[] b){
    int sum=0;
    for(int i=0;i<a.length;i++)sum+=Math.abs((a[i]&255)-(b[i]&255));
    return sum/a.length;
  }

  byte[] listSample(){
    byte[] stripe=new byte[4*41*7];int i=0;
    for(int y=150;y<=550;y+=10)for(int c=0;c<4;c++)for(int dx=-30;dx<=30;dx+=10)
      stripe[i++]=(byte)Color.green(s.color(TrialFaces.column(c)+dx,y));
    return stripe;
  }

  void toggle(int x,int y,boolean on) throws Exception {
    if(!s.picker() || !faces.occupied(x,y) || faces.selected(x,y)==on)
      throw new Exception("快速上阵选中状态发生变化");
    byte[] old=faces.face(x,y);
    for(int attempt=0;attempt<2;attempt++){
      r.touch(s.pos(x,y));
      int confirmed=0,unchanged=0;
      for(int i=0;i<9;i++){
        r.sleep(i==0?500:300);r.shot();
        if(!s.picker() || !faces.occupied(x,y)){
          confirmed=unchanged=0;continue;
        }
        if(faces.selected(x,y)==on){
          if(++confirmed==2)return;
          unchanged=0;
        }else{
          confirmed=0;
          unchanged=TrialFaces.distance(old,faces.face(x,y))<6?unchanged+1:0;
        }
      }
      // Retry only if the *same* card is still in the old state. Never
      // toggle a delayed selection off, or click through a different page.
      if(unchanged<3)break;
    }
    throw new Exception("未确认头像"+(on?"选中":"取消")+"，已保留现场");
  }
}
