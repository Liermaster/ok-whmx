package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class EventLayout {
  static String clean(String s) {
    return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC).trim()
        .replaceFirst("^[^\\p{IsHan}A-Za-z0-9]+", "").replaceAll("[」】》·•。]+$", "").trim();
  }

  static String heading(GameReader.Screen s, Collection<String> names) {
    String found = "";
    for (Ocr.Word w : s.words) {
      String n = clean(w.text);
      if (w.box.centerY() > 174) continue;
      n = MenuText.resolve(n, names);
      if (n.isEmpty()) continue;
      if (!found.isEmpty() && !found.equals(n)) return "";
      found = n;
    }
    return found;
  }

  static boolean overview(GameReader.Screen s) {
    if(!s.vertical.isEmpty())return true;
    if(FrameAnalysis.puzzle(s)||FrameAnalysis.pass(s))return false;
    for (Ocr.Word w : s.words) {
      String n = clean(w.text);
      if (n.contains("剩余时间")
          || n.matches("活动(?:剩余|倒计时|时间|总览|详情)(?:[：:].*)?")
          || n.matches("(?:活动关卡|关卡一览|关卡列表|挑战关卡|关卡选择)")) return true;
    }
    return !rightEntries(s).isEmpty();
  }

  // The three illustrated entries form a column, even when the middle entry is inset.
  static List<Ocr.Word> rightEntries(GameReader.Screen s) {
    if(!s.vertical.isEmpty())return s.vertical;
    if(FrameAnalysis.puzzle(s)||FrameAnalysis.pass(s))return Collections.emptyList();
    List<Ocr.Word> labels = new ArrayList<>();
    for (Ocr.Word w : s.words) {
      String n = clean(w.text);
      if (!GameReader.Screen.inside(w, 815, 211, 1240, 662) || !PublicUpdates.name(n)
          || !n.matches("(?=.*\\p{IsHan})[\\p{IsHan}A-Za-z0-9]{2,12}")
          || n.matches(".*(?:领取|购买|消耗|剩余|活动时间|开放|回放|解锁|规则|奖励).*")) continue;
      labels.add(w);
    }
    labels.sort(Comparator.comparingInt(w -> w.box.centerY()));
    List<Ocr.Word> result = Collections.emptyList();
    for (int i=0; i<labels.size(); i++) for (int j=i+1; j<labels.size(); j++)
      for (int k=j+1; k<labels.size(); k++) {
        Ocr.Word a=labels.get(i), b=labels.get(j), c=labels.get(k);
        int dy=b.box.centerY()-a.box.centerY(), dy2=c.box.centerY()-b.box.centerY();
        if (dy < 58 || dy > 167 || dy2 < 58 || dy2 > 167 || Math.abs(dy-dy2)>45
            || Math.abs(a.box.centerX()-c.box.centerX())>148
            || Math.abs(a.box.centerX()-b.box.centerX())>230
            || a.text.equals(b.text) || b.text.equals(c.text) || a.text.equals(c.text)) continue;
        if (!result.isEmpty()) return Collections.emptyList();
        result = Arrays.asList(a,b,c);
      }
    return result;
  }

  static List<Ocr.Word> mapTabs(GameReader.Screen s) {
    List<Ocr.Word> tabs = new ArrayList<>();
    for (Ocr.Word w : s.words) {
      // The crossed swords on the left of a tab can be read as a Latin X.
      String n = clean(w.text).replaceFirst("^[Xx]\\s*(?=\\p{IsHan})", "");
      if (!GameReader.Screen.inside(w, 245, 580, 1060, 673) || !n.matches("[\\p{IsHan}]{2,6}")
          || n.matches(".*(?:返回|开始|购买|解锁|领取|消耗|剩余|次数|速通|奖励).*")) continue;
      boolean sameButton = false;
      for (Ocr.Word tab : tabs) if (Math.abs(tab.box.centerX()-w.box.centerX())<35
          && Math.abs(tab.box.centerY()-w.box.centerY())<15) { sameButton=true; break; }
      if (!sameButton) tabs.add(new Ocr.Word(n,w.box));
    }
    tabs.sort(Comparator.comparingInt(w -> w.box.centerX()));
    if (tabs.size() < 2 || tabs.size() > 4) return Collections.emptyList();
    for (int i=1;i<tabs.size();i++) {
      int gap=tabs.get(i).box.centerX()-tabs.get(i-1).box.centerX();
      if (gap<75 || gap>305 || Math.abs(tabs.get(i).box.centerY()-tabs.get(0).box.centerY())>19)
        return Collections.emptyList();
    }
    return tabs;
  }

  static boolean entrance(String raw, Set<String> known) {
    String n = clean(raw);
    if (!PublicUpdates.name(n)
        || n.matches(
            ".*(?:开始|前往|出战|开战|出击|确认|解锁|扫荡|速通|领取|兑换|购买|消耗|重置|次数|签到|招集|奖励|收集|任务|排行|纪事|故事|剧情|拓野).*"))
      return false;
    if (n.matches("战斗|挑战|进入战斗")) return false;
    return known.contains(n) || n.matches(".*(?:关卡|关卡一览|关卡列表|关卡选择|挑战|护法|讨伐|试炼|作战|战斗|训练|副本|探索地图)");
  }

  static Ocr.Word unique(GameReader.Screen s, String label) {
    return MenuText.word(s.words, label, Collections.singleton(label));
  }

  static Point back(GameReader.Screen s) {
    Ocr.Word best = null;
    for (Ocr.Word w : s.words) {
      String n = w.text.trim();
      if (!n.matches("[‹〈←＜<]?\\s*(返回|返回上页|返回上级)")) continue;
      if (best != null) return null;
      best = w;
    }
    return GameReader.center(best);
  }

  static String prepTitle(GameReader.Screen s) {
    return heading(s, Arrays.asList("战前准备", "关卡详情", "关卡预览", "战斗准备"));
  }

  static JSONArray textDrops(GameReader.Screen s, String kind) {
    JSONArray found = null;
    for (Ocr.Word w : s.words) {
      Matcher m = Pattern.compile("^" + kind + "(?:掉落|奖励)\\s*[：:]\\s*(.+)$").matcher(w.text.trim());
      if (!m.matches()) continue;
      if (found != null) return null;
      found = new JSONArray();
      if (m.group(1).trim().equals("无")) continue;
      for (String item : m.group(1).split("[、，]")) {
        String n = item.trim();
        if (!n.matches("[\\p{IsHan}A-Za-z0-9ⅠⅡⅢⅣⅤ·\\-]{2,28}(?:\\s*[×x]\\s*[0-9][0-9,]*)?"))
          return null;
        found.put(n);
      }
    }
    return found;
  }

  static int cost(GameReader.Screen s) {
    int result = -1;
    for (Ocr.Word w : s.words) {
      Matcher m =
          Pattern.compile("^(?:体力消耗|活力消耗|消耗体力|消耗活力|体力|活力)\\s*[：:]?\\s*[-−]?\\s*(\\d{1,3})$")
              .matcher(w.text.trim());
      String n =
          m.matches()
              ? m.group(1)
              : GameReader.Screen.inside(w, 1080, 622, 1165, 682) && w.text.matches("[-−]\\d{1,3}")
                  ? w.text.substring(1)
                  : "";
      if (n.isEmpty()) continue;
      int v = Integer.parseInt(n);
      if (result >= 0 && result != v) return -1;
      result = v;
    }
    return result;
  }
}
