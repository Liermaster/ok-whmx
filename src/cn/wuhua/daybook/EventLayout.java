package cn.wuhua.daybook;

import android.graphics.Point;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class EventLayout {
  static String clean(String s) {
    return s.trim().replaceAll("^[「【《]|[」】》·•。]+$", "").trim();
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
    for (Ocr.Word w : s.words) {
      String n = clean(w.text);
      if (n.contains("剩余时间")
          || n.matches("活动(?:剩余|倒计时|时间|总览|详情)(?:[：:].*)?")
          || n.matches("(?:活动关卡|关卡一览|关卡列表|挑战关卡|关卡选择)")) return true;
    }
    return false;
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
