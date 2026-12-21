package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

/** Read-only tea catalogue. No quantity, invitation or sweep confirmation is touched here. */
final class TeaAffinity {
  final Runner r;
  final TeaShelf shelf;
  final GameData data;
  final Set<String> leaves=new LinkedHashSet<>(),visited=new LinkedHashSet<>();
  final Map<String,Set<String>> learned=new LinkedHashMap<>();
  TrialFaces faces;
  int additions;

  TeaAffinity(Runner runner)throws Exception{
    r=runner;shelf=new TeaShelf(r,"");data=new GameData(r.store);
    for(int i=0;i<data.people.length();i++){
      JSONArray ts=data.people.getJSONObject(i).getJSONArray("teas");
      for(int j=0;j<ts.length();j++)leaves.add(ts.getString(j));
    }
    faces=library();
  }

  private TrialFaces library()throws Exception{
    TrialFaces lib=new TrialFaces(r.store,new TrialScreen(r),new String[0]);
    // Tea uses smaller portraits. Keep these samples separate so learned skins
    // and the thresholds used in real battles stay unchanged.
    JSONObject extra=r.store.asset("tea-portraits.json");
    for(Map.Entry<String,List<byte[]>> e:lib.samples.entrySet()){
      JSONArray rows=extra.optJSONArray(e.getKey());
      if(rows==null)continue;
      for(int i=0;i<rows.length();i++){
        byte[] bytes=android.util.Base64.decode(rows.getString(i),android.util.Base64.NO_WRAP);
        if(bytes.length==327)e.getValue().add(bytes);
      }
    }
    return lib;
  }

  // Reuse name-confirmed skins, including portraits learned during trial and sweeps.
  // Rebuild from the labelled adjustment list for brand new characters.
  void index(String target)throws Exception{
    for(int i=0;i<data.stages.length();i++){
      JSONArray stage=data.stages.getJSONArray(i);
      if(!stage.optString(1).startsWith("演训／基础训练")||!stage.optString(2).startsWith("冬谷币·01"))continue;
      PortraitIndex index=new PortraitIndex(r,target);
      try{
        r.home();
        new Play(r,data).openSweep(GameData.key(stage),stage);
        new BattleFavor(r).preview(index);
      }catch(Exception e){
        r.svc.check(r.token);
        r.log("茶室 · 头像列表未完全读取，保留已识别资料 · "+e.getMessage());
        r.watch();
        Point cancel=BattleFavor.cancelAdjustment(r);
        if(cancel!=null){r.navigate(cancel);r.sleep(770);}
      }
      r.home();
      faces=library();
      r.log("茶室 · 核对 "+index.confirmed.size()+" 位器者头像");
      return;
    }
  }

  String run()throws Exception{
    r.stage("识别适配茶叶","核对器者头像");
    find("");
    r.home();
    if(visited.isEmpty())return "没有读到可用茶单，已保留原资料";
    return "已查 "+visited.size()+" 种茶 · 匹配 "+learned.size()+" 位器者 · 新增 "+additions+" 条适配";
  }

  String find(String target)throws Exception{
    // Explicit scans update all profiles. A normal tea task only needs a portrait
    // lookup when it has no trusted link to the requested character.
    index(target);
    if(!new Play(r,data).openTeaShelf(shelf))return "";
    return scan(target);
  }

  // A normal invitation can add links for visible neighbours without a tour of the shelf.
  void observe(String leaf,Point confirmed)throws Exception{
    for(Rect label:shelf.labels()){
      if(label.centerX()<48||label.centerX()+Math.round(175*r.v.unitX())>=1280)continue;
      if(Math.abs(label.centerX()+Math.round(46*r.v.unitX())-confirmed.x)>18)continue;
      if(leaf.equals(shelf.leaf(label,leaves)))save(leaf,names(label));
      return;
    }
  }

  private int color(int label,int dx,int y){
    int px=label+Math.round(dx*r.v.unitX());
    int py=720-Math.round((720-y)*r.v.unitY());
    return r.v.pixels[py*1280+px];
  }

  // The red hearts move with their portrait, independently of the value printed inside.
  List<Integer> rows(int label){
    List<Integer> rows=new ArrayList<>();
    for(int col=0;col<3;col++){
      int start=-1;
      for(int y=163;y<=336;y++){
        int red=0;
        for(int dx=4;dx<=24;dx++){
          int c=color(label,dx+72*col,y);
          if(Color.red(c)>125&&Color.green(c)<97&&Color.blue(c)<97&&Color.red(c)>Color.green(c)+60)red++;
        }
        if(red>=8&&y<336){
          if(start<0)start=y;
        }else if(start>=0){
          int h=y-start,cy=(start+y)/2+28;
          if(h>=7&&h<=20&&cy>=193&&cy<=351&&rows.stream().noneMatch(v->Math.abs(v-cy)<8))
            rows.add(cy);
          start=-1;
        }
      }
    }
    // Ignore red costume details between two aligned rows.
    if(rows.size()>1){
      List<Integer> aligned=new ArrayList<>();
      for(int a:rows)for(int b:rows)if(a!=b&&Math.abs(Math.abs(a-b)-73)<=4){
        aligned.add(a);break;
      }
      if(!aligned.isEmpty())rows=aligned;
    }
    Collections.sort(rows);
    return rows;
  }

  Set<String> names(Rect label){
    Set<String> names=new LinkedHashSet<>();
    for(int cy:rows(label.centerX()))for(int col=0;col<3;col++){
      // Transform the nameplate back into the shared 1280-wide portrait coordinates.
      int cx=640+Math.round((label.centerX()-640)/r.v.unitX())-10+72*col;
      int y=cy+Math.round(360*(1/r.v.unitY()-1));
      List<byte[]> probes=new ArrayList<>();
      for(int dx=-3;dx<=3;dx++)for(int dy=-3;dy<=3;dy++)
        probes.add(faces.face(cx+dx,y+dy,.75f));
      String n=faces.identify(probes);
      if(n!=null)names.add(n);
    }
    return names;
  }

  void save(String leaf,Set<String> matches)throws Exception{
    if(matches.isEmpty()||!leaves.contains(leaf))return;
    JSONObject links=Discovery.layer(r.store,"teaLinks");
    int count=0;
    for(String name:matches){
      if(!faces.samples.containsKey(name))continue;
      learned.computeIfAbsent(name,k->new LinkedHashSet<>()).add(leaf);
      JSONArray set=links.optJSONArray(name);
      if(set==null)links.put(name,set=new JSONArray());
      boolean known=false;
      for(int i=0;i<set.length();i++)if(leaf.equals(set.optString(i)))known=true;
      if(!known){set.put(leaf);count++;}
    }
    if(count>0){
      GameData.prefs(r.store).edit().putString("teaLinks",links.toString())
          .putLong("changed",System.currentTimeMillis()).apply();
      additions+=count;
    }
  }

  private int[] portraits(Rect label){
    int[] a=new int[18*18];int i=0;
    for(int y=170;y<380;y+=12)for(int x=-34;x<176;x+=12)a[i++]=color(label.centerX(),x,y);
    return a;
  }

  private Point teaCard(String leaf,boolean opened)throws Exception{
    if(!shelf.visible())return null;
    Point found=null;
    for(Rect box:shelf.labels()){
      int x=box.centerX();
      if(x<48||x>=1232||(shelf.confirm(box)!=null)!=opened||!leaf.equals(shelf.leaf(box,leaves)))continue;
      if(found!=null)return null;
      found=new Point(x,box.centerY());
    }
    return found;
  }

  private boolean readCard(Rect label,String leaf,String target)throws Exception{
    if(shelf.confirm(label)==null){
      if(!ViewEntry.open(r,"茶叶资料 · "+leaf,new Point(label.centerX(),label.centerY()),650,
          ()->teaCard(leaf,false),()->teaCard(leaf,true)!=null,false))return false;
    }
    // Each tea has its own vertical list. A previously opened card may be
    // partway through it, even though the carousel itself is at the start.
    boolean forward=false;
    int[] previous=null;
    int stationary=0,screen=0;
    int limit=Math.max(36,data.people.length()/3+6);
    for(int step=0;step<limit*2;step++){
      boolean ready=false;
      for(int attempt=0;attempt<4;attempt++){
        r.watch();
        // A card near either edge slides into view when opened. Re-anchor to
        // its *new* nameplate before reading faces or dragging the list.
        for(Rect box:shelf.labels()){
          if(box.centerX()<48||box.centerX()+Math.round(175*r.v.unitX())>=1280)continue;
          if(shelf.confirm(box)!=null&&leaf.equals(shelf.leaf(box,leaves))){
            label=box;ready=true;break;
          }
        }
        if(ready)break;
        r.sleep(300);
      }
      if(!ready)return false;
      int[] frame=portraits(label);
      boolean same=shelf.same(previous,frame);
      stationary=same?stationary+1:0;
      if(!same){
        Set<String> matched=names(label);
        save(leaf,matched);
        if(!target.isEmpty()&&matched.contains(target))return true;
        if(forward)screen++;
      }
      if(stationary>=2){
        if(forward){visited.add(leaf);return false;}
        forward=true;stationary=0;screen=1;
      }
      previous=frame;
      r.progress("茶室 · "+leaf+(forward?" · 名单第 "+screen+" 屏":" · 定位名单开头"));
      // Stay entirely inside the avatar panel. Leave a shared row at each
      // end, including when inertia stops the list halfway through a row.
      int x=label.centerX()+Math.round(62*r.v.unitX());
      int top=720-Math.round(472*r.v.unitY()),bottom=720-Math.round(382*r.v.unitY());
      Rect anchor=label;
      r.listDrag(()->shelf.confirm(anchor)!=null&&leaf.equals(shelf.leaf(anchor,leaves)),x,forward?bottom:top,x,forward?top:bottom,750);
      r.sleep(840);
    }
    r.log("茶室 · "+leaf+" 名单未确认到底，已保存读到的头像");
    return false;
  }

  String scan(String target)throws Exception{
    int[] last=null;
    int still=0;
    for(int screen=0;screen<16;screen++){
      r.watch();
      if(!shelf.visible())break;
      int[] current=shelf.sample();
      if(shelf.same(last,current)){if(++still>=2)break;}else still=0;
      last=current;
      List<Rect> cards=shelf.labels();
      for(int i=0;i<cards.size();i++)if(shelf.confirm(cards.get(i))!=null){
        Collections.swap(cards,i,0);break;
      }
      for(Rect label:cards){
        if(label.centerX()<55||label.centerX()>1168)continue;
        String leaf=shelf.leaf(label,leaves);
        if(leaf.isEmpty()||visited.contains(leaf))continue;
        r.progress("茶室 · "+leaf+" · 已查 "+visited.size()+" 种茶");
        if(readCard(label,leaf,target))return leaf;
        if(!shelf.visible()||!shelf.same(current,shelf.sample()))break;
      }
      if(!shelf.visible()||visited.containsAll(leaves))break;
      if(!shelf.same(current,shelf.sample()))continue;
      r.listDrag(shelf::visible,941,480,410,480,705);r.sleep(900);
    }
    return "";
  }
}
