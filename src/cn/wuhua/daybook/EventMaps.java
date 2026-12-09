package cn.wuhua.daybook;

import android.graphics.Point;
import android.os.SystemClock;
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

    // A new pass rebuilds this edition from confirmed reward pages. Incomplete scans leave gaps
    // pending.
    if (ed != null)
      Discovery.remember(
          g.store,
          "audits",
          event,
          new JSONObject()
              .put("name", event)
              .put("edition", ed)
              .put("round", UUID.randomUUID().toString()));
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
    for (Ocr.Word w : overview.words) {
      String name = EventLayout.clean(w.text);
      if (!name.equals(event)
          && GameReader.Screen.inside(w, 10, 76, 1270, 675)
          && EventLayout.entrance(w.text, known)) entrances.add(name);
    }
    if (entrances.isEmpty() && !direct) g.pending.add(event + "关卡入口");
    for (String branch : entrances) {
      GameReader.Screen top = g.sample();
      if (!event.equals(top.title()) || !g.sections.contains(branch)) continue;
      Ocr.Word hit = null;
      for (Ocr.Word w : top.words)
        if (GameReader.Screen.inside(w, 10, 76, 1270, 675)
            && EventLayout.clean(w.text).equals(branch)) {
          hit = w;
          break;
        }
      if (hit == null || EventLayout.unique(top, branch) == null) {
        g.pending.add(branch + "入口");
        continue;
      }
      GameReader.Screen stable = g.sample();
      Ocr.Word confirm = EventLayout.unique(stable, branch);
      if (!event.equals(stable.title())
          || confirm == null
          || Math.abs(confirm.box.centerX() - hit.box.centerX()) > 12
          || Math.abs(confirm.box.centerY() - hit.box.centerY()) > 12) {
        g.pending.add(branch + "入口");
        continue;
      }
      r.progress("查看活动分区 · " + branch);
      g.requestedSection = branch;
      r.touch(GameReader.center(confirm));
      GameReader.Screen map = waitMap(event, branch);
      if (map == null) {
        g.requestedSection = "";
        continue;
      }
      if (!map.stageLabels().isEmpty()) scanMap(branch, map);
      else g.pending.add(branch + "关卡布局");
      GameReader.Screen end = g.sample();
      if (!branch.equals(end.title())) throw new Exception("分区已切换，已停止翻看");
      g.requestedSection = "";
      g.previous(end);
      g.waitPage(event);
    }
  }

  GameReader.Screen waitMap(String event, String branch) throws Exception {
    long until = SystemClock.elapsedRealtime() + 6000;
    GameReader.Screen page;
    do {
      page = g.sample();
      if (branch.equals(page.title())) return page;
      r.sleep(160);
    } while (SystemClock.elapsedRealtime() < until);
    g.pending.add(branch + "页面布局");
    if (!event.equals(page.title())) {
      g.previous(page);
      g.waitPage(event);
    }
    return null;
  }

  void scanMap(String branch, GameReader.Screen initial) throws Exception {
    Set<String> attempted = new HashSet<>(), tabs = new LinkedHashSet<>();
    // Only consider tab words in the map's own bottom navigation bar.
    for (Ocr.Word w : initial.words)
      if (GameReader.Screen.inside(w, 315, 601, 960, 633)
          && PublicUpdates.name(w.text.trim())
          && w.text.trim().length() <= 6) tabs.add(w.text.trim());
    scanStrip(branch, attempted);
    for (String tab : tabs) {
      GameReader.Screen page = g.sample();
      if (!branch.equals(page.title()) || page.stageLabels().isEmpty()) return;
      Ocr.Word button = page.exact(tab, 315, 601, 960, 633);
      if (button == null) continue;
      r.touch(GameReader.center(button));
      r.sleep(230);
      scanStrip(branch, attempted);
    }
  }

  void scanStrip(String branch, Set<String> attempted) throws Exception {
    Set<String> positions = new HashSet<>();
    for (int page = 0; page < 24; page++) {
      GameReader.Screen map = g.sample();
      Set<String> nodes = map.stageLabels();
      TreeMap<String, Integer> anchors = new TreeMap<>();
      for (String node : nodes) anchors.put(node, map.node(node).box.centerX() / 36);
      if (!map.title().equals(branch) || nodes.isEmpty() || !positions.add(anchors.toString()))
        return;
      for (String name : nodes) {
        if (attempted.contains(name)) continue;
        GameReader.Screen check = g.sample();
        if (!check.title().equals(branch) || check.node(name) == null) continue;
        attempted.add(name);
        r.progress("核对关卡 · " + name);
        r.touch(GameReader.center(check.node(name)));
        long end = SystemClock.elapsedRealtime() + 4000;
        GameReader.Screen next = g.sample();
        while (!next.preparation()
            && SystemClock.elapsedRealtime() < end
            && (branch.equals(next.title()) || next.title().isEmpty())) {
          r.sleep(120);
          next = g.sample();
        }
        if (branch.equals(next.title())) continue;
        if (!next.title().equals("战前准备")) throw new Exception("当前关卡详情布局待适配，已停止翻看");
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
            r.xy(800, 470);
            r.sleep(190);
          }
        }
        if (!next.title().equals("战前准备")) throw new Exception("未确认战前返回入口");
        if (next.preparation() && !g.checkedStages.contains(g.stageKey(name)))
          g.pending.add(name + "掉落");
        g.previous(next);
        g.waitPage(branch);
      }
      GameReader.Screen last = g.sample();
      if (!last.title().equals(branch) || last.stageLabels().isEmpty()) return;
      int minX = 1280, maxX = 0, minY = 720, maxY = 0;
      for (String n : last.stageLabels()) {
        Ocr.Word w = last.node(n);
        minX = Math.min(minX, w.box.centerX());
        maxX = Math.max(maxX, w.box.centerX());
        minY = Math.min(minY, w.box.centerY());
        maxY = Math.max(maxY, w.box.centerY());
      }
      if (maxY - minY > maxX - minX + 48) r.swipe(675, 526, 675, 268);
      else r.swipe(820, 402, 505, 402);
      r.sleep(250);
    }
  }
}
