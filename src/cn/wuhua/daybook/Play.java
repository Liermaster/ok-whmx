package cn.wuhua.daybook;

import static cn.wuhua.daybook.Runner.*;

import android.graphics.*;
import android.os.SystemClock;
import java.util.*;
import org.json.*;

final class Play {
  final Runner r;
  final Vision v;
  final JSONObject p;
  final GameData catalog;

  Play(Runner runner) throws Exception {
    this(runner, new GameData(runner.store));
  }

  Play(Runner runner, GameData catalog) {
    this(runner,catalog,runner.p);
  }

  Play(Runner runner, GameData catalog, JSONObject config) {
    r = runner;
    v = r.v;
    p = config;
    this.catalog = catalog;
  }

  String stamina() throws Exception {
    return stamina(new BattleFavor(r));
  }

  String stamina(BattleFavor gains) throws Exception {
    try {
      return sweepStage(gains);
    } catch (SweepEnergy.Skip e) {
      return "跳过 · " + e.getMessage();
    }
  }

  private String sweepStage(BattleFavor gains) throws Exception {
    String stageKey = catalog.selectedKey(p);
    JSONArray stage = catalog.stages.optJSONArray(catalog.index(stageKey));
    if (stage == null) throw new Exception("所选关卡未开放或已下架，请重新选择刷取目标");
    if (!catalog.selectionCurrent(p, stage)) throw new Exception("活动期次、消耗或掉落已变，请重新选择刷取目标");
    String name=stage.getString(2);
    boolean event="活动限时".equals(stage.getString(0));
    SweepEnergy energy=openSweep(stageKey,stage);
    gains.preview();
    int requested = p.optInt("runs", 1);
    SweepChoice choice=chooseSweep(energy,requested);
    int batches=choice.count;
    Point ok=choice.ok;
    if (event) {
      GameData latest = new GameData(r.store);
      JSONArray selected = latest.stages.optJSONArray(latest.index(stageKey));
      if (!latest.selectionCurrent(p, selected)
          || !latest.selectionRevision(selected).equals(catalog.selectionRevision(stage)))
        throw new Exception("所选活动或掉落已更新，需要重选目标");
    }
    r.progress("提交 " + name + " 速通 " + batches + " 次");
    MaterialLedger income;
    long epoch=r.svc.focusEpoch;
    for(int handoff=0;;handoff++){
      try{
        income=r.change(ok,"速通 · "+name,MaterialLedger.drops(stage,batches),null,choice.evidence);
        break;
      }catch(FrameGuard.NotSent veto){
        if(handoff>=3)throw veto;
        r.sleep(315);r.watch();
        if(epoch!=r.svc.focusEpoch||sweepDialog()==null||SweepNotice.read(r)!=null||SweepEnergy.shortagePrompt(r)!=null)throw veto;
        SweepPreview now=SweepPreview.locate(r);
        if(now==null||now.digits(v,now.counter)!=batches||
            !energy.agrees(now.digits(v,now.before),now.digits(v,now.after),batches))throw veto;
        Point rechecked=now.ok(r);
        if(!ScreenGeometry.close(ok,rechecked,5))throw veto;
        choice=new SweepChoice(rechecked,batches,now);ok=rechecked;
        r.log("速通 · 首次提交未发出，次数与消耗复核一致");
      }
    }
    gains.submitted();
    awaitSweepResult(name,batches,gains,income);
    return name + "，已结算 " + batches + " 次";
  }

  static final class SweepChoice{
    final Point ok;
    final int count;
    final Point[] evidence;
    SweepChoice(Point ok,int count,SweepPreview preview){
      this.ok=ok;this.count=count;
      evidence=new Point[]{center(preview.counter),center(preview.before),center(preview.after)};
    }
    private static Point center(Rect box){return new Point(box.centerX(),box.centerY());}
  }

  SweepChoice chooseSweep(SweepEnergy energy,int requested)throws Exception{
    if(requested<0)throw new Exception("速通次数配置无效");
    boolean all=requested==0,sent=false;
    int limit=energy.runLimit(requested),prior=-1,adjusted=-1,missing=0,steps=0;
    int atMax=-1,maxTries=0;
    long epoch=r.svc.focusEpoch,previewVersion=-1;
    long next=0, started=r.elapsed();
    while(r.elapsed()-started<60000 && missing<12){
      r.watch();
      if(SweepEnergy.shortagePrompt(r)!=null)throw new SweepEnergy.Skip("游戏提示可用体力不足");
      if(r.svc.focusEpoch!=epoch)throw new DailyService.ScreenChanged();
      if(r.elapsed()<next){r.sleep(120);continue;}
      if(previewVersion!=v.layoutVersion){prior=-1;previewVersion=v.layoutVersion;}
      if(sweepDialog()==null){missing++;prior=-1;continue;}
      if(all&&!sent){
        Point largest=SweepPreview.largest(r);
        if(largest==null){missing++;continue;}
        if(++maxTries>3)throw new Exception("最大按钮持续变化，未提交速通");
        SweepPreview beforeMax=SweepPreview.locate(r);
        atMax=beforeMax==null?-1:beforeMax.digits(v,beforeMax.counter);
        r.progress("用尽可用体力 · 选择最大次数");
        r.navigationDeferred=false;
        r.checkedNavigate(largest);
        if(r.navigationDeferred){prior=-1;next=r.elapsed()+260;continue;}
        sent=true;missing=0;next=r.elapsed()+700;
        continue;
      }
      SweepPreview layout=SweepPreview.locate(r);
      int n=layout==null?-1:layout.digits(v,layout.counter);
      if(n<1){missing++;prior=-1;continue;}
      int before=layout.digits(v,layout.before),after=layout.digits(v,layout.after);
      if(!energy.agrees(before,after,n)){
        if(missing==0)r.log("速通复核 · 战前 "+energy.balance()+"，单次 "+energy.cost()+"，预览 "+before+" → "+after+"，次数 "+n);
        missing++;prior=-1;continue;
      }
      if(n!=prior){prior=n;continue;}
      if(n==limit || (all&&energy.cost()==0)||acceptGameLimit(all&&sent,atMax,n,limit)){
        Point ok=layout.ok(r);
        if(ok!=null)return new SweepChoice(ok,n,layout);
        missing++;continue;
      }
      // Never retry a missed Max by blindly incrementing or decrementing.
      if(all || n==adjusted || ++steps>24){missing++;continue;}
      adjusted=n;prior=-1;missing=0;
      r.navigationDeferred=false;
      r.progress("速通预览 · 已选 "+n+" 次，目标 "+limit+" 次");
      r.checkedNavigate(n>limit?layout.minus:layout.plus);
      if(r.navigationDeferred)adjusted=-1;
      next=r.elapsed()+900;
    }
    throw new Exception("速通"+(all?"最大次数":"次数")+"与体力预览未能核实，未提交速通");
  }

  // Do not accept an unchanged one-run preview as proof that Max worked.
  static boolean acceptGameLimit(boolean selected,int before,int now,int affordable){
    return selected&&now>0&&now<affordable&&now>Math.max(1,before);
  }

  private Point sweepDialog()throws Exception{return r.first(ALL,"@sweepDialog","@sutong_dialog","速通战斗");}

  Point trainingFamily(String type,String menu)throws Exception{
    Rect area=v.anchored(new Rect(245,63,1278,645),1280,360);
    for(Ocr.Word w:v.words(area)){
      String row=SweepTarget.clean(w.text);
      if(row.contains(SweepTarget.clean(type))||row.contains("考核材料"+menu))return GameReader.center(w);
    }
    return null;
  }

  // This helper ends at the preview. The portrait reader cannot reach the submit path.
  SweepEnergy openSweep(String stageKey,JSONArray stage)throws Exception{
    String path = stage.getString(1), name = stage.getString(2);
    String[] pathParts = path.split("／");
    String[] parts = name.split("·", 2);
    String type = parts[0];
    String num = parts.length > 1 ? parts[1].replaceAll("（.*", "") : "";
    boolean event = "活动限时".equals(stage.getString(0));
    JSONObject known = event ? Discovery.group(Discovery.layer(r.store,"seen"),"stages").optJSONObject(stageKey) : null;
    if (known!=null && (!known.optBoolean("verified") || !known.optString("edition").equals(catalog.editions.get(pathParts[0])))) known=null;
    String mapTitle=known==null ? pathParts[pathParts.length-1] : known.optString("mapTitle",pathParts[pathParts.length-1]);
    boolean training = !event && path.startsWith("演训");
    SweepEnergy energy = new SweepEnergy(r, stage.getInt(3));
    r.watch();
    energy.checkHome();
    if (training) {
      Runner.ScreenButton begin = () -> {
        Point ticket = r.tpl("sweepTrainingTicket");
        return ticket != null ? ticket : r.first(ALL,"@yx_ksxl","开始训练");
      };
      Rect sidebar = v.anchored(new Rect(0,64,233,695),0,0);
      Runner.ScreenButton group = () -> r.exact(pathParts[2],sidebar);
      String menu = type.replace("的进阶", "").replace("共振场域", "场域");
      Runner.ScreenButton category = () -> {
        if (menu.equals("轻锐")) {
          Point icon = r.tpl("sweepLightClass");
          if (icon != null) return icon;
        }
        return r.first(sidebar, "=" + menu, menu);
      };
      r.openPage("演训", () -> r.homeScreen() ? r.first(ALL,"@homeField","@yanxun","=演训") : null, begin, 30000);
      r.openPage("基础训练", begin, () -> r.first(new Rect(3,2,225,66),"=基础训练"), 30000);
      r.openPage("训练类别 " + menu, group, category, 25000);
      if(type.endsWith("的进阶")){
        // The class rail is visible while another class is still selected.
        // Confirm the right-hand stage family, not just this menu entry.
        r.openPage(menu+"考核材料",()->{
          if(r.first(new Rect(3,2,225,66),"=基础训练")==null)return null;
          return category.read();
        },()->trainingFamily(type,menu),25000);
      }else r.navigate(category.read());
    } else if (!event && path.startsWith("执行")) {
      String chapter = name.equals("实验室") ? "塞北" : type;
      new SweepRegion(r).open(chapter, name);
    } else {
      openEvent(pathParts,mapTitle);
      String tab = known == null ? "" : known.optString("tab");
      if (tab.isEmpty() && parts.length > 1) tab = type;
      if (!tab.isEmpty()) {
        r.watch();
        GameReader.Screen map = new GameReader.Screen(v.words(ALL));
        if (map.node(name) == null) {
          Point category = GameReader.center(MenuText.word(EventLayout.mapTabs(map),tab,Collections.singleton(tab)));
          if (category==null && known!=null && !known.optString("tab").isEmpty())
            category = r.exact(tab,new Rect(210,564,1070,690));
          if (category != null) { r.navigate(category); r.sleep(400); }
        }
      }
    }
    Runner.ScreenButton preparation = () ->
        r.first(new Rect(4, 4, 450, 72), "战前准备", "战斗准备") == null ? null
            : stageText(name, type, num, training, true, event);
    Set<String> positions = new HashSet<>();
    boolean sweepLeft = true;
    for (int i = 0; ; i++) {
      r.watch();
      if (preparation.read() != null) break;
      Point target = stageText(name, type, num, training, false, event);
      if (target != null) {
        openSweepCard(name,type,num,training,event,mapTitle,preparation);
        break;
      }
      if (event) {
        GameReader.Screen map = new GameReader.Screen(v.words(ALL));
        TreeMap<String,Integer> cards = new TreeMap<>();
        for (String node : map.stageLabels()) cards.put(node,map.node(node).box.centerX()/32);
        if (!positions.add(cards.toString()) || i == 24) {
          if (!sweepLeft) throw new Exception("当前活动分类没有找到" + name);
          sweepLeft=false; positions.clear();
        }
        if (i>=48) throw new Exception("未确认活动关卡" + name);
        if (sweepLeft) r.listSwipe(()->r.menu(new Rect(65,5,915,80),mapTitle)!=null&&preparation.read()==null,960,385,320,385); else r.listSwipe(()->r.menu(new Rect(65,5,915,80),mapTitle)!=null&&preparation.read()==null,320,385,960,385);
      } else {
        if (i>=10) throw new Exception("当前分类未找到可进入的「"+name+"」，请核对开放和解锁状态");
        Runner.PageProof sameMap=()->preparation.read()==null&&(training&&type.endsWith("的进阶")?
            trainingFamily(type,type.replace("的进阶",""))!=null:
            r.first(new Rect(0,0,744,164),type,"演训","基础训练","资源","战斗")!=null);
        if(i<5)r.listSwipe(sameMap,1000,385,260,385);else r.listSwipe(sameMap,270,385,1030,385);
      }
      r.sleep(320);
    }
    r.log("页面已确认 · " + name);
    r.progress("核对" + name + "的体力和消耗");
    long loadUntil=r.elapsed()+16000;
    int unconfirmedTitle=0;
    while (true) {
      r.watch();
      if (preparation.read() == null) {
        energy.interrupted();
        if (r.first(new Rect(4,4,450,72),"战前准备","战斗准备") != null && ++unconfirmedTitle >= 8)
          throw new Exception("持续未能核对「"+name+"」的战前关名，未提交速通");
      } else {
        unconfirmedTitle=0;
        if (energy.costIcon()!=null && energy.ready()) break;
      }
      if (r.elapsed()>=loadUntil)
        throw new Exception("持续未能核对「"+name+"」的战前关名与单次消耗，未提交速通");
      r.sleep(250);
    }
    if (event) verifyEventStage(stage, pathParts, name, energy);
    final long previewEpoch=r.svc.focusEpoch;
    final SweepEnergy[] verified={energy.verifiedCopy()};
    Runner.ScreenButton preview = this::sweepDialog;
    Runner.ScreenButton insufficient = () -> SweepEnergy.shortagePrompt(r);
    r.openPage("速通预览",
        () -> {
          if (preparation.read() == null) { energy.interrupted(); return null; }
          if(!energy.ready())return null;
          Point button=r.first(BOTTOM, "@sutong", "@st", "=速通");
          if(button!=null)verified[0]=energy.verifiedCopy();
          return button;
        },
        () -> insufficient.read() != null ? new Point() : preview.read());
    if (insufficient.read() != null) throw new SweepEnergy.Skip("游戏提示可用体力不足");
    if(previewEpoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
    return verified[0];
  }

  void awaitSweepResult(String name, int batches) throws Exception {
    awaitSweepResult(name,batches,null);
  }

  void awaitSweepResult(String name,int batches,BattleFavor gains)throws Exception{
    awaitSweepResult(name,batches,gains,null);
  }
  private void awaitSweepResult(String name,int batches,BattleFavor gains,MaterialLedger receipt)throws Exception{
    boolean continued = false;
    int blocked=0;
    long epoch=r.svc.focusEpoch;
    r.progress("等待 " + name + " 速通结算");
    ActionWindow waiting=new ActionWindow(r,60000);
    while (true) {
      waiting.check("速通结算，未重复提交");
      r.shot();
      r.svc.check(r.token);
      // Never interpret a network dialog as an active result or confirmation.
      if(r.connection.hold(r))continue;
      SweepNotice notice = SweepNotice.read(r);
      if (notice != null) {
        if (notice.shortage || (notice.purchase && SweepEnergy.shortagePrompt(r) != null))
          throw new SweepEnergy.Skip("游戏提示可用体力不足");
        if (notice.purchase) throw new Exception("速通弹窗内容未确认 · 游戏提示购买或补充活力");
        if (notice.affinityFull && !continued) {
          if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
          try{r.checkedTouch(notice.proceed);}
          catch(FrameGuard.NotSent veto){
            r.svc.check(r.token);
            if(++blocked>=5)throw veto;
            r.progress("好感提示还在展开，重新核对内容和按钮");
            r.sleep(360);continue;
          }
          continued = true;
          r.log("清体力 · 部分器者好感已满，已确认继续 " + name + " " + batches + " 次");
          r.progress("已确认好感提示，等待速通结算");
        }
        continue;
      }
      if (SweepResult.visible(r)) {
        SweepResult.leave(r,gains,receipt);
        return;
      }
      if (SweepEnergy.shortagePrompt(r) != null) throw new SweepEnergy.Skip("游戏提示可用体力不足");
      if (p.optBoolean("popups", true)) r.closeNotice();
    }
  }

  void openEvent(String[] path) throws Exception {
    openEvent(path,path[path.length-1]);
  }

  private void openEvent(String[] path,String mapTitle) throws Exception {
    String event = path[0];
    Rect title = new Rect(65, 5, 915, 80);
    r.openPage(
        event,
        () -> {
          if (!r.homeScreen()) return null;
          Point entry = HomeBanners.entry(r.store, v.pixels, event);
          if (entry != null) return entry;
          HomeBanners layout = HomeBanners.locate(v.pixels);
          Rect area =
              layout == null
                  ? new Rect(4, 82, 239, 292)
                  : new Rect(4, layout.top, 239, layout.bottom + 2);
          if (event.equals("山河育灵")) entry = v.match("shyl", area);
          return entry != null ? entry : r.menu(area, event, catalog.eventStatus.keySet());
        },
        () -> r.menu(title, event, catalog.eventStatus.keySet()), 30000);
    if (path.length < 2) return;
    String branch = path[1];
    Set<String> branches = new HashSet<>();
    for (int i = 0; i < catalog.stages.length(); i++) {
      String[] route = catalog.stages.getJSONArray(i).getString(1).split("／");
      if (route.length > 1 && route[0].equals(event)) branches.add(route[1]);
    }
    r.openPage(
        branch,
        () -> {
          if (r.menu(title, event, catalog.eventStatus.keySet()) == null) return null;
          if (event.equals("山河育灵") && branch.equals("持正护法")) {
            Point hit = r.tpl("branchShanheLabel");
            if (hit != null) return hit;
          }
          return r.menu(new Rect(7, 77, 1274, 703), branch, branches);
        },
        () -> r.menu(title, mapTitle), 30000);
  }

  void verifyEventStage(JSONArray row, String[] path, String name) throws Exception {
    verifyEventStage(row, path, name, new SweepEnergy(r, row.getInt(3)));
  }

  private void verifyEventStage(JSONArray row, String[] path, String name, SweepEnergy energy) throws Exception {
    GameReader reader = new GameReader(r);
    reader.event = path[0];
    reader.section = path.length > 1 ? path[1] : "";
    r.openPage(
        name + "物资奖励",
        () -> {
          GameReader.Screen screen = sweepPreparation();
          if (!screen.preparation() || screen.prep()
              || stageText(name, "", "", false, true, true) == null) return null;
          return reader.rewardTab(screen);
        },
        () -> {
          GameReader.Screen current = sweepPreparation();
          if (!current.prep()) return null;
          if (stageText(name, "", "", false, true, true) == null) {
            for (Ocr.Word word : v.words(new Rect(0,50,665,180))) {
              String other = GameReader.Screen.stageName(word.text);
              if (!other.isEmpty() && !other.equals(name))
                throw new Exception("战前页显示 " + other + "，与目标 " + name + " 不符");
            }
            return null;
          }
          return new Point();
        });
    String prev = "";
    String missing = "待确认连续两帧读数";
    long readableSince = 0;
    while (true) {
      r.watch();
      GameReader.Screen screen = sweepPreparation();
      if (!screen.prep() || stageText(name, "", "", false, true, true) == null) {
        prev = "";
        readableSince = 0;
        continue;
      }
      long now = r.elapsed();
      if (readableSince == 0) readableSince = now;
      if (now - readableSince >= 6000) throw new Exception(name + " · " + missing + "，已跳过刷取");
      int cost = EventLayout.cost(screen);
      if (cost < 0) cost = energy.stageCost(energy.costIcon());
      JSONObject seen = reader.readStage(screen, v.pixels, name, cost);
      if (seen == null) {
        prev = "";
        missing = cost < 0 ? "体力消耗未读清" : "固定或随机掉落未读清";
        continue;
      }
      if (prev.equals(seen.toString())) {
        if (reader.epoch != r.svc.focusEpoch) throw new Exception("核对物资奖励时游戏窗口已切换");
        Discovery.remember(r.store, "stages", GameData.key(row), seen);
        if (!GameData.matchesReading(row, seen)) throw new Exception("当前战前页的消耗或掉落已有变化，已更新，请重选目标");
        return;
      }
      prev = seen.toString();
      missing = "两帧消耗或掉落不一致";
    }
  }

  GameReader.Screen sweepPreparation() throws Exception {
    GameReader.Screen screen = new GameReader.Screen(v.words(ALL));
    if (screen.prep() || EventLayout.prepTitle(screen).isEmpty()) return screen;
    List<Ocr.Word> words = new ArrayList<>(screen.words);
    if (!screen.preparation()) words.addAll(v.words(new Rect(962, 612, 1092, 701)));
    if (screen.exact("固定", 38, 300, 111, 450) == null)
      words.addAll(v.words(new Rect(37, 313, 113, 423)));
    if (screen.exact("随机", 38, 465, 111, 590) == null)
      words.addAll(v.words(new Rect(37, 467, 113, 575)));
    return new GameReader.Screen(words);
  }

  Point stageText(
      String name, String type, String num, boolean training, boolean prep, boolean event)
      throws Exception {
    return stageText(name,type,num,training,prep,event,0);
  }

  private Point stageText(String name,String type,String num,boolean training,boolean prep,
                          boolean event,int attempt) throws Exception {
    Rect area = prep ? v.layoutArea(new Rect(0,50,665,180)) : ALL;
    if (event) {
      GameReader.Screen page = new GameReader.Screen(v.words(area));
      if (!prep) {
        Ocr.Word node=page.node(name);
        if (node!=null) {
          Point body=EventMaps.cardPoint(node,attempt,v);
          return body!=null ? body : GameReader.center(node);
        }
      }
      Set<String> names = new HashSet<>();
      for (int i = 0; i < catalog.stages.length(); i++) {
        JSONArray row = catalog.stages.getJSONArray(i);
        if ("活动限时".equals(row.getString(0))) names.add(row.getString(2));
      }
      List<Ocr.Word> labels = new ArrayList<>();
      for (Ocr.Word w : page.words) {
        if (!prep && !GameReader.Screen.inside(w,10,76,1270,580)) continue;
        String parsed = GameReader.Screen.stageName(w.text);
        labels.add(parsed.isEmpty() ? w : new Ocr.Word(parsed, w.box));
      }
      Ocr.Word match = MenuText.word(labels, name, names);
      return match == null ? null : new Point(match.box.centerX(), match.box.centerY());
    }
    if (training) {
      int paren=name.indexOf('（');
      if (paren<0 || !num.matches("[0-9]{1,2}")) return null;
      if (!prep) area = new Rect(v.anchored(232,0,0,0).x,76,1279,655);
      return SweepTarget.training(v.words(area),type,num,name.substring(paren+1,name.length()-1),
          prep,v.unitY(),attempt);
    }
    return SweepRegion.label(v, name, prep ? area : SweepRegion.panel(v));
  }

  private void openSweepCard(String name,String type,String num,boolean training,boolean event,
                             String mapTitle,Runner.ScreenButton preparation) throws Exception {
    int attempts=0;
    long until=r.elapsed()+25000, nextTap=0;
    while (r.elapsed()<until) {
      r.watch();
      if (preparation.read()!=null) return;
      if (r.elapsed()<nextTap) continue;
      if (r.first(new Rect(4,4,450,72),"战前准备","战斗准备")!=null) continue;
      if (event && r.menu(new Rect(65,5,915,80),mapTitle)==null) continue;
      Point target=stageText(name,type,num,training,false,event,attempts);
      if (target==null) continue;
      if (attempts>0) {
        Point enter=r.first(new Rect(644,384,1279,707),"=进入关卡","=作战准备");
        if (enter!=null) target=enter;
      }
      if (attempts>=5) break;
      r.navigate(target);
      if(r.navigationDeferred){nextTap=r.elapsed()+310;continue;}
      r.log("刷关 · 已点「"+name+"」第 "+(++attempts)+" 次，等待战前核对");
      nextTap=r.elapsed()+1300;
    }
    throw new Exception("未进入所选关卡「"+name+"」的战前页，请核对开放和解锁状态");
  }

  private boolean inCatRoom(int room) throws Exception {
    return CompanyDoors.title(r,room)!=null;
  }

  String cats() throws Exception {
    r.svc.lookingForCats=true;
    try{return searchCats();}
    finally{r.svc.lookingForCats=false;}
  }

  static boolean catTimedOut(long now,long sinceCatch){return now-sinceCatch>=180000L;}

  private String searchCats() throws Exception {
    JSONArray points = new JSONArray(Store.read(r.svc.getAssets().open("cats.json")));
    String[] rooms = CompanyDoors.NAMES;
    Map<String, List<CatFinder.Sprite>> sprites = new HashMap<>();
    CatFace restingFace = new CatFace(r.svc);
    CatCoil curledTail = new CatCoil(r.svc);
    CatFinder[] finders = new CatFinder[rooms.length];
    for (int i = 0; i < rooms.length; i++)
      finders[i] = new CatFinder(r.svc, rooms[i], points, sprites, restingFace, curledTail);
    r.company();
    int count = 0;
    int[] emptySweeps = new int[rooms.length];
    int workshopVisits = 0;
    // The three-minute budget starts over only on a confirmed reward.
    long sinceCatch=r.elapsed();
    search: while (count < 3) {
      r.progress("查看四个门牌 · 已抓 " + count + " 只");
      CompanyDoors doors;
      int lastRoom = -1, clearFrames = 0;
      long clearSince = 0, scanStart=r.elapsed();
      boolean logged=false;
      String state="等待公司总览";
      Point lastSign=null;
      while (true) {
        r.watch();
        long waiting=r.elapsed()-scanStart;
        if(waiting>=20000) throw new Exception("抓猫门牌未确认 · "+state+"，已抓 "+count+" 只");
        if(catTimedOut(r.elapsed(),sinceCatch)) throw new Exception("抓猫 · 已抓 "+count+" 只，未确认下一只结算");
        if(!logged&&waiting>=6000&&clearFrames==0){
          logged=true;
          r.log("抓猫 · "+state+"，重新核对门牌");
        }
        if (!r.companyOverview()) {
          state="等待公司总览";
          clearFrames = 0;
          lastRoom = -1;
          // If the previous navigation didn't leave the room, recover using its own back button.
          if (r.has("officeRoomLight") || r.has("officeRoomTitle") || r.has("workshopRoomTitle")
              || r.has("hallRoomTitle") || r.has("teaRoomMark") || r.rewardVisible())
            r.company();
          continue;
        }
        if (r.first(ALL, "今日抓猫次数已用尽", "今日寻猫次数已用尽", "今日抓猫次数0", "今日抓猫已完成") != null)
          return "跳过 · 今日抓猫次数已用完";
        doors = CompanyDoors.read(v);
        state="门牌 "+doors.seen+"/4，确认无爪 "+doors.clear+"/4";
        Point sign=doors.marked>=0 ? doors.entry[doors.marked] : null;
        if (sign!=null && doors.marked==lastRoom && lastSign!=null &&
            Math.abs(lastSign.x-sign.x)<=10 && Math.abs(lastSign.y-sign.y)<=10) break;
        lastSign=sign;
        lastRoom = doors.marked;
        if (doors.pawState()!=TargetLocator.State.ABSENT) { clearFrames = 0; continue; }
        if (clearFrames++ == 0) clearSince = r.elapsed();
        if (clearFrames >= 4 && r.elapsed() - clearSince >= 6500) {
          return count > 0 ? "已抓 " + count + " 只，四个门牌已无猫爪" : "跳过 · 四个门牌均无猫爪";
        }
      }
      int room = doors.marked;
      r.log("抓猫 · 识别到" + rooms[room] + "门牌猫爪");
      long epoch = r.svc.focusEpoch;
      Point entry = doors.entry[room];
      r.checkedNavigate(entry);
      CatFinder finder = finders[room];
      finder.resetView();
      boolean inRoom = false;
      long nextEntry = r.elapsed() + 1800, entryLimit=r.elapsed()+16000;
      int entryTaps=1;
      while (!inRoom) {
        r.svc.check(r.token);
        if (epoch != r.svc.focusEpoch) throw new DailyService.ScreenChanged();
        r.catShot();
        inRoom = inCatRoom(room);
        if (!inRoom && r.elapsed() >= entryLimit)
          throw new Exception("抓猫 · 未确认进入"+rooms[room]+"，已点击门牌 "+entryTaps+" 次");
        if (!inRoom && r.elapsed() >= nextEntry) {
          if (r.companyOverview()) {
            CompanyDoors current = CompanyDoors.read(v);
            if (current.marked != room) continue search;
            if(entryTaps<3){
              r.navigate(current.entry[room]);
              entryTaps++;
            }
          }
          else {
            for (int other=0; other<rooms.length; other++)
              if (other!=room && inCatRoom(other)) { r.company(); continue search; }
          }
          nextEntry = r.elapsed() + 1800;
        }
      }
      boolean workshop = room == 1;
      // Inspect the very frame that confirmed entry, before HUD updates or stream validation.
      Point entryCat=room==0?finder.windowCat(v):null;
      if(room==0 && entryCat==null)entryCat=finder.underDeskCat(v.pixels);
      if (workshop) entryCat = finder.shelfCat(v);
      if (room == 2) {
        entryCat = CatLookout.planterCat(v);
        if (entryCat==null) entryCat=finder.locate(v,r.svc.frameUptime);
      }
      if (room == 3) entryCat = finder.teaCat(v);
      boolean entryTap = r.tapCat(finder, entryCat);
      r.log("抓猫 · 已进入" + rooms[room] + (entryTap ?
          (finder.foundAtWindow()?"，已点击窗台猫身":finder.foundAtBoard()?"，已点击棋盘旁猫身":finder.foundAtEdge()?"，已点击下沿猫身":"，已点击猫身") : "，定位猫身"));
      boolean patrol = workshop || room == 0;
      CatPan pan = room <= 2 ? new CatPan(workshop, workshop ? workshopVisits++ : 0, patrol) : null;
      boolean hit = false;
      int preferredWait = emptySweeps[room] == 0 ? 60 : 90;
      for (int side = 0; !hit; side++) {
        CatLookout lookout = CatLookout.applies(room) ? new CatLookout(room) : null;
        int dwellSeconds = lookout != null && side > 0 ? 3 : preferredWait;
        boolean held = false;
        if (side > 0) {
          r.watch();
          if (catReward()) { hit = true; break; }
          if (!inCatRoom(room)) {
            if (!r.companyOverview()) r.company();
            continue search;
          }
          if (pan != null) {
            pan.observe(v);
            String result = pan.finishStep();
            if (!result.isEmpty()) r.log("抓猫 · " + rooms[room] + " · " + result);
          }
          if (pan != null ? pan.complete() : side >= 1) {
            emptySweeps[room] = 1;
            r.progress("重新核对" + rooms[room] + "门牌猫爪");
            r.company();
            continue search;
          }
          if (patrol) {
            // The previous wait may have ended just as a cat emerged.
            r.catShot();
            if(CatLetter.likely(r)&&catReward()){hit=true;break;}
            Point late=finder.locate(v,r.svc.frameUptime);
            if(late!=null){
              held=true;
              entryTap=r.tapCat(finder,late);
              if(entryTap&&finder.foundAtWindow())r.log("抓猫 · 办公室窗台已点击猫身，等待感谢信");
            }
          }
          if (pan != null && !held) pan.drag(r, rooms[room]);
        }
        if (side > 0 && !held) {
          finder.resetView(patrol);
          r.catShot();
        }
        if (patrol) dwellSeconds=held?6:pan.dwell();
        String view = pan == null ? "" : side == 0 ? (patrol || lookout == null ? " · 当前视野" : " · 指定守候视角") : " · " + pan.directionLabel();
        if(patrol)view=" · 第 "+pan.circuit()+" 轮"+(held?" · 复查猫位":view);
        boolean office = finder.cover != null;
        Point fixture = office ? finder.cover.anchor(v) : null;
        if (fixture != null) pan.noteCover(fixture.x);
        long anchorRetry = SystemClock.uptimeMillis() + 1000;
        boolean monitors = office && finder.deskJump.anchor(v.pixels);
        String watching = monitors ? " · 守候模拟仪跳猫" : " · 等猫";
        String label = rooms[room] + view + (fixture == null ? watching
            : monitors ? " · 守候模拟仪和共振场域" : " · 守候共振场域两侧");
        r.progress(!patrol && lookout != null && side == 0 ? rooms[room] + " · 清理视野并定位"
            : label + " 0/" + dwellSeconds + " 秒");
        CatWatch observation = new CatWatch(dwellSeconds);
        int stepSeconds=patrol?2:10, nextUpdate=stepSeconds;
        long nextRoomCheck = SystemClock.uptimeMillis() + 4000;
        boolean roomReady = true;
        if(room==2&&side==0&&!entryTap)r.progress("博览厅 · 检查登记桌和展柜后高台");
        boolean awaitingLetter = (side == 0 || held) && entryTap;
        if (awaitingLetter) r.progress(rooms[room] + " · 已点击猫身，等待感谢信");
        long firstTapAt = awaitingLetter ? SystemClock.uptimeMillis() : 0;
        long nextPlanterTap = firstTapAt + 450;
        long nextLetterCheck = 0;
        boolean firstFrame = true;
        do {
          r.svc.check(r.token);
          if (epoch != r.svc.focusEpoch) throw new DailyService.ScreenChanged();
          if(catTimedOut(r.elapsed(),sinceCatch))
            throw new Exception("抓猫 · "+rooms[room]+"未确认结算，已抓 "+count+" 只");
          boolean reuse = firstFrame && !awaitingLetter && SystemClock.uptimeMillis() - r.svc.frameUptime < 110;
          firstFrame = false;
          int beforeNetwork=r.connection.recoveries;
          if (!reuse) r.catShot();
          if(beforeNetwork!=r.connection.recoveries){
            roomReady=false;observation.interrupted();
          }
          if (!roomReady || SystemClock.uptimeMillis() >= nextRoomCheck) {
            nextRoomCheck = SystemClock.uptimeMillis() + 4000;
            roomReady = inCatRoom(room);
            if (!roomReady) {
              if (catReward()) { hit = true; break; }
              if (r.companyOverview()) continue search;
              if (r.companyReturn() != null) { r.company(); continue search; }
              observation.interrupted();
              continue;
            }
            // OCR used for the room check can outlive a moving target. Read a fresh frame.
            if (SystemClock.uptimeMillis() - r.svc.frameUptime >= 120) continue;
          }
          if (observation.seconds() >= nextUpdate) {
            r.progress(observation.complete() ? rooms[room] + " · 核对剩余猫位"
                : label + " " + observation.seconds() + "/" + observation.limitSeconds() + " 秒");
            nextUpdate = observation.seconds() + stepSeconds;
          }
          // While a tap is pending the next frame may already be the letter or a moving cat.
          if(CatLetter.likely(r)&&catReward()){hit=true;break;}
          boolean realign = awaitingLetter && room == 2 && side == 0 && observation.seconds()>=8
              && SystemClock.uptimeMillis() - firstTapAt >= 1600;
          if (realign && lookout.prepare(r, finder, true)) {
            observation.interrupted();
            continue;
          }
          if (realign && lookout.unavailable() && observation.seconds() >= 3) break;
          Point cat = room == 2 && SystemClock.uptimeMillis() >= nextPlanterTap ? CatLookout.planterCat(v) : null;
          if (cat == null) cat = finder.locate(v, r.svc.frameUptime);
          if (cat == null) {
            finder.track.reset();
            // A known jump may already be past its safe phase. Observe the
            // next frame immediately instead of panning or closing a bubble.
            if(finder.deskJump!=null&&finder.deskJump.matched&&
                SystemClock.uptimeMillis()-r.svc.frameUptime>=165){
              observation.frame(r.svc.frameUptime);continue;
            }
            if (!awaitingLetter && lookout != null && !CatLetter.likely(r)) {
              // Keep the entry view long enough for the desk jump and the
              // cabinet peek before panning away to the window planter.
              if (lookout.prepare(r, finder, !patrol && side == 0 && observation.seconds()>=8)) {
                observation.interrupted();
                continue;
              }
              if (lookout.unavailable() && observation.seconds() >= 3) break;
            }
            observation.frame(r.svc.frameUptime);
            if (office && !finder.cover.active() && SystemClock.uptimeMillis() >= anchorRetry) {
              Point landmark = finder.cover.anchor(v);
              anchorRetry = SystemClock.uptimeMillis() + 1000;
              if (landmark != null) {
                pan.noteCover(landmark.x);
                label = rooms[room] + view + (finder.deskJump.anchor(v.pixels)
                    ? " · 守候模拟仪和共振场域" : " · 守候共振场域两侧");
                r.progress(label);
              }
            }
            long now = SystemClock.uptimeMillis();
            if (awaitingLetter && now>=nextLetterCheck) {
              nextLetterCheck = now + 1800;
              if (catReward()) { hit = true; break; }
            }
            continue;
          }
          observation.frame(r.svc.frameUptime);
          if (!r.tapCat(finder,cat)){
            if(CatLetter.likely(r)&&catReward()){hit=true;break;}
            continue;
          }
          nextPlanterTap = SystemClock.uptimeMillis() + 450;
          if (!awaitingLetter) {
            firstTapAt = SystemClock.uptimeMillis();
            awaitingLetter = true;
            r.log("抓猫 · "+rooms[room]+(finder.foundAtWindow()?"窗台":finder.foundAtBoard()?"棋盘旁":finder.foundAtEdge()?"下沿":"")+"已点击猫身，等待感谢信");
            r.progress(rooms[room] + " · 等待结算，重新定位猫身");
            observation.waitForNextAppearance(dwellSeconds);
          }
        } while (!hit && (!observation.complete()
            || (!patrol && (lookout == null || side == 0) && !finder.coveredSites())));
      }
      sinceCatch=r.elapsed();
      emptySweeps[room] = 0;
      if (workshop) workshopVisits = 0;
      r.log("抓猫 · " + rooms[room] + "第 " + (++count) + " 次结算");
      r.openPage("公司总览", () -> inCatRoom(room) ? CompanyDoors.back(r) : null,
          () -> r.companyOverview() ? new Point() : null);
    }
    return "已看到 3 次抓猫结算";
  }

  private boolean catReward() throws Exception {
    return CatLetter.collect(r);
  }

  boolean openTeaShelf(TeaShelf shelf)throws Exception{
    Runner.ScreenButton table = () -> r.first(ALL, "@teaGreen1", "@teaGreen2", "@teaGreen0", "@teaGreen3", "@tea_chaqipao", "@tea_0", "@teaGame", "=茶");
    Runner.ScreenButton teaRoom = () -> CompanyDoors.title(r,3);
    Runner.ScreenButton teaReady = () -> teaRoom.read() != null
        ? v.match("teaRoomOther", new Rect(995,94,1181,259)) : null;
    Runner.ScreenButton teaEmpty = () -> TeaConversation.fullTable(r) ? new Point() : r.first(ALL, "今日品茗次数已用尽", "今日饮茶次数已用尽",
        "今日已品茗", "今日已饮茶", "茶叶不足");
    r.watch();
    if (!shelf.visible() && teaRoom.read() == null) {
      r.company();
      CompanyDoors.open(r,3,
          () -> shelf.visible() || teaRoom.read() != null &&
              (table.read() != null || teaEmpty.read() != null || r.has("teaRoomShelf"))
              ? new Point() : teaReady.read());
    }
    if (!shelf.visible()) {
      Runner.ScreenButton list = () -> shelf.visible() ? new Point() : teaEmpty.read();
      Point entry = r.companyAction("品茗入口", () -> shelf.visible() || teaRoom.read() != null &&
          (table.read() != null || teaReady.read() != null || r.has("teaRoomShelf")) ? new Point() : null,
          table, list);
      if (entry != null) r.openPage("茶单", table, list);
      if (!shelf.visible()) return false;
    }
    return true;
  }

  String tea() throws Exception {
    JSONObject person = null;
    JSONArray people = catalog.people;
    for (int i = 0; i < people.length(); i++)
      if (people.getJSONObject(i).getString("name").equals(p.optString("char")))
        person = people.getJSONObject(i);
    if (person == null) throw new Exception("器者资料缺失");
    String name = person.getString("name"), tea = p.optString("tea");
    if (tea.isEmpty()) tea = person.getJSONArray("teas").optString(0);
    if (!GameData.hasAnswers(GameData.answers(person,tea)))
      throw new Exception("请先填写 "+name+" 的品茗选项");
    if(!tea.isEmpty()&&!GameData.offers(person,tea))throw new Exception("请核对 "+name+" 的指定茶叶");
    // Tea uses the selected guest and recipe. A missing account-wide
    // favor snapshot must not send the queue away from the tea room.
    r.progress("准备品茗 · "+name);
    if(RoomPictures.all(r.svc,r.store.asset("looks.json"),name).length()==0&&!new TeaGuests(r,name).known())
      new WardrobeScan(r).lookup(name);
    if(tea.isEmpty()){
      TeaAffinity match=new TeaAffinity(r);
      tea=match.find(name);
      if(tea.isEmpty())return "跳过 · "+name+" 的适配茶叶尚未识别，未消耗茶叶";
    }
    JSONObject answers=GameData.answers(person,tea);
    if(!GameData.hasAnswers(answers))throw new Exception("请先填写 "+name+" 的品茗选项");
    r.progress("邀约" + name + " · " + tea);
    TeaShelf shelf = new TeaShelf(r, tea);
    if(r.daily!=null&&r.daily.pending("tea")){
      r.log("喝茶 · 核对上次的邀约入口，不再泡茶");
      String status=reopenInvitation(shelf);
      if(status!=null)return status;
      return serveGuest(name,tea,answers);
    }
    if(!openTeaShelf(shelf))return "跳过 · 品茗不可用";
    Point confirm = shelf.choose();
    if (confirm == null) return "跳过 · 茶叶或今日次数不足";
    try{new TeaAffinity(r).observe(tea,confirm);}
    catch(Exception e){r.svc.check(r.token);r.log("茶单头像未确认，保留原资料");}
    r.progress("已选" + tea + "，核对份数");
    int requested = p.optInt("cups",1);
    int quantity = requested==0?shelf.selectMaximum():ActionWindow.tea(r,requested,shelf);
    for(int attempt=0;;attempt++){
      Point submit = shelf.selected();
      if (submit == null || shelf.quantity(submit.x) != quantity)
        throw new Exception("茶叶或已选份数发生变化");
      r.log("喝茶 · " + tea + "已核对" + (requested == 0 ? "最大份数 " : "份数 ") + quantity + " 份");
      try{r.submit(submit);break;}
      catch(FrameGuard.NotSent busy){
        if(attempt>=3)throw busy;
        r.progress("泡茶手势未发出，重新核对茶卡和份数");
        r.sleep(240);r.watch();
      }
    }
    return serveGuest(name,tea,answers);
  }

  // A previous brew may still have an invitation. This path cannot submit a new brew.
  String reopenInvitation(TeaShelf shelf)throws Exception{
    r.progress("返回茶室核对上次邀约");
    r.watch();
    if(CompanyDoors.title(r,3)==null){
      r.company();
      CompanyDoors.open(r,3,()->CompanyDoors.title(r,3));
    }
    int full=0,visits=0;
    long started=r.elapsed();
    boolean opened=false;
    while(r.elapsed()-started<18000){
      r.watch();
      if(CompanyDoors.title(r,3)==null)continue;
      if(shelf.visible())return "待复核 · 上次已提交泡茶，仅见新茶单，未重复泡茶";
      if(r.has("teaConfirmPreview")||invitation(new Rect(960,524,1280,720))!=null
          ||!TeaBubbles.find(v,new Rect(30,145,1250,620)).isEmpty())return null;
      boolean capped=TeaConversation.fullTable(r);
      full=capped?full+1:0;
      if(full>=4&&r.elapsed()-started>4000)
        return "跳过 · 今日茶桌已满 7/7，未见可继续的邀约，未确认上次对话结算";
      if(!capped&&!opened&&++visits>=3){
        Point table=r.first(ALL,"@teaGreen1","@teaGreen2","@teaGreen0","@teaGreen3","@tea_chaqipao","@tea_0","@teaGame");
        if(table!=null){
          r.log("喝茶 · 检查茶桌是否可继续邀约");
          try{r.touch(table);opened=true;}catch(FrameGuard.NotSent busy){visits=0;}
          r.sleep(450);
        }
      }
    }
    return "待复核 · 未找到上次邀约状态，未重复泡茶";
  }

  private String serveGuest(String name,String tea,JSONObject answers)throws Exception{
    String guest=inviteGuest(name,tea);
    if(guest==null)return "跳过 · 茶叶或今日次数不足";
    boolean substitute=!name.equals(guest);
    if(substitute)answers=guestAnswers(guest,tea);
    List<String> options = new ArrayList<>();
    Map<String, List<String>> replies = new HashMap<>();
    JSONArray branches=answers==null?new JSONArray():answers.getJSONArray("branches");
    JSONArray topics=answers==null?new JSONArray():answers.getJSONArray("topics");
    for (int i = 0; i < branches.length(); i++) {
      JSONArray b = branches.getJSONArray(i);
      for (int j = 0; j < b.length(); j++) {
        String label = b.getString(j);
        options.add(label);
        if (j + 1 < b.length())
          replies.computeIfAbsent(label, ignored -> new ArrayList<>()).add(b.getString(j + 1));
      }
    }
    for (int i = 0; i < topics.length(); i++)
      options.add(topics.getString(i).replaceAll("[（(].*", "").replace("…", "").trim());
    String result=TeaConversation.finish(r,guest,options,replies,substitute);
    return (substitute?"改邀":"")+(guest.isEmpty()?"其他器者":guest)+" · "+tea+"，"+result;
  }

  JSONObject guestAnswers(String name,String tea)throws Exception{
    for(int i=0;i<catalog.people.length();i++){
      JSONObject actual=catalog.people.getJSONObject(i);
      if(!name.equals(actual.optString("name")))continue;
      JSONObject answers=GameData.answers(actual,tea);
      return GameData.hasAnswers(answers)?answers:null;
    }
    return null;
  }

  // First look through the room in both directions. Keep time and taps in
  // reserve for a substitute without leaving this invitation or brewing twice.
  static boolean substituteAllowed(int pans,int checked,long elapsed){
    return pans>=4||checked>=20||elapsed>=45000;
  }

  String inviteGuest(String name, String tea) throws Exception {
    Rect inviteArea = new Rect(960, 524, 1280, 720);
    Rect floor = new Rect(30,145,1250,620);
    JSONArray outfits = RoomPictures.all(r.svc, r.store.asset("looks.json"), name);
    // These are preview poses, not verified dispatch outfits. They can only
    // suggest which guest to inspect, never authorize or log an invitation.
    JSONObject pose=r.store.asset("sprite-hints.json").optJSONObject(name);
    if(pose!=null)outfits.put(pose);
    TeaGuests looks = new TeaGuests(r, name);
    long started=SystemClock.elapsedRealtime(), previewAt=0, searchStart=r.elapsed(), until=searchStart+90000;
    boolean fallback=false;
    int checked=0, page=0, empty=0, previews=0, blocked=0;
    r.progress("寻找" + name);
    while (true) {
      r.watch();
      if(r.elapsed()>=until||page>=10||checked>=42)
        throw new Exception("已泡茶，未找到可确认的邀请按钮，未重复泡茶");
      if(!fallback&&substituteAllowed(page,checked,r.elapsed()-searchStart)){
        fallback=true;
        r.log("喝茶 · 未找到「"+name+"」，改邀当前能邀请的器者");
        r.progress("改邀其他器者 · 沿用已泡的茶");
      }
      try{
        Point preview = r.tpl("teaConfirmPreview");
        if (preview != null) {
          if (r.elapsed() >= previewAt) {
            if(previews>=3)throw new Exception("邀约预览未关闭，未重复泡茶");
            r.submit(preview);
            previews++;
            previewAt = r.elapsed() + 1500;
          }
          continue;
        }
        Point invite = invitation(inviteArea);
        if(invite!=null && invitedName(v,name,invite)){
          if(confirmGuest(invite,name,tea,started,checked))return name;
          continue;
        }
        List<Point> guests=TeaBubbles.find(v,floor);
        if(fallback&&invite!=null){
          String other=confirmOther(invite,name,tea,!guests.isEmpty());
          if(other!=null)return other;
          r.sleep(210);
          continue;
        }
        if (guests.isEmpty()) {
          if (r.first(MODAL, "今日邀约次数已用尽", "今日品茗次数已用尽", "茶叶不足") != null)
            return null;
          // Do not drag through loading frames, a result sheet or an unrelated screen.
          if(++empty>=3 && invite!=null && CompanyDoors.title(r,3)!=null){
            panTea(page++);empty=0;
          }
          r.sleep(200);
          continue;
        }
        empty=0;
        Map<Point,Double> scores = new HashMap<>();
        for (Point guest : guests) scores.put(guest,
            appearance(guest, outfits) + 2 * looks.score(TeaGuests.sample(v.pixels, guest,v.unitX(),v.unitY())));
        guests.sort((a,b) -> Double.compare(scores.get(b),scores.get(a)));
        boolean changed=false;
        for (int i=0;i<guests.size() && checked<42 && r.elapsed()<until;i++) {
          Point guest = guests.get(i);
          if (i > 0) {
            // Other guests may walk while the invitation card is open.
            Point current=null;
            for(Point p:TeaBubbles.find(v,bound(guest.x-58,guest.y-42,guest.x+58,guest.y+42)))
              if(current==null||Math.abs(p.x-guest.x)<Math.abs(current.x-guest.x))current=p;
            if(current==null)continue;
            guest=current;
          }
          int[] sample = TeaGuests.sample(v.pixels, guest,v.unitX(),v.unitY());
          r.touch(guest); checked++;
          for (int frame = 0; frame < 2; frame++) {
            r.shot();
            invite=invitation(inviteArea);
            if (invite!=null && invitedName(v,name,invite)) {
              if(confirmGuest(invite,name,tea,started,checked)){
                looks.remember(sample);
                return name;
              }
              changed=true;
              break;
            }
            // On slow captures the per-bubble loop can run past the preferred
            // search budget. Re-read the current card before trying a substitute.
            if(!fallback&&substituteAllowed(page,checked,r.elapsed()-searchStart)){
              changed=true;
              break;
            }
            if(fallback&&invite!=null){
              String other=confirmOther(invite,name,tea,true);
              if(other!=null)return other;
              changed=true;break;
            }
            if(frame==0)r.sleep(170);
          }
          if(changed || invite==null)break;
        }
        if(!changed && invitation(inviteArea)!=null && CompanyDoors.title(r,3)!=null)panTea(page++);
      }catch(FrameGuard.NotSent|FrameGuard.SlideBusy busy){
        // No gesture was dispatched. Rebuild candidates from the new frame.
        if(++blocked>12)throw new Exception("邀约画面多次未稳定，未重复泡茶");
        r.log("喝茶 · 邀约手势未发出，重新定位气泡和邀请卡，第 "+blocked+" 次");
        r.sleep(240);
      }
    }
  }

  // A verified guest name selects that guest's dialogue and favor ledger.
  // A visually confirmed invitation with unreadable text has no ledger key.
  private String candidate(Point invite)throws Exception{
    Rect area=badgeArea(v,invite);
    if(!area.intersect(ALL))return "";
    Set<String> labels=new HashSet<>();
    for(Ocr.Word word:v.words(area))labels.add(Vision.norm(word.text));
    String hit="";
    for(int i=0;i<catalog.people.length();i++){
      String n=catalog.people.getJSONObject(i).getString("name");
      if(!labels.contains(Vision.norm(n)))continue;
      if(!hit.isEmpty()&&!hit.equals(n))return "";
      hit=n;
    }
    return hit;
  }

  private boolean inviteCard(Point invite,boolean bubbles)throws Exception{
    return bubbles&&v.matchLayout("tea_yaoqing",new Rect(960,524,1280,720))!=null
        &&(r.has("teaRoomMark")||r.exact("茶室",new Rect(15,0,214,73))!=null);
  }

  private String confirmOther(Point invite,String requested,String tea,boolean bubbles)throws Exception{
    String first=candidate(invite);
    boolean card=inviteCard(invite,bubbles);
    if(first.isEmpty()&&!card)return null;
    r.sleep(230);
    r.watch();
    Point next=invitation(new Rect(960,524,1280,720));
    if(next==null||Math.abs(next.x-invite.x)>8||Math.abs(next.y-invite.y)>8)return null;
    String other=candidate(next);
    if(!first.equals(other))return null;
    if(other.isEmpty()&&(!card||!inviteCard(next,!TeaBubbles.find(v,new Rect(30,145,1250,620)).isEmpty())))return null;
    if(!other.isEmpty()&&!invitedName(v,other,next))return null;
    String who=other.isEmpty()?"当前器者（姓名未读清，不记好感）":other;
    r.log("喝茶 · 首选 "+requested+" · 本次邀请 "+who+" · "+tea);
    r.progress("邀请"+who);
    r.submit(next);
    return other;
  }

  private Point invitation(Rect area)throws Exception{
    Point p=v.matchLayout("tea_yaoqing",area);
    return p!=null?p:r.exact("邀请",area);
  }

  private void panTea(int page)throws Exception{
    boolean right=page%4<2;
    r.listSwipe(()->CompanyDoors.title(r,3)!=null&&!CatLetter.likely(r),v.middleX(right?966:216),v.middleY(500),v.middleX(right?210:968),v.middleY(500));
    r.sleep(380);
  }

  private boolean confirmGuest(Point invite, String name, String tea, long started, int checked)
      throws Exception {
    r.sleep(160);
    r.watch();
    Point stable=invitation(new Rect(960,524,1280,720));
    if(stable==null||Math.abs(invite.x-stable.x)>8||Math.abs(invite.y-stable.y)>8
        || !invitedName(v,name,stable))return false;
    r.progress("已确认" + name + " · " + tea);
    r.log("喝茶 · 已核对邀约姓名 " + name + " · 点选 " + checked + " 位 · "
        + (SystemClock.elapsedRealtime()-started) + " ms");
    r.submit(stable);
    return true;
  }

  // Multiple costumes can share colors. This score only changes the order in which nameplates are
  // read.
  double appearance(Point bubble, JSONArray outfits) {
    if (outfits == null) return 0;
    int[] histogram = new int[20];
    float[] hsv = new float[3];
    int samples = 0;
    for (int y = Math.max(0, bubble.y + Math.round(30*v.unitY())); y < Math.min(720, bubble.y + Math.round(147*v.unitY())); y += 4) {
      for (int x = Math.max(0, bubble.x - Math.round(66*v.unitX())); x < Math.min(1280, bubble.x - Math.round(12*v.unitX())); x += 4) {
        Color.colorToHSV(v.pixels[y * 1280 + x], hsv);
        int bin =
            hsv[1] > .28f && hsv[2] > .18f
                ? (int) (hsv[0] * 16 / 360) % 16
                : 16 + Math.min(3, (int) (hsv[2] * 4));
        histogram[bin]++;
        samples++;
      }
    }
    if (samples == 0) return 0;
    double best = 0, shape=0, hint=0;
    boolean hasShape=false;
    for (int i = 0; i < outfits.length(); i++) {
      JSONObject row=outfits.optJSONObject(i);
      JSONArray colors = row.optJSONArray("colors");
      if(colors==null){
        if(row.has("scene"))hint=Math.max(hint,.5*SpriteHint.shape(v,bubble,row.optJSONArray("head"),row.optJSONArray("body")));
        continue;
      }
      double overlap = 0;
      for (int j = 0; j < histogram.length; j++)
        overlap += Math.min(histogram[j] / (double) samples, colors.optInt(j) / 1000.0);
      best=Math.max(best,overlap);
      if(row.has("head")){
        hasShape=true;
        shape=Math.max(shape,SpriteHint.shape(v,bubble,row.optJSONArray("head"),row.optJSONArray("body")));
      }
    }
    // Several poses of the same character contribute complementary evidence.
    return Math.max(hint,hasShape?.36*best+.64*shape:best);
  }

  static boolean invitedName(Vision v, String name) throws Exception {
    return invitedName(v, name, v.matchLayout("tea_yaoqing",new Rect(960,524,1280,720)));
  }

  private static Rect badgeArea(Vision v,Point invite){
    return new Rect(invite.x-Math.round(139*v.unitX()),invite.y-Math.round(137*v.unitY()),
        invite.x+Math.round(109*v.unitX()),invite.y+Math.round(12*v.unitY()));
  }

  private static boolean invitedName(Vision v, String name, Point invite) throws Exception {
    if (invite == null) return false;
    // The nameplate sits above the invitation button and can move with the whole panel.
    Rect target=badgeArea(v,invite);
    if (!target.intersect(ALL)) return false;
    if (v.text(name, target, true) != null) return true;
    Bitmap badge =
        Bitmap.createBitmap(v.image, target.left, target.top, target.width(), target.height());
    Matrix m = new Matrix();
    m.postRotate(12);
    Bitmap straight =
        Bitmap.createBitmap(badge, 0, 0, badge.getWidth(), badge.getHeight(), m, true);
    try {
      for (Ocr.Word word :
          v.ocr.read(straight, new Rect(0, 0, straight.getWidth(), straight.getHeight())))
        if (Vision.norm(word.text).equals(Vision.norm(name))) return true;
    } finally {
      if (straight != badge) straight.recycle();
      badge.recycle();
    }
    return false;
  }

  Rect bound(int l, int t, int rr, int b) {
    return new Rect(Math.max(0, l), Math.max(0, t), Math.min(1280, rr), Math.min(720, b));
  }
}
