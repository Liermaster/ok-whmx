package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;

/** Collect only visible, identified names beyond a confirmed Lv.10 in the ▲ roster. */
final class FavorTail {
  private final FavorBook book;
  private final FavorOrder order;
  private final Runner r;

  FavorTail(FavorBook book, FavorOrder order) {
    this.book=book;
    this.order=order;
    r=book.r;
  }

  private String label(List<Ocr.Word> words,int x,int y)throws Exception{
    float ux=r.v.unitX(),uy=r.v.unitY();
    for(Ocr.Word w:words){
      if(Math.abs(w.box.centerX()-x)>19*ux||Math.abs(w.box.centerY()-y)>14*uy)continue;
      String name=book.names.get(RoleLabel.key(w.text));
      if(name!=null)return name;
    }
    // Full-frame OCR may omit the leading character of a name or split the line.
    // Never infer an identity from a partial label, a portrait or a level.
    return book.names.get(RoleLabel.at(r.v,x,y,137,29));
  }

  List<String> page()throws Exception{
    if(!order.sorted())return Collections.emptyList();
    List<Ocr.Word> words=r.v.words(Runner.ALL);
    float ux=r.v.unitX(),uy=r.v.unitY(),pitch=151*ux;
    int top=r.v.anchored(0,342,0,0).y, bottom=r.v.anchored(0,655,0,0).y;
    // Estimate the column centers from the nameplates, including when the first
    // column is clipped. In the detail view, "next" visits top then bottom.
    List<Float> offsets=new ArrayList<>();
    for(Ocr.Word w:words){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<50*ux||x>1280-50*ux||Math.min(Math.abs(y-top),Math.abs(y-bottom))>14*uy)continue;
      if(!book.names.containsKey(RoleLabel.key(w.text)))continue;
      float base=offsets.isEmpty()?0:offsets.get(0);
      offsets.add(x-Math.round((x-base)/pitch)*pitch);
    }
    if(offsets.isEmpty())return Collections.emptyList();
    Collections.sort(offsets);
    float start=offsets.get(offsets.size()/2);
    while(start<52*ux)start+=pitch;
    List<String> names=new ArrayList<>();
    for(float col=start;col<1280-52*ux;col+=pitch){
      for(int y:new int[]{top,bottom}){
        String name=label(words,Math.round(col),y);
        if(name!=null&&!names.contains(name))names.add(name);
      }
    }
    return names;
  }

  private List<String> stablePage()throws Exception{
    for(int i=0;i<5;i++){
      if(i>0){r.sleep(330);r.shot();}
      List<String> current=page();
      if(!current.isEmpty())return current;
    }
    throw new FavorBook.Unconfirmed("未确认排序后的器者名单");
  }

  private void move(boolean forward)throws Exception{
    Point left=r.v.anchored(355,437,640,360),right=r.v.anchored(1015,437,640,360);
    r.listDrag(order::sorted,forward?right.x:left.x,left.y,forward?left.x:right.x,right.y,720);
    r.sleep(940);r.shot();
  }

  Set<String> read(String boundary,Set<String> visited)throws Exception{
    Set<String> rest=new LinkedHashSet<>();
    // Overlap is intentional, including a repeated last page. A name seen
    // before the boundary must never be reclassified on a later frame.
    Set<String> seen=new HashSet<>(visited);
    List<String> current=stablePage();
    int limit=Math.max(32,book.names.size()/4+5);
    // Some clients return to the head of the list. Locate the exact name
    // before applying the shortcut, even if it is on the lower row.
    boolean reached=false;
    int unchanged=0;
    for(int n=0;n<limit;n++){
      r.svc.check(r.token);
      for(String name:current){
        if(name.equals(boundary)){reached=true;continue;}
        if(seen.add(name)&&reached)rest.add(name);
      }
      r.progress(reached?"好感度 · 后续已满 "+rest.size()+" 位":"好感度 · 定位 "+boundary);
      move(true);
      List<String> next=stablePage();
      if(next.equals(current)){
        if(++unchanged>=2){
          if(!reached)throw new FavorBook.Unconfirmed("名单中未定位到 "+boundary);
          return rest;
        }
      }else{
        unchanged=0;
        if(Collections.disjoint(current,next))
          throw new FavorBook.Unconfirmed("滑动后名单不连续，保留原记录");
      }
      current=next;
    }
    throw new FavorBook.Unconfirmed("未确认器者名单末尾");
  }
}
