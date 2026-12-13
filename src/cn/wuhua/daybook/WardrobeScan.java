package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** Read-only previews. Never tap the check mark on the residence page or change clothes. */
final class WardrobeScan {
  final Runner r;
  final WeeklyActions a;
  final FavorBook book;
  final Map<String,String> known=new HashMap<>();
  final Set<String> checked=new LinkedHashSet<>();
  int people,images,skipped;
  WardrobeScan(Runner r)throws Exception{
    this.r=r;a=new WeeklyActions(r);book=new FavorBook(r);
    JSONArray items=new GameData(r.store).people;
    for(int i=0;i<items.length();i++){
      String name=items.optJSONObject(i).optString("name");
      known.put(RoleLabel.key(name),name);
    }
  }
  String clean(String n){return known.getOrDefault(RoleLabel.key(n),n.trim());}
  void record(String n)throws Exception{
    if(!PublicUpdates.name(n)||known.containsKey(RoleLabel.key(n)))return;
    Discovery.recordRole(r.store,n,"器者卡片及详情双重确认");
    known.put(RoleLabel.key(n),n);people++;
  }
  boolean filter(){
    int count=0;
    for(int x=879;x<967;x+=2){
      int p=r.v.pixels[1280*18+x];
      if(Color.green(p)>Color.red(p)+24&&Color.blue(p)>Color.red(p)+15)count++;
    }
    return count>13;
  }
  String run(String action)throws Exception{
    boolean awaken=action.equals("awaken");
    r.stage(awaken?"检查新增焕彰":"识别器者和衣装",awaken?"器者列表":"顿舍 · 入驻器者");
    if(!awaken)residents();
    book.open();
    boolean before=filter();
    if(before!=awaken){
      if(!book.roster()||a.exact("焕彰",924,32,42,18)==null&&a.exact("煥彰",924,32,42,18)==null)throw new Exception("未确认焕彰筛选");
      a.click(930,32,1100);
      if(!book.roster()||filter()!=awaken)throw new Exception("未确认筛选结果");
    }
    checked.clear();
    try{
      for(int dir=0;dir<2;dir++){
        String last="";
        for(int scroll=0;scroll<45;scroll++){
          if(!book.roster()||filter()!=awaken)throw new Exception("器者列表已改变");
          List<Ocr.Word> cards=new GameReader.Screen(r.v.words(Runner.ALL)).cards();
          StringBuilder sig=new StringBuilder();
          for(Ocr.Word w:cards){
            String n=clean(w.text);sig.append(n);
            if(checked.contains(n)||w.box.centerX()<60||w.box.centerX()>1220)continue;
            if(!book.roster()||a.exact(n,w.box.centerX(),w.box.centerY(),20,19)==null)continue;
            r.progress((awaken?"焕彰":"衣装")+" · "+n+" · "+(checked.size()+1));
            a.click(w.box.centerX(),w.box.centerY()-102,1150);
            if(!a.title("器者"))throw new Exception("未确认器者详情");
            if(!a.guest(n)){skipped++;book.back();continue;}
            record(n);checked.add(n);
            String job=a.label(91,658,33,16);
            if(Professions.JOBS.contains(job))GameData.prefs(r.store).edit().putString("scannedJob."+n,job).apply();
            if(awaken){
              GameData.prefs(r.store).edit().putBoolean("awaken."+n,true).apply();
            }else outfits(n);
            book.back();
          }
          if(sig.length()==0||sig.toString().equals(last))break;
          last=sig.toString();
          r.drag(dir==0?1090:295,438,dir==0?295:1090,438,580);r.sleep(970);r.shot();
        }
      }
    }finally{
      if(before!=awaken&&book.roster()&&filter()==awaken)a.click(930,32,910);
    }
    if(checked.isEmpty())throw new Exception("未确认器者，原资料已保留");
    return (awaken?"已确认焕彰 "+checked.size()+" 位":"新增器者 "+people+" 位 · 小人图 "+images+" 张")+" · 未确认 "+skipped;
  }
  boolean residentPage()throws Exception{
    return a.text("工作状态")&&a.text("稀有度")&&(a.text("心情值")||a.text("设施中器者"));
  }
  // Only inspect the guest missing from the local sprite library before a tea invitation.
  void lookup(String target)throws Exception{
    r.progress("顿舍 · 核对 "+target+" 的小人图");
    try{
      residents(target);
      if(images==0){
        book.open();a.actor(target,book);outfits(target);
      }
    }catch(Exception ex){
      r.svc.check(r.token);
      r.log("小人图 · "+target+" 未能从预览确认，改用邀请页姓名匹配");
    }
    r.home();
  }
  void residents()throws Exception{residents("");}
  void residents(String target)throws Exception{
    r.home();r.company();r.shot();
    Point door=r.first(new Rect(347,344,747,644),"顿舍","颐舍");
    if(door==null&&r.companyOverview())door=r.v.anchored(514,543,640,360);
    if(door==null)throw new Exception("未确认顿舍入口");
    r.navigate(door);
    Point enter=null;
    for(int i=0;i<18&&enter==null;i++){
      r.sleep(640);r.shot();
      enter=r.first(new Rect(935,590,1150,719),"入驻器者","入驻");
    }
    if(enter==null)throw new Exception("未找到入驻器者");
    a.click(enter.x,enter.y,1320);
    String last="";
    for(int page=0;page<45;page++){
      if(!residentPage())throw new Exception("未确认入驻器者列表");
      StringBuilder sig=new StringBuilder();
      for(Ocr.Word w:r.v.words(Runner.ALL)){
        int x=w.box.centerX(),y=w.box.centerY();
        if(x<417||x>1225||Math.min(Math.abs(y-338),Math.abs(y-645))>15||!PublicUpdates.name(w.text.trim()))continue;
        String n=clean(w.text);sig.append(n);
        if(!target.isEmpty()&&!target.equals(n))continue;
        if(!checked.add(n)||!residentPage()||a.exact(n,x,y,20,16)==null)continue;
        r.progress("入驻预览 · "+n);
        a.click(x,y-135,1030);
        if(!residentPage()||a.exact(n,200,92,78,20)==null){skipped++;continue;}
        record(n);
        String skin=a.label(191,365,63,16);
        if(skin.contains("空闲")||skin.contains("工作")||skin.contains("休息")||!PublicUpdates.name(skin))skin="基础外观";
        save(n,skin,new Rect(43,129,337,341),true);
        if(!target.isEmpty())break;
      }
      if(!target.isEmpty()&&images>0)break;
      if(sig.length()==0||last.equals(sig.toString()))break;
      last=sig.toString();
      r.drag(1130,417,530,417,710);r.sleep(1140);r.shot();
    }
    if(!residentPage())throw new Exception("入驻页已变化");
    a.click(1040,689,1230);
    if(residentPage())throw new Exception("未确认取消入驻预览");
    r.home();
  }
  boolean specialSprite(){
    // The small person icon below the effects diamond is present only on special models.
    int bright=0,dark=0;
    for(int y=212;y<=238;y++)for(int x=775;x<=799;x++){
      int c=r.v.pixels[y*1280+x],v=StockShelf.light(c);
      if(v>213)bright++;
      if(v<98&&Color.blue(c)>Color.red(c)+9)dark++;
    }
    return bright>37&&dark>60;
  }
  void outfits(String n)throws Exception{
    a.click(54,108,1200);
    Set<String> seen=new HashSet<>();
    for(int dir=0;dir<2;dir++)for(int page=0;page<12;page++){
      if(!a.title("衣装")||a.exact(n,939,84,87,22)==null){skipped++;break;}
      boolean newCard=false;
      for(Ocr.Word w:r.v.words(Runner.ALL)){
        int x=w.box.centerX(),y=w.box.centerY();
        String skin=w.text.trim();
        if(x<879||x>1238||Math.abs(y-494)>17||!PublicUpdates.name(skin)||!seen.add(skin))continue;
        newCard=true;
        if(!a.title("衣装")||a.exact(skin,x,y,19,16)==null)continue;
        a.click(x,354,1080);
        if(!a.title("衣装")||a.exact(n,939,84,87,22)==null)throw new Exception("预览已切换");
        if(a.exact(skin,x,y,26,19)==null){seen.remove(skin);break;}
        if(skin.equals("肖形")||skin.equals("写照"))continue;
        if(specialSprite())save(n,skin,new Rect(688,547,818,687),false);
      }
      if(!newCard&&page>0)break;
      r.drag(dir==0?1223:887,311,dir==0?887:1223,311,698);r.sleep(840);r.shot();
    }
    book.back();
    if(!a.guest(n))throw new Exception("未返回 "+n+" 详情");
  }
  void save(String n,String skin,Rect area,boolean cut)throws Exception{
    Bitmap b=Bitmap.createBitmap(area.width(),area.height(),Bitmap.Config.ARGB_8888);
    int bg=r.v.pixels[(area.top+4)*1280+area.left+4],size=0;
    for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++){
      int c=r.v.pixels[(area.top+y)*1280+area.left+x];
      int diff=Math.abs(Color.red(c)-Color.red(bg))+Math.abs(Color.green(c)-Color.green(bg))+Math.abs(Color.blue(c)-Color.blue(bg));
      if(diff>43)size++;
      if(!cut||diff>33)b.setPixel(x,y,c);
    }
    if(size<area.width()*area.height()/16){skipped++;b.recycle();return;}
    if(RoomPictures.scanned(r.store,n,skin,b))images++;
  }
}
