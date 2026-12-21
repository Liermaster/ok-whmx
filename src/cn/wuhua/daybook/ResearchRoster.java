package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import java.util.regex.*;

final class ResearchRoster {
  final Runner r;
  final ResearchScreen s;
  final String[] team;

  ResearchRoster(Runner runner, ResearchScreen screen, String[] names) {
    r = runner;
    s = screen;
    team = names;
  }

  int count() throws Exception {
    if (!s.has("counter")) return -1;
    int count = -1;
    double best = .80;
    for (int n = 0; n <= 4; n++) {
      double score = s.score("count" + n, 0, 0, 3);
      if (score > best) {
        best = score;
        count = n;
      }
    }
    if (count >= 0) return count;
    Matcher m = Pattern.compile("([0-4])/4").matcher(s.line(new Rect(571, 665, 631, 711)));
    if (!m.find()) throw new Exception("无法核对初始编队人数");
    return Integer.parseInt(m.group(1));
  }

  boolean cyan(int x, int y) {
    int z = s.v.pixels[1280 * y + x],
        red = Color.red(z),
        green = Color.green(z),
        blue = Color.blue(z);
    return green > 142 && blue > 152 && green - red > 38 && blue - red > 48;
  }

  Point marked() {
    // Selected cards have two long cyan side rails; do not use cyan portrait pixels as a badge.
    for (int top : new int[] {70, 380})
      for (int x = 483; x < 1260; x++) {
        int hits = 0;
        for (int y = top + 13; y < top + 228; y += 10) if (cyan(x, y)) hits++;
        if (hits >= 18) {
          for (int w = 119; w <= 143 && x + w < 1275; w++) {
            int other = 0;
            for (int y = top + 13; y < top + 228; y += 10) if (cyan(x + w, y)) other++;
            if (other >= 17) return new Point(x + w / 2, top + 105);
          }
        }
      }
    return null;
  }

  TrialFaces faces;

  // The framed 陆/肆 badge belongs to the card, unlike the level or the
  // carousel offset. Measure both the light outer and dark inner rails.
  int badge(int x,int y) {
    int total=0;
    for(int t=-10;t<=10;t+=4)for(int d=-1;d<=1;d+=2){
      int h=(y+t)*1280+x, v=y*1280+x+t;
      total+=StockShelf.light(s.v.pixels[h+d*16])-StockShelf.light(s.v.pixels[h+d*14]);
      total+=StockShelf.light(s.v.pixels[v+d*16*1280])-StockShelf.light(s.v.pixels[v+d*14*1280]);
    }
    return total/24;
  }

  List<Point> badges(int labelY){
    List<Point> out=new ArrayList<>();
    for(int x=532;x<=1219;x++){
      int strength=76;
      Point best=null;
      for(int y=labelY-46;y<=labelY-36;y++){
        int score=badge(x,y);
        if(score>strength){strength=score;best=new Point(x,y);}
      }
      if(best==null)continue;
      for(int xx=x+1;xx<=Math.min(1219,x+6);xx++){
        int score=badge(xx,best.y);
        if(score>strength){strength=score;best.x=xx;}
      }
      out.add(best);
      x=best.x+78;
    }
    return out;
  }

  // Use the same skin samples and ambiguity margin as the trial picker.
  // Only the upper portrait is shared between a tall card and a square icon.
  String portraitAt(Point badge) throws Exception {
    if(faces==null){
      Store store=r==null?new Store(s.v.ctx):r.store;
      faces=new TrialFaces(store,new TrialScreen(s.v,store),team);
    }
    List<byte[]> samples=new ArrayList<>();
    for(int dy=-3;dy<=3;dy+=3)for(int dx=-2;dx<=2;dx+=2)
      samples.add(faces.face(badge.x+dx,badge.y-173+dy,1.2f));
    return faces.identify(samples);
  }

  private static boolean inside(int x){return x>=532&&x<=1219;}

  Point named(String name) throws Exception {
    String target=RoleLabel.key(name);
    if(s.v.unitX()<.985f||s.v.unitY()<.985f){
      Point candidate=null;
      for(int row:new int[]{334,642}){
        Rect zone=s.v.anchored(new Rect(471,row-26,1279,row+25),640,360);
        for(Ocr.Word word:s.v.words(zone)){
          if(!target.equals(RoleLabel.key(word.text)))continue;
          Point actual=ScreenGeometry.inside(word.box);
          if(actual==null||!inside(s.v.middle.localX(actual.x)))continue;
          if(candidate!=null)return null;
          candidate=new Point(actual.x,actual.y-Math.round(89*s.v.unitY()));
        }
      }
      if(candidate!=null)return candidate;
    }
    for(int line:new int[]{334,642}){
      List<Ocr.Word> labels=s.v.words(new Rect(471,line-24,1280,line+23));
      for(Ocr.Word w:labels){
        int x=w.box.centerX();
        if(inside(x)&&target.equals(RoleLabel.key(w.text)))
          return new Point(x,line-89);
      }
      for(Point badge:badges(line)){
        int x=badge.x, y=badge.y+41;
        StringBuilder text=new StringBuilder();
        for(Ocr.Word w:labels)if(Math.abs(w.box.centerX()-x)<63)text.append(w.text);
        String strip=RoleLabel.key(text.toString());
        if(strip.equals(target))return new Point(x,y-89);
        String photo=portraitAt(badge);
        String printed=faces.lookup(strip);
        if(printed!=null&&!name.equals(printed))continue;
        if(name.equals(photo))return new Point(x,y-89);
        // If the detector split or dropped glyphs, re-read one complete
        // nameplate. Partial words are only a hint, never a tap decision.
        if(photo!=null)continue;
        // Compare a label only inside this card, after excluding conflicting
        // names. Sliding a sparse patch over the whole row confuses unrelated
        // labels with shared glyphs (e.g. 万壑松风图 and 洛神赋图).
        for(int i=0;i<ResearchProject.DEFAULT.length;i++)if(name.equals(ResearchProject.DEFAULT[i])){
          Vision.Patch patch=s.patch("listName"+i);
          for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++){
            int left=x-patch.w/2+dx;
            if(left>=470&&left+patch.w<=1280&&patch.score(s.v.pixels,left,y-13+dy)>.85)
              return new Point(x,y-89);
          }
        }
        if(strip.isEmpty()||strip.length()>=2&&
            (target.contains(strip)||target.startsWith(strip.substring(0,2)))){
          String read=RoleLabel.line(s.v,new Rect(x-62,y-13,x+63,y+13));
          if(target.equals(read))return new Point(x,y-89);
        }
      }
    }
    return null;
  }

  long signature() {
    long h = 13;
    for (int y : new int[] {151,330,459,640})
      for (int x = 495; x < 1260; x += 9) {
        int z = s.v.pixels[y * 1280 + x];
        h = 31 * h + (Color.red(z) > 155 ? 1 : 0) + (Color.green(z) > 155 ? 2 : 0);
      }
    return h;
  }

  String rememberedName = "";
  final int[] portrait = new int[90];

  int average(int x, int y) {
    int red = 0, green = 0, blue = 0;
    for (int dy = -2; dy <= 2; dy += 2)
      for (int dx = -2; dx <= 2; dx += 2) {
        int pixel = s.v.pixels[(y + dy) * 1280 + x + dx];
        red += Color.red(pixel);
        green += Color.green(pixel);
        blue += Color.blue(pixel);
      }
    return Color.rgb(red / 9, green / 9, blue / 9);
  }

  void remember(String name, Point center) {
    rememberedName = name;
    int base = center.y < 350 ? 318 : 626, index = 0;
    for (int dy = 50; dy <= 194; dy += 16)
      for (int dx = -40; dx <= 40; dx += 10) portrait[index++] = average(center.x + dx, base - dy);
  }

  boolean previewMatches(String name) {
    if (!name.equals(rememberedName)) return false;
    // The preview uses the same card art at a larger scale. Sample away from the level,
    // badges and name strip so a custom character and alternate outfits can be verified.
    for (double scale : new double[] {1.08, 1.12, 1.16})
      for (int ox = -6; ox <= 6; ox += 3)
        for (int oy = -6; oy <= 6; oy += 3) {
          int index = 0, error = 0;
          for (int dy = 50; dy <= 194; dy += 16)
            for (int dx = -40; dx <= 40; dx += 10) {
              int a = portrait[index++],
                  b =
                      average(
                          826 + ox + (int) Math.round(dx * scale),
                          436 + oy - (int) Math.round(dy * scale));
              error +=
                  Math.abs(Color.red(a) - Color.red(b))
                      + Math.abs(Color.green(a) - Color.green(b))
                      + Math.abs(Color.blue(a) - Color.blue(b));
            }
          if (error < portrait.length * 3 * 17) return true;
        }
    return false;
  }

  // Compare the rows themselves while the carousel coasts. Do not count a
  // stalled gesture as an edge until two successive swipes have settled.
  long settle() throws Exception {
    long last=signature();
    for(int probe=0;probe<10;probe++){
      r.sleep(145);
      r.shot();
      if(!s.roster())throw new Exception("编队页已关闭，已停止滑动");
      long current=signature();
      if(current==last)return current;
      last=current;
    }
    throw new Exception("器者列表仍在移动，未确认选择");
  }

  void findAndTap(String name) throws Exception {
    boolean left = true;
    int edges = 0, same = 0;
    boolean advanced=false;
    for (int turn = 0; turn < 100; turn++) {
      if (!s.roster()) throw new Exception("器者列表已切换，未确认选择");
      Point found = name == null ? marked() : named(name);
      if (found != null) {
        long still=signature();
        r.sleep(170);
        r.shot();
        if(!s.roster())throw new Exception("编队页已关闭，未点击旧位置");
        if(still!=signature()){settle();continue;}
        Point stable = name == null ? marked() : named(name);
        if (stable == null || Math.abs(found.x - stable.x) > 4 || Math.abs(found.y - stable.y) > 5)
          continue;
        if (name != null) remember(name, stable);
        r.touch(stable);
        r.sleep(380);
        r.shot();
        return;
      }
      long before = signature();
      // Overlap the previous viewport in both directions. The gap between
      // rows is clear even if the sixth card is only partly visible.
      // Once motion is proven, leave at least one whole card of overlap
      // between scans. A reverse pass always uses the shorter stride.
      boolean fast=advanced&&same==0&&edges==0&&name!=null&&s.has("counter")&&s.v.unitX()>.985f;
      int stride=fast?490:edges==0?264:211;
      int start=fast?1130:left?1020:695,end=left?start-stride:start+stride;
      r.scrollList(s::roster,()->r.drag(start,361,end,361,fast?520:595));
      r.sleep(fast?280:480);
      r.shot();
      advanced=settle()!=before;
      same=advanced?0:same+1;
      if (same >= 2) {
        if (++edges == 2) break;
        left = !left;
        same = 0;
      }
    }
    throw new Exception(name == null ? "未找到已有的选中标记" : "器者列表已查找两端，未找到「" + name + "」");
  }

  void changeCount(String name, int before, int after) throws Exception {
    for (int attempt = 0; attempt < 4; attempt++) {
      findAndTap(name);
      for (int settle = 0; settle < 3; settle++) {
        int value = count();
        if (value == after) return;
        if (value >= 0 && value != before) throw new Exception("编队人数发生意外变化");
        r.sleep(210);
        r.shot();
      }
    }
    throw new Exception(name == null ? "未确认取消原有选择" : "未确认已选中「" + name + "」");
  }

  boolean selected(Point center) {
    int top = center.y < 356 ? 70 : 380;
    boolean left = false, right = false;
    for (int x = Math.max(479, center.x - 75); x <= Math.min(1279, center.x + 75); x++) {
      if (Math.abs(x - center.x) < 45) continue;
      int hits = 0;
      for (int y = top + 14; y < top + 226; y += 10) if (cyan(x, y)) hits++;
      if (hits >= 18) {
        if (x < center.x) left = true;
        else right = true;
      }
    }
    return left && right;
  }

  private void confirmRoster()throws Exception{
    Point current=s.control("rosterMark");
    if(current==null)throw new Exception("未找到器者选择确认键");
    if(s.has("counter")&&(count()==4)){
      int expected=count();
      long epoch=r.svc.focusEpoch;
      r.progress("已选 "+expected+" 位 · 核对初始编队确认键");
      r.sleep(675);r.watch();
      Point fresh=s.control("rosterMark");
      if(epoch!=r.svc.focusEpoch||!s.roster()||count()!=expected||!ScreenGeometry.close(current,fresh,5))
        throw new Exception("初始编队或确认键已变化，未提交");
      // Require red on both sides but keep the tap on the observed tick.
      int dx=Math.round(30*s.v.unitX()),dy=Math.round(7*s.v.unitY());
      int x=fresh.x,y=fresh.y;
      for(int side:new int[]{-1,1}){
        if(!Vision.ALL.contains(x+side*dx,y-dy))throw new Exception("编队确认按钮不完整");
        int c=s.v.pixels[(y-dy)*1280+x+side*dx];
        if(Color.red(c)<98||Color.red(c)-Color.green(c)<48)throw new Exception("未确认红色编队按钮");
      }
      current=fresh;
      r.log("自动研学 · "+expected+"/4 已稳定，确认编队 "+current.x+","+current.y);
    }
    r.checkedTouch(current);
  }

  void combat() throws Exception {
    r.progress("核对当前可上阵器者");
    // This picker contains only already imported members. Leave existing combat slots filled.
    for (String name : team) {
      Point p = named(name);
      if (p != null && !selected(p)) {
        r.touch(p);
        r.sleep(320);
        r.shot();
        if (!s.roster()) return;
      }
    }
    confirmRoster();
  }

  void initial() throws Exception {
    long started=r.elapsed();
    int n=count();
    if(n<0)throw new Exception("未读清初始人数，未改动编队");
    while(n>0){
      r.progress("核对并重排初始编队");
      changeCount(null,n,n-1);
      n--;
    }
    for(int i=0;i<4;i++){
      r.progress("选择第 "+(i+1)+" 位 · "+team[i]);
      changeCount(team[i],i,i+1);
      r.log("自动研学 · 已确认 "+team[i]+" · "+(i+1)+"/4");
    }
    r.sleep(260);
    r.shot();
    if(!s.roster()||count()!=4)throw new Exception("未核实初始编队 4/4，未提交");
    r.log("自动研学 · 选齐四人耗时 "+(r.elapsed()-started)/1000+" 秒");
    confirmRoster();
  }

  void join(int slot) throws Exception {
    r.progress("导入第 " + (slot + 1) + " 位 · " + team[slot]);
    findAndTap(team[slot]);
    confirmRoster();
  }
}
