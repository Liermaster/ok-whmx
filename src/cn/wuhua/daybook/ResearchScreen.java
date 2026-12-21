package cn.wuhua.daybook;

import android.graphics.*;
import java.io.InputStream;
import java.util.*;
import org.json.*;

final class ResearchScreen {
  enum Page {
    SUCCESS,
    STATS,
    SHORT_TEAM,
    DEPLOY,
    BATTLE,
    ROSTER,
    DIRECTION,
    BOSS,
    BOSSES,
    DRAFT,
    AWARD,
    JOIN,
    SWAP_LEAVE,
    SWAP_PICK,
    SWAP,
    REST,
    IMPORT,
    ENEMY,
    ELITE,
    FINAL,
    EXCHANGE,
    REPAIR,
    REPAIR_RESULT,
    MAP,
    PREP,
    HUB,
    THEME,
    GUIDE,
    WEEKLY,
    UNKNOWN
  }

  static final String[] ROUTE = {
    "驻足小憩", "驻足小憩", "天敌", "驻足小憩", "导入数据", "恶徒", "导入数据", "天敌", "恶徒", "驻足小憩", "等价交换", "歧路险阻"
  };
  final Vision v;
  final JSONObject refs;
  boolean splitMap;
  final Map<String, Vision.Patch> loaded = new HashMap<>();
  private final Map<String, Vision.Patch> entryPatches = new HashMap<>();
  private int entryWidth, entryHeight;

  ResearchScreen(Vision vision) throws Exception {
    v = vision;
    try (InputStream in = v.ctx.getAssets().open("research/refs.json")) {
      refs = new JSONObject(Store.read(in));
    }
  }

  Rect bounds(String key) throws Exception {
    JSONArray a = refs.getJSONArray(key);
    return new Rect(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3));
  }

  Vision.Patch patch(String key) throws Exception {
    Vision.Patch p = loaded.get(key);
    if (p == null) {
      try (InputStream in = v.ctx.getAssets().open("research/" + key + ".png")) {
        Bitmap im = BitmapFactory.decodeStream(in);
        p = new Vision.Patch(im);
        im.recycle();
        loaded.put(key, p);
      }
    }
    return p;
  }

  double score(String key, int dx, int dy, int range) throws Exception {
    Rect b = bounds(key);
    Vision.Patch p = patch(key);
    double best = -1;
    for (int y = b.top + dy - range; y <= b.top + dy + range; y++)
      for (int x = b.left + dx - range; x <= b.left + dx + range; x++)
        if (x >= 0 && x + p.w <= 1280 && y >= 0 && y + p.h <= 720)
          best = Math.max(best, p.score(v.pixels, x, y));
    return best;
  }

  private Bitmap pickerFrame;
  private boolean pickerVisible;
  boolean has(String key) throws Exception {
    if(!"swapPick".equals(key))return score(key,0,0,4)>=.80;
    // Both page detection and the inventory reader must accept the same frame.
    if(pickerFrame==v.image)return pickerVisible;
    double mark=score(key,0,0,4);
    boolean found=mark>=.80;
    if(!found&&mark>=.54&&has("mapExit")&&has("map")){
      Rect prompt=new Rect(674,84,952,119);
      found="请选择一个已拥有的奇策进行置换".equals(line(prompt));
    }
    pickerVisible=found;
    pickerFrame=v.image;
    return found;
  }

  Point center(String key) throws Exception {
    Rect b = bounds(key);
    return new Point(b.centerX(), b.centerY());
  }

  Point openBossSlot()throws Exception{
    for(int dx:new int[]{269,179,90,0})if(score("bossSlots",dx,0,3)>.78){
      Point center=center("bossSlots");center.offset(dx,0);return center;
    }
    return null;
  }
  boolean emptyBossSlot() throws Exception {
    // The four plus icons have the same design and appear only in empty character slots.
    for (int dx : new int[] {0, 90, 179, 269}) if (score("bossSlots", dx, 0, 3) > .78) return true;
    return false;
  }

  // A disappearing plus during loading does not prove that a portrait exists.
  int portraitCount(){
    int n=0;
    for(int cx:new int[]{882,972,1061,1151}){
      int detail=0;
      for(int y=423;y<487;y+=3)for(int x=cx-32;x<cx+34;x+=3){
        int a=v.pixels[1280*y+x],b=v.pixels[1280*(y+3)+x];
        if(Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))+
            Math.abs(Color.blue(a)-Color.blue(b))>72)detail++;
      }
      if(detail>=85)n++;
    }
    return n;
  }

  boolean targetBoss() throws Exception {
    return has("bossName") || has("bossPortrait");
  }

  enum Difficulty { NORMAL, OTHER, UNKNOWN }

  Difficulty bossDifficulty() {
    // A selected tab has a dark background. Sample above and below the
    // lettering on all three tabs to reject a dim overlay or moving panel.
    int selected = -1;
    for (int row = 0; row < 3; row++) {
      int dark = 0, light = 0;
      int center = 194 + row * 96;
      for (int y = center - 26; y <= center + 26; y += 52) {
        for (int x = 258; x <= 390; x += 12) {
          int color = v.pixels[y * 1280 + x];
          if (Color.red(color) < 90 && Color.green(color) < 85) dark++;
          if (Color.red(color) > 155 && Color.green(color) > 145) light++;
        }
      }
      if (light >= 18) continue;
      if (dark < 18 || selected >= 0) return Difficulty.UNKNOWN;
      selected = row;
    }
    if (selected < 0) return Difficulty.UNKNOWN;
    return selected == 1 ? Difficulty.NORMAL : Difficulty.OTHER;
  }

  // The reference is a selected (dark) tab. On Easy or Hard, Normal
  // uses dark letters on a pale tab. Compare the glyph contrast in reverse
  // only on this verified boss panel, never on arbitrary screen controls.
  Point normalTab()throws Exception{
    if(!targetBoss()||bossDifficulty()!=Difficulty.OTHER||page()!=Page.BOSS)return null;
    Rect box=bounds("bossDifficulty");
    Vision.Patch ref=patch("bossDifficulty");
    double best=.82;
    Point result=null;
    for(int dy=-8;dy<=8;dy++)for(int dx=-12;dx<=12;dx++){
      int x=box.left+dx,y=box.top+dy;
      double sum=0,squares=0,refSum=0,refSq=0,dot=0;
      int count=0;
      for(int i=0;i<ref.n;i++){
        // Ignore the identical 难度 prefix and both brackets.
        if(ref.x[i]<73||ref.x[i]>=136)continue;
        int c=v.pixels[(y+ref.y[i])*1280+x+ref.x[i]];
        double value=(Color.red(c)+2*Color.green(c)+Color.blue(c))*0.25;
        count++;sum+=value;squares+=value*value;
        refSum+=ref.lum[i];refSq+=ref.lum[i]*ref.lum[i];dot+=value*ref.lum[i];
      }
      if(count<20)continue;
      double spread=squares-sum*sum/count,variance=refSq-refSum*refSum/count;
      if(spread<count*135||variance<count*135||sum<count*110)continue;
      double match=(sum*refSum/count-dot)/Math.sqrt(spread*variance);
      if(match>best){best=match;result=new Point(x+ref.w/2,y+ref.h/2);}
    }
    if(result!=null)return result;
    Rect region=new Rect(box);region.inset(-11,-7);
    for(Ocr.Word word:v.words(region))
      if(Vision.norm(word.text).contains("普通")&&box.contains(word.box.centerX(),word.box.centerY()))
        return new Point(word.box.centerX(),word.box.centerY());
    return line(region).contains("普通")?new Point(box.centerX(),box.centerY()):null;
  }

  int missingCombatSlots(int expected)throws Exception{
    return new ResearchSlots(this).read(expected);
  }

  Vision.Patch scaled(String key)throws Exception{
    if(v.unitX()==1f&&v.unitY()==1f)return patch(key);
    Rect box=bounds(key);
    int width=Math.max(1,Math.round(box.width()*v.unitX())),height=Math.max(1,Math.round(box.height()*v.unitY()));
    String id=key+"@"+width+"x"+height;
    Vision.Patch p=entryPatches.get(id);
    if(p!=null)return p;
    try(InputStream in=v.ctx.getAssets().open("research/"+key+".png")){
      Bitmap a=BitmapFactory.decodeStream(in),b=Bitmap.createScaledBitmap(a,width,height,true);
      p=new Vision.Patch(b);entryPatches.put(id,p);
      if(a!=b)a.recycle();b.recycle();return p;
    }
  }

  private static final Rect ENTRY_BUTTON = new Rect(937, 604, 1276, 710);

  // Battle controls can be anchored independently from the board. Reuse
  // the normal layout first, then find the actual caption near its panel.
  Point control(String key)throws Exception{
    Point exact=entryMark(key);
    boolean action=key.equals("prepareStart")||key.equals("deploy")||key.equals("quick")||key.equals("rosterMark");
    if(exact!=null&&!action)return exact;
    Rect b=bounds(key);
    int edgeX=b.centerX()>640?1280:0,edgeY=b.centerY()>360?720:0;
    Rect area=v.anchored(b,edgeX,edgeY);
    area.union(v.anchored(b,640,360));
    area.inset(-75,-38);
    area.intersect(Vision.ALL);
    float sx=v.unitX(),sy=v.unitY();
    for(float zoom:v.sceneZoom>1?new float[]{1,v.sceneZoom}:new float[]{1}){
      int w=Math.max(1,Math.round(b.width()*sx*zoom)),h=Math.max(1,Math.round(b.height()*sy*zoom));
      String id=key+"@"+w+"x"+h;
      Vision.Patch ref=entryPatches.get(id);
      if(ref==null){
        try(InputStream in=v.ctx.getAssets().open("research/"+key+".png")){
          Bitmap raw=BitmapFactory.decodeStream(in);
          Bitmap sample=Bitmap.createScaledBitmap(raw,w,h,true);
          ref=new Vision.Patch(sample);
          if(raw!=sample)raw.recycle();
          sample.recycle();
          entryPatches.put(id,ref);
        }
      }
      double high=.84;
      Point match=null;
      for(int y=area.top;y<=area.bottom-ref.h;y++)
        for(int x=area.left;x<=area.right-ref.w;x++){
          double score=ref.score(v.pixels,x,y);
          if(score<=.84)continue;
          Point p=new Point(x+ref.w/2,y+ref.h/2);
          Point prior=exact!=null?exact:match;
          if(action&&prior!=null&&(Math.abs(prior.x-p.x)>Math.max(12,ref.w/2)
              ||Math.abs(prior.y-p.y)>Math.max(10,ref.h/2)))
            throw new Exception("研学出现多个相似操作按钮，未点击");
          if(score>high){high=score;match=p;}
        }
      if(match!=null)return exact!=null?GamePanel.stable(match,exact):match;
      if(exact!=null)return exact;
    }
    return exact;
  }

  Point startButton()throws Exception{
    Point hit=control("prepareStart");
    if(hit==null)hit=v.layoutText("开始",new Rect(932,562,1278,716),true);
    if(hit==null)return null;
    int red=0;
    for(int dx=-55;dx<=55;dx+=5)for(int dy=-13;dy<=13;dy+=4){
      int x=hit.x+Math.round(dx*v.unitX()),y=hit.y+Math.round(dy*v.unitY());
      if(!Vision.ALL.contains(x,y))continue;
      int c=v.pixels[1280*y+x],r=c>>16&255;
      if(r>105&&r-(c>>8&255)>37&&r-(c&255)>38)red++;
    }
    return red>=75?hit:null;
  }

  // On a full-bleed screen the title, theme list and start button may follow
  // different edges. Read the individual control in game coordinates.
  private Point entryMark(String key) throws Exception {
    if (v.unitX() == 1f && v.unitY() == 1f) return has(key) ? center(key) : null;
    if (entryWidth != v.viewW || entryHeight != v.viewH) {
      entryPatches.clear();
      entryWidth = v.viewW;
      entryHeight = v.viewH;
    }
    Rect b = bounds(key);
    Vision.Patch p = entryPatches.get(key);
    if (p == null) {
      try (InputStream in = v.ctx.getAssets().open("research/" + key + ".png")) {
        Bitmap original = BitmapFactory.decodeStream(in);
        Bitmap scaled = Bitmap.createScaledBitmap(original, Math.max(1, Math.round(original.getWidth()*v.unitX())),
            Math.max(1, Math.round(original.getHeight()*v.unitY())), true);
        p = new Vision.Patch(scaled);
        if (original != scaled) original.recycle();
        scaled.recycle();
        entryPatches.put(key, p);
      }
    }
    int edgeX = b.centerX() < 640 ? 0 : 1280, edgeY = b.centerY() < 360 ? 0 : 720;
    for (int i = 0; i < 2; i++) {
      Point top = v.anchored(b.left, b.top, i == 0 ? edgeX : 640, i == 0 ? edgeY : 360);
      double best = .82;
      Point hit = null;
      for (int y = Math.max(0, top.y-4); y <= Math.min(720-p.h, top.y+4); y++)
        for (int x = Math.max(0, top.x-4); x <= Math.min(1280-p.w, top.x+4); x++) {
          double score = p.score(v.pixels, x, y);
          if (score > best) { best = score; hit = new Point(x+p.w/2, y+p.h/2); }
        }
      if (hit != null) return hit;
    }
    return has(key) ? center(key) : null;
  }

  Point entryButton(Page page) throws Exception {
    if (page == Page.THEME) {
      Point enter = entryMark("enterTheme");
      return enter != null ? enter : v.layoutText("进入主题", ENTRY_BUTTON, false);
    }
    if (page != Page.HUB) return null;
    Point start = entryMark("hubStart");
    if (start != null && litEntry(start)) return start;
    for (Ocr.Word word : v.words(v.layoutArea(ENTRY_BUTTON))) {
      String name = Vision.norm(word.text);
      if (name.contains("研学启程") || name.contains("继续研学")) {
        Point hit = new Point(word.box.centerX(), word.box.centerY());
        if (litEntry(hit)) return hit;
      }
    }
    for (int pivot : new int[]{1280,640}) {
      Rect area = v.anchored(new Rect(988,632,1233,686), pivot, 720);
      Point hit = new Point(area.centerX(), area.centerY());
      if (litEntry(hit)) {
        String line = line(area);
        if (line.contains("研学启程") || line.contains("继续研学")) return hit;
      }
      if (v.unitX() == 1f) break;
    }
    return null;
  }

  // A rewards panel leaves a dim copy of the start button behind it.
  private boolean litEntry(Point at) {
    int lit = 0;
    for (int dy = -15; dy <= 21; dy += 4)
      for (int dx = -55; dx <= 125; dx += 6) {
        int x = at.x + Math.round(dx * v.unitX()), y = at.y + Math.round(dy * v.unitY());
        if (!Vision.ALL.contains(x,y)) continue;
        int z = v.pixels[y * 1280 + x];
        if (Color.red(z) > 165
            && Color.green(z) > 142
            && Color.red(z) > Color.green(z)
            && Color.green(z) > Color.blue(z)) lit++;
      }
    return lit >= 75;
  }

  Point goldTheme() throws Exception {
    Point art = v.match("researchGoldCard", null);
    if (art != null) return art;
    Point label = entryMark("goldLabel");
    if (label == null) label = v.layoutText("金银纪行", new Rect(0,234,269,394), false);
    if (label == null) return null;
    Point ref = center("goldLabel");
    return new Point(label.x + Math.round((176-ref.x)*v.unitX()),
        label.y + Math.round((305-ref.y)*v.unitY()));
  }

  boolean goldSelected() throws Exception {
    return goldSelected(goldTheme());
  }

  boolean goldSelected(Point art) {
    if (art == null) return false;
    for (int dy = -56; dy <= -50; dy++) {
      int y = art.y + Math.round(dy*v.unitY()), white = 0;
      for (int dx = -76; dx < 72; dx += 4) {
        int x = art.x + Math.round(dx*v.unitX());
        if (!Vision.ALL.contains(x,y)) continue;
        int z = v.pixels[y * 1280 + x];
        if (Color.red(z) > 205 && Color.green(z) > 205 && Color.blue(z) > 195) white++;
      }
      if (white >= 22) return true;
    }
    return false;
  }

  boolean roster() throws Exception {
    return (has("rosterFilters") || has("roster") || has("counter")) && control("rosterMark")!=null;
  }

  boolean mapLit() {
    return mapLit(v.pixels);
  }

  static boolean mapLit(int[] pixels) {
    int bright = 0;
    for (int y = 17; y < 54; y += 2)
      for (int x = 74; x < 133; x += 2) if (Color.green(pixels[1280 * y + x]) > 154) bright++;
    return bright > 16;
  }

  boolean manualBattle() throws Exception {
    return has("manualAuto") || has("standBy");
  }

  // The same dialog frame and tick are also used for short teams and exits.
  // Check its centered rails before running OCR, and keep hit testing separate.
  private boolean dialogRail(int y){
    int gold=0;
    for(int x=464;x<=816;x+=44){
      Point p=v.middle.at(x,y);
      int c=v.pixels[1280*p.y+p.x], red=c>>16&255,green=c>>8&255,blue=c&255;
      if(red>125&&red>green&&red-blue>20&&red-blue<74)gold++;
    }
    return gold>=7;
  }

  private boolean dialogFrame(){
    int dark=0;
    for(int y=256;y<=376;y+=120)for(int x=452;x<=828;x+=94){
      Point p=v.middle.at(x,y);
      int c=v.pixels[1280*p.y+p.x],red=c>>16&255,green=c>>8&255,blue=c&255;
      if(red<70&&green<70&&blue<75&&Math.abs(red-green)<10&&blue>=green)dark++;
    }
    if(dark<9)return false;
    for(int dy=-7;dy<=7;dy++)
      if(dialogRail(217+dy)&&dialogRail(492+dy))return true;
    return false;
  }

  private boolean leaveQuestion()throws Exception{
    Rect prompt=v.anchored(new Rect(504,290,775,346),640,360);
    String expected="是否确认放弃置换";
    if(line(prompt).replace("？","").replace("?","").equals(expected))return true;
    StringBuilder parts=new StringBuilder();
    for(Ocr.Word word:v.words(prompt))parts.append(word.text);
    return Vision.norm(parts.toString()).replace("？","").replace("?","").equals(expected);
  }

  private boolean shortage(boolean modal)throws Exception{
    double score=score("shortTeam",0,0,4);
    if(score>=.80)return true;
    if(!modal||score<.52||leaveTick()==null)return false;
    Rect area=v.anchored(new Rect(435,296,846,334),640,360);
    return line(area).replace("？","").replace("?","").equals("小队尚有空缺是否以此阵容开始战斗");
  }

  // On a cold start the caller backs out to check the lineup. The red
  // confirmation is allowed only after that check, never just for a tick.
  Point teamButton(boolean checked)throws Exception{
    if(!dialogFrame()||!shortage(true))return null;
    Point tick=leaveTick();
    if(tick!=null)return checked?tick:v.middle.at(509,430);
    if(!has("shortTeam"))return null;
    return v.middle.at(checked?778:528,430);
  }

  Point leaveTick()throws Exception{
    Rect area=v.anchored(new Rect(678,376,873,479),640,360);
    Point tick=v.scaledMatch("duigou",area,.75f*v.unitX(),.75f*v.unitY());
    if(tick==null)tick=v.match("duigou",area);
    if(tick==null)return null;
    // Require an enabled red button on both sides of the white check.
    for(int sign:new int[]{-1,1}){
      int x=tick.x+sign*Math.round(40*v.unitX());
      int c=v.pixels[tick.y*1280+x], red=c>>16&255;
      if(red<99||red-(c>>8&255)<46||red-(c&255)<43)return null;
    }
    return tick;
  }

  Page page() throws Exception {
    boolean modal=dialogFrame();
    if(modal && leaveQuestion())return Page.SWAP_LEAVE;
    if (has("success") && has("rollEnd")) return Page.SUCCESS;
    if (has("stats") && has("statsOK")) return Page.STATS;
    if (shortage(modal)) return Page.SHORT_TEAM;
    if (!modal && control("deploy")!=null) return Page.DEPLOY;
    if ((has("battleHud") || has("battlePause") || has("battleRange"))
        && (has("auto") || has("fast") || has("onDuty") || has("autoEnabled") || manualBattle()))
      return Page.BATTLE;
    if (roster()) return Page.ROSTER;
    if (!modal && control("direction")!=null) return Page.DIRECTION;
    if (has("bossPanel") || (has("bossPortrait") && (has("bossSlots") || has("bossAction"))))
      return Page.BOSS;
    if (has("bossList")) return Page.BOSSES;
    if (has("draft") && has("cardOK")) return Page.DRAFT;
    if (has("award")) return Page.AWARD;
    if (has("join")) return Page.JOIN;
    if (modal && score("swapLeave",0,0,5)>.50) return Page.UNKNOWN;
    if (has("swapPick")) return Page.SWAP_PICK;
    if (has("swapPage") && (has("swapPlus") || has("swapDone") || has("swapLeave"))) return Page.SWAP;
    if (has("eventAction")) {
      if (has("rest")) return Page.REST;
      if (has("repair")) return Page.REPAIR;
      if (has("import")) return Page.IMPORT;
      if (has("enemy")) return Page.ENEMY;
      if (has("elite")) return Page.ELITE;
      if (has("finalEvent")) return Page.FINAL;
      if (has("exchange")) return Page.EXCHANGE;
    }
    if (has("repairResult") && !mapLit()) return Page.REPAIR_RESULT;
    if (splitMap || (mapLit() && has("map") && has("mapExit"))) return Page.MAP;
    if(!modal){
      boolean header=control("prep")!=null;
      if(header && has("prepStage"))return Page.PREP;
      // An inset or cropped header must not strand a valid preparation page.
      // Require an independent heading, quick lineup and an enabled start.
      if((header||control("prepStage")!=null) && control("quick")!=null && startButton()!=null)
        return Page.PREP;
    }
    if (entryMark("weekly") != null) return Page.WEEKLY;
    if (entryMark("hub") != null) return Page.HUB;
    if (v.unitX()<.985f || v.unitY()<.985f) {
      for(Ocr.Word w:v.words(new Rect(25,0,318,77)))
        if(Vision.norm(w.text).equals("金银纪行") && entryButton(Page.HUB)!=null) return Page.HUB;
    }
    if (entryMark("theme") != null) return Page.THEME;
    if (entryButton(Page.THEME) != null && goldTheme() != null) return Page.THEME;
    if (has("guide")) return Page.GUIDE;
    return Page.UNKNOWN;
  }

  // Register the current pin, the icon under it and the next icon under the same horizontal
  // translation. Other nodes of the same type are common on adjacent branches.
  static final class Move {
    final int step;
    final Point point;

    Move(int n, int x, int y) {
      step = n;
      point = new Point(x, y);
    }
  }

  Move move() throws Exception {
    return move(ROUTE.length);
  }

  Move openingMove() throws Exception {
    Move aligned = move(1);
    if (aligned != null) return aligned;
    // The starting building and the lit rest stop can settle at a different spacing.
    // Require both in the same viewport and the game's move marker on the rest stop.
    Rect base = bounds("step1-0"), stop = bounds("step1-2"), arrow = bounds("step1-arrow");
    Vision.Patch building = patch("step1-0"), rest = patch("step1-2"), marker = patch("step1-arrow");
    int origin = -1;
    double best = .83;
    for (int x = 0; x <= 1280 - 155 - base.width(); x++) {
      for (int y = base.top - 12; y <= base.top + 12; y++) {
        double score = building.score(v.pixels, x, y);
        if (score > best) { origin = x + base.width() / 2; best = score; }
      }
    }
    if (origin < 0) return null;
    Move first = null;
    best = .81;
    for (int cx = origin + 155; cx <= Math.min(origin + 340, 1280 - stop.width()); cx++) {
      int dx = cx - stop.centerX();
      for (int dy = -18; dy <= 18; dy++) {
        double icon = rest.score(v.pixels, stop.left + dx, stop.top + dy);
        if (icon < .80) continue;
        for (int bob = -10; bob <= 10; bob++) {
          double lit = marker.score(v.pixels, arrow.left + dx, arrow.top + dy + bob);
          double fit = (icon + lit) / 2;
          if (lit > .79 && fit > best) { first = new Move(1, cx, stop.centerY() + dy); best = fit; }
        }
      }
    }
    return first;
  }

  private Move move(int lastStep) throws Exception {
    Move best = null, rejoin = null;
    double quality = .77, rejoinQuality = .83;
    for (int n = 1; n <= lastStep; n++) {
      String id = "step" + n + "-";
      Rect a = bounds(id + "0"), pin = bounds(id + "1"), dest = bounds(id + "2");
      Vision.Patch current = patch(id + "0"), tail = patch(id + "1"), target = patch(id + "2");
      Rect arrow = bounds(id + "arrow");
      Vision.Patch marker = patch(id + "arrow");
      int start = Math.max(-a.left, -dest.left), end = Math.min(1280 - a.right, 1280 - dest.right);
      for (int dx = start; dx <= end; dx++) {
        for (int dy = -2; dy <= 2; dy++) {
          double here = current.score(v.pixels, a.left + dx, a.top + dy);
          if (here < .77) continue;
          double there = target.score(v.pixels, dest.left + dx, dest.top + dy);
          if (there < .77) continue;
          // A manually visited parallel branch may rejoin the recorded route. Only consider
          // its next recorded node when that node also carries the game's live move arrow.
          if (here > .80 && there > .80) {
            double light = -1;
            for (int bob = -9; bob <= 9; bob++)
              light =
                  Math.max(light, marker.score(v.pixels, arrow.left + dx, arrow.top + dy + bob));
            double alt = (here + there + light) / 3;
            if (light > .79 && alt > rejoinQuality) {
              rejoinQuality = alt;
              rejoin = new Move(n, dest.centerX() + dx, dest.centerY() + dy);
            }
          }
          double stem = -1;
          for (int bob = -10; bob <= 10; bob += 2)
            stem = Math.max(stem, tail.score(v.pixels, pin.left + dx, pin.top + dy + bob));
          double fit = (here + there + stem) / 3;
          if (stem > .69 && fit > quality) {
            quality = fit;
            best = new Move(n, dest.centerX() + dx, dest.centerY() + dy);
          }
        }
      }
    }
    return best != null ? best : rejoin;
  }

  String line(Rect area) throws Exception {
    Bitmap b = Bitmap.createBitmap(v.image, area.left, area.top, area.width(), area.height());
    try {
      return Vision.norm(v.ocr.line(b));
    } finally {
      b.recycle();
    }
  }
}
