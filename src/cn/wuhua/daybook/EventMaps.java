package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;
import org.json.*;

final class EventMaps {
  final GameReader g;
  final Runner r;

  EventMaps(GameReader reader) {
    g = reader;
    r = g.r;
  }

  void inspect(String event, GameReader.Screen overview) throws Exception {
    String ed = g.editions.get(event);

    boolean direct = !overview.stageLabels().isEmpty();
    if (direct) scanMap(event, overview);
    Set<String> known = new HashSet<>(), entrances = new LinkedHashSet<>();
    JSONObject old = Discovery.group(Discovery.layer(g.store, "seen"), "stages");
    for (Iterator<String> it = old.keys(); it.hasNext(); ) {
      JSONObject st = old.optJSONObject(it.next());
      if (st != null
          && event.equals(st.optString("event"))
          && ed != null
          && ed.equals(st.optString("edition"))) known.add(st.optString("section"));
    }
    for (Ocr.Word w : EventLayout.rightEntries(overview)) {
      String name=EventLayout.clean(w.text);
      if(overview.vertical.isEmpty()||FrameAnalysis.battleLink(event,name,known))entrances.add(name);
    }
    for (Ocr.Word w : overview.words) {
      String name = EventLayout.clean(w.text);
      if (!name.equals(event)
          && GameReader.Screen.inside(w, 10, 76, 1270, 675)
          && EventLayout.entrance(w.text, known)) entrances.add(name);
    }
    if (entrances.isEmpty() && !direct) g.pending.add(event + "关卡入口");
    for (String branch : entrances) {
      GameReader.Screen top = g.sample();
      if (!event.equals(top.title())) { g.pending.add(branch + "入口"); continue; }
      Ocr.Word hit = null;
      for (Ocr.Word w : top.words)
        if (GameReader.Screen.inside(w, 10, 76, 1270, 675)
            && EventLayout.clean(w.text).equals(branch)) {
          hit = w;
          break;
        }
      if (hit == null) {
        g.pending.add(branch + "入口");
        continue;
      }
      GameReader.Screen stable = g.sample();
      Ocr.Word confirm = null;
      for (Ocr.Word w : stable.words) if (EventLayout.clean(w.text).equals(branch)
          && Math.abs(w.box.centerY()-hit.box.centerY())<12 && Math.abs(w.box.centerX()-hit.box.centerX())<12) {
        confirm = w; break;
      }
      if (!event.equals(stable.title())
          || confirm == null
          || Math.abs(confirm.box.centerX() - hit.box.centerX()) > 12
          || Math.abs(confirm.box.centerY() - hit.box.centerY()) > 12) {
        g.pending.add(branch + "入口");
        continue;
      }
      r.progress("查看活动分区 · " + branch);
      g.requestedSection = branch;
      g.observedMapTitle = "";
      r.touch(GameReader.center(confirm));
      GameReader.Screen map = waitMap(event, branch);
      if (map == null) {
        g.requestedSection = "";
        continue;
      }
      if (!map.stageLabels().isEmpty() || !EventLayout.mapTabs(map).isEmpty()) scanMap(branch, map);
      else if (EventLayout.entrance(branch, known)) g.pending.add(branch + "关卡未加载");
      GameReader.Screen end = g.sample();
      if (!branch.equals(end.title())) throw new Exception("分区已切换，已停止翻看");
      g.requestedSection = "";
      g.currentTab = "";
      g.previous(end);
      g.waitPage(event);
    }
  }

  GameReader.Screen waitMap(String event, String branch) throws Exception {
    long until = r.elapsed() + 6000;
    GameReader.Screen page;
    do {
      page = g.sample();
      // The section heading can appear before the cards and bottom tabs.
      if (branch.equals(page.title()) && !page.stageLabels().isEmpty()) return page;
      r.sleep(160);
    } while (r.elapsed() < until);
    if (branch.equals(page.title())) return page;
    if (event.equals(page.title())) g.pending.add(branch + "入口未打开");
    if (!event.equals(page.title())) {
      if (g.back(page)!=null) g.previous(page);
      else if (!g.lastScene.equals("主页") && r.svc.inGame()) r.back();
      else throw new Exception("无法确认活动分区的返回入口");
      g.waitPage(event);
    }
    return null;
  }

  void scanMap(String branch, GameReader.Screen initial) throws Exception {
    Set<String> attempted = new HashSet<>();
    List<Ocr.Word> tabs = EventLayout.mapTabs(initial);
    String visibleTab = "";
    if(!initial.stageLabels().isEmpty()&&tabs.size()==2){
      int stories=0;String combat="";
      for(Ocr.Word tab:tabs)if(SeasonSight.STORY.matcher(tab.text).matches())stories++;else combat=tab.text;
      if(stories==1)visibleTab=combat;
    }
    for (Ocr.Word tab : tabs)
      for (String name : initial.stageLabels()) if (name.startsWith(tab.text+"·")) visibleTab = tab.text;
    g.currentTab = visibleTab;
    scanStrip(branch, attempted);
    for (Ocr.Word candidate : tabs) {
      String tab = EventLayout.clean(candidate.text);
      if (tab.equals(visibleTab)||FrameAnalysis.nonCombat(tab)) continue;
      if (!selectTab(branch, tab)) {
        g.pending.add(tab + "分类未确认");
        continue;
      }
      g.currentTab = tab;
      scanStrip(branch, attempted);
    }
    g.currentTab = "";
  }

  private boolean selectTab(String branch, String tab) throws Exception {
    for (int attempt=0; attempt<2; attempt++) {
      GameReader.Screen before = g.sample();
      if (!branch.equals(before.title())) throw new Exception("活动分类页面已切换");
      Ocr.Word button = null;
      for (Ocr.Word w : EventLayout.mapTabs(before)) if (tab.equals(w.text)) {
        if(button!=null&&!button.box.equals(w.box))return false;
        button=w;
      }
      if (button == null) return false;
      Set<String> previous = before.stageLabels();
      r.touch(GameReader.center(button));
      r.sleep(360);
      for (int read=0; read<3; read++) {
        GameReader.Screen landed = awaitCards(branch);
        if (!branch.equals(landed.title())) throw new Exception("未能确认活动分类");
        Set<String> labels = landed.stageLabels();
        for (String name : labels) if (name.startsWith(tab+"·")) return true;
        if (!labels.isEmpty() && Collections.disjoint(labels, previous)) return true;
        if (labels.isEmpty()) break;
        r.sleep(170);
      }
    }
    return false;
  }

  private GameReader.Screen awaitCards(String branch) throws Exception {
    long until = r.elapsed()+5500;
    GameReader.Screen page = g.sample();
    while (r.elapsed()<until && (page.title().isEmpty() || branch.equals(page.title()))
        && page.stageLabels().isEmpty()) {
      r.sleep(180);
      page = g.sample();
    }
    return page;
  }

  void scanStrip(String branch, Set<String> attempted) throws Exception {
    for (int direction : new int[]{1,-1}) {
      Set<String> positions = new HashSet<>();
      for (int page = 0; page < 24; page++) {
        GameReader.Screen map = awaitCards(branch);
        Set<String> nodes = map.stageLabels();
        TreeMap<String, Integer> anchors = new TreeMap<>();
        for (String node : nodes) {
          Point at=GameReader.center(map.node(node));
          anchors.put(node,(at.x/36)*32+at.y/36);
        }
        if (!map.title().equals(branch)) throw new Exception("关卡地图已切换");
        if (nodes.isEmpty()) { g.pending.add(branch + "关卡编号"); return; }
        if (!positions.add(anchors.toString())) break;
        for (String name : nodes) {
          String attemptKey=g.currentTab + "/" + name + "/" + map.node(name).box.centerX()/100;
          if (attempted.contains(attemptKey) || g.checkedStages.contains(g.stageKey(name))) continue;
          GameReader.Screen check = g.sample();
          if (!check.title().equals(branch) || check.node(name) == null) continue;
          g.requestedStage = name;
          r.progress("核对关卡 · " + name);
          GameReader.Screen next = openNode(branch,name,check);
          attempted.add(attemptKey);
          if (branch.equals(next.title())) {
            g.pending.add(name + "未进入战前页");
            g.requestedStage = "";
            continue;
          }
          g.pending.remove(name + "未进入战前页");
          if (!next.title().equals("战前准备")) {
            g.pending.add(name + "未确认可速通");
            g.requestedStage = "";
            g.previous(next);
            g.waitPage(branch);
            continue;
          }
          if (next.preparation()) {
            Point rewardTab = g.rewardTab(next);
            if (rewardTab != null) {
              r.touch(rewardTab);
              r.sleep(200);
            }
            Set<Point> opened = new HashSet<>();
            for (int j = 0; j < 18; j++) {
              next = g.sample();
              if (!next.title().equals("战前准备")) throw new Exception("战前页已切换");
              if (g.checkedStages.contains(g.stageKey(name))) break;
              Point pick = null;
              for (Point slot : g.unidentified.keySet())
                if (opened.add(slot)) {
                  pick = slot;
                  break;
                }
              if (pick == null) {
                if (j >= 3) break;
                continue;
              }
              r.touch(pick);
              r.sleep(230);
              GameReader.Screen tip = g.sample();
              if (tip.itemTitle().isEmpty()) {
                if (tip.prep()) continue;
                throw new Exception("掉落物详情布局待确认，已停止翻看");
              }
              GameReader.Screen again = g.sample();
              if (!tip.itemTitle().equals(again.itemTitle())) throw new Exception("掉落物名称未稳定");
              r.checkedTouch(r.v.middle.at(800,470));
              r.sleep(190);
            }
          }
          if (!next.title().equals("战前准备")) throw new Exception("未确认战前返回入口");
          if (g.checkedStages.contains(g.stageKey(name))) g.pending.remove(name + "掉落");
          else if (next.preparation()) g.pending.add(name + "掉落");
          g.requestedStage = "";
          g.previous(next);
          g.waitPage(branch);
        }
        GameReader.Screen last = awaitCards(branch);
        if (!last.title().equals(branch) || last.stageLabels().isEmpty()) return;
        int minX = 1280, maxX = 0, minY = 720, maxY = 0;
        for (String n : last.stageLabels()) {
          Ocr.Word w = last.node(n);
          minX = Math.min(minX, w.box.centerX());
          maxX = Math.max(maxX, w.box.centerX());
          minY = Math.min(minY, w.box.centerY());
          maxY = Math.max(maxY, w.box.centerY());
        }
        if (maxY - minY > maxX - minX + 48) r.listSwipe(()->branch.equals(new GameReader.Screen(r.v.words(Runner.ALL)).title()),675, 400+126*direction, 675, 400-126*direction);
        else r.listSwipe(()->branch.equals(new GameReader.Screen(r.v.words(Runner.ALL)).title()),660+158*direction, 402, 660-158*direction, 402);
        r.sleep(250);
      }
    }
  }

  private GameReader.Screen openNode(String branch, String name, GameReader.Screen page) throws Exception {
    for (int attempt=0; attempt<3; attempt++) {
      Ocr.Word node=page.node(name);
      if (node==null || !branch.equals(page.title())) return page;
      Point hit=cardPoint(node,attempt,r.v);
      if (hit==null) continue;
      long version=r.v.layoutVersion;
      r.sleep(190);GameReader.Screen second=g.sample();
      Ocr.Word same=second.node(name);
      if(!branch.equals(second.title())||same==null)return second;
      if(version!=r.v.layoutVersion||!ScreenGeometry.close(hit,cardPoint(same,attempt,r.v),6)){page=second;continue;}
      r.checkedTouch(hit);
      boolean entered=false;
      long until=r.elapsed()+3200;
      int unchanged=0;
      do {
        r.sleep(170);
        page=g.sample();
        if (page.preparation()) return page;
        if (!page.title().isEmpty() && !branch.equals(page.title()) && page.node(name)==null) break;
        if (!entered && page.node(name)!=null) {
          Ocr.Word detail=page.exact("进入关卡",500,340,1278,718);
          if (detail==null) detail=page.exact("作战准备",500,340,1278,718);
          if (detail!=null) { r.touch(GameReader.center(detail)); entered=true; }
          else if (branch.equals(page.title()) && ++unchanged >= 3) break;
        }
      } while (r.elapsed()<until);
    }
    return page;
  }

  static Point cardPoint(Ocr.Word node, int attempt, Vision v) {
    if (node == null) return null;
    Point hit = GameReader.center(node);
    // Some nameplates extend beyond the interactive illustration.
    if (attempt % 3 == 1) hit.x -= Math.round(96*v.unitX());
    if (hit.x < 18) return null;
    if (attempt % 3 != 0) hit.y = Math.min(563, hit.y + Math.round(72*v.unitY()));
    return hit;
  }
}
