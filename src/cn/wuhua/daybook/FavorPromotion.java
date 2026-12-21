package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** Free relationship nodes. The material panel on the right is never a target. */
final class FavorPromotion {
  static final String AUTO="autoFavorBreak", TARGET="growWho4", CEILING="growGoal4";
  final Runner r;
  final FavorBook book;
  final int ceiling;
  int levels;

  FavorPromotion(Runner r)throws Exception{
    this.r=r;
    book=new FavorBook(r);
    ceiling=limit(r.p);
  }

  static int limit(JSONObject p){return Math.min(10,Math.max(2,p.optInt(CEILING,10)));}

  static boolean ready(String value,int ceiling){
    FavorBook.Progress xp=FavorGain.saved(value);
    return xp!=null&&xp.level<ceiling&&xp.level<10&&xp.limit>0&&xp.capped();
  }

  static Set<String> eligible(Store store,JSONObject p,Collection<String> candidates){
    Set<String> result=new LinkedHashSet<>();
    String only=p.optString(TARGET);
    int max=limit(p);
    for(String name:candidates){
      if(!name.isEmpty()&&(only.isEmpty()||name.equals(only))&&ready(store.favor(p,name),max))
        result.add(name);
    }
    return result;
  }

  static Set<String> pending(Store store,JSONObject p,Set<String> gains){
    if(gains.isEmpty()||!p.optBoolean(AUTO)||Store.accountKey(p).isEmpty())return Collections.emptySet();
    return eligible(store,p,gains);
  }

  private void require(boolean ok,String why)throws Exception{
    if(!ok)throw new FavorBook.Unconfirmed(why);
  }

  String run(boolean sync,Set<String> pending)throws Exception{
    require(!Store.accountKey(r.p).isEmpty(),"请先选择账号");
    r.stage(sync?"同步好感度":"好感度突破","核对达标器者");
    String target=r.p.optString(TARGET);
    Set<String> remaining=new LinkedHashSet<>();
    if(pending!=null)remaining.addAll(pending);
    else if(!target.isEmpty())remaining.add(target);
    else{
      if(!FavorBook.initialized(r))book.manual();
      remaining.addAll(eligible(r.store,r.p,book.names.values()));
    }
    if(remaining.isEmpty())return "暂无已记录达标的器者";
    require(book.names.values().containsAll(remaining),"器者资料有变化，请重新选择");
    int total=remaining.size();
    String last="";
    book.open();
    new FavorOrder(book.a).apply();
    while(!remaining.isEmpty()){
      r.progress("核对感应 · "+(total-remaining.size()+1)+"/"+total);
      String name=book.a.actor(remaining,book);
      remaining.remove(name);
      FavorBook.Progress xp=inspect(name,sync);
      last=name+" · "+xp.display();
      r.log("好感度 · "+last);
      book.back();
      require(book.roster(),"未能返回器者列表");
    }
    r.home();
    return (sync?"已同步":levels>0?"突破 "+levels+" 级":"已核对，无需突破")+" · "+(total==1?last:total+" 位器者");
  }

  private void save(String name,FavorBook.Progress xp)throws Exception{
    r.svc.check(r.token);
    r.store.setFavor(r.p,name,xp.display());
  }

  FavorBook.Progress inspect(String name,boolean sync)throws Exception{
    FavorBook.Progress xp=openAndPromote(name,sync);
    if(xp!=FavorBook.MAX){
      book.back();
      book.requireDetail(name);
    }
    return xp;
  }

  // Weekly gifts can use the same verified, empty selection on the progress
  // page. A max-level heart leaves us on the character detail page instead.
  FavorBook.Progress openAndPromote(String name,boolean sync)throws Exception{
    long epoch=r.svc.focusEpoch;
    String cached=r.store.favor(r.p,name);
    FavorBook.Progress xp=book.openProgress(name);
    require(xp!=null,name+" 的实际好感未确认，未点击");
    require(epoch==r.svc.focusEpoch,"游戏窗口发生变化，未点击");
    if(!cached.isEmpty()&&!cached.equals(xp.display()))
      r.log("好感校准 · "+name+" · "+cached+" → "+xp.display());
    save(name,xp);
    if(xp==FavorBook.MAX)return xp;
    while(!sync&&xp.level<ceiling&&xp.capped()){
      r.progress(name+" · "+xp.level+" → "+(xp.level+1)+" 级");
      Point node=stableNode(xp);
      require(node!=null&&r.svc.focusEpoch==epoch,name+" 未确认可突破标记，已保留当前进度");
      // The node itself commits the upgrade. A lost acknowledgement can
      // only lead to a fresh reading, never a second tap on the same node.
      r.submit(node);
      FavorBook.Progress after=afterUnlock(xp,name,epoch);
      save(name,after);
      levels++;
      r.log("好感突破 · "+name+" · "+xp.display()+" → "+after.display()+" · "+FavorNode.step(after.level)+" · "+FavorNode.reward(after.level));
      xp=after;
      if(xp==FavorBook.MAX)return xp;
    }
    return xp;
  }

  private boolean clearPage()throws Exception{
    return FavorNode.undimmed(r.v)&&book.a.sharePage()&&book.a.text("一键选择")&&!book.a.text("全部清空");
  }

  private Point stableNode(FavorBook.Progress xp)throws Exception{
    Point last=null;
    for(int i=0;i<6;i++){
      if(i>0){r.sleep(300);r.watch();}
      Point node=null;
      if(clearPage()){
        FavorBook.Progress live=FavorGain.confirmed(book.progress());
        if(live!=null&&live.display().equals(xp.display()))node=FavorNode.target(r.v,xp);
      }
      if(node!=null&&last!=null&&Math.abs(node.x-last.x)<7&&Math.abs(node.y-last.y)<7)return node;
      last=node;
    }
    return null;
  }

  private FavorBook.Progress afterUnlock(FavorBook.Progress old,String name,long epoch)throws Exception{
    FavorBook.Progress last=null;
    long dismissed=-1;
    for(int i=0;i<18;i++){
      r.sleep(i==0?1250:440);r.watch();
      require(r.svc.focusEpoch==epoch,"窗口变化，未重复点击 "+name+" 的突破节点");
      if(FavorNode.after(r.v,old.level+1)){
        last=null;
        if(dismissed<0||r.elapsed()-dismissed>1600){
          r.navigate(r.v.anchored(170,610,640,360));
          dismissed=r.elapsed();
        }
        continue;
      }
      if(old.level==9&&clearPage()&&book.progress()==null){
        if(i<3)continue;
        book.back();
        book.requireDetail(name);
        if(book.badge()==10){
          r.sleep(360);r.watch();book.requireDetail(name);
          if(book.badge()==10&&r.svc.focusEpoch==epoch)return FavorBook.MAX;
        }
        break;
      }
      FavorBook.Progress xp=clearPage()?FavorGain.confirmed(book.progress()):null;
      if(xp==null||xp.level!=old.level+1){last=null;continue;}
      if(last!=null&&last.display().equals(xp.display())){
        // The game is authoritative. Don't propagate an OCR typo from the old value.
        if(xp.current!=old.current-old.limit)
          r.log("好感度 · "+name+" 余量与推算不同，已按游戏两次读数校准");
        return xp;
      }
      last=xp;
    }
    throw new FavorBook.Unconfirmed(name+" 突破后进度未确认，未重复点击");
  }
}
