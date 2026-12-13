package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Bitmap;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

final class TeaConversation {
  private static final Rect HEADER = new Rect(10, 6, 180, 67);
  private static final Rect QUESTION = new Rect(752, 34, 1178, 118);
  private static final Rect ANSWERS = new Rect(943, 107, 1248, 637);
  private static final Rect RESULT = new Rect(462, 418, 846, 601);
  private static final Pattern COUNT = Pattern.compile("相谈甚欢次数([0-9]{1,2})");
  private static final Pattern NON_NEGATION = Pattern.compile("[^不没无未别非莫勿]");

  static String clean(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFKC).replaceAll("[\\p{P}\\p{Z}\\s]+", "");
  }

  static final class Choice {
    final String label;
    final int cost;
    final Point point;
    Choice(String label, int cost, Point point) {
      this.label = label; this.cost = cost; this.point = point;
    }
  }

  static Choice match(List<Ocr.Word> words, List<String> options) {
    Choice best = null;
    for (String label : options) {
      String key = clean(label);
      if (key.isEmpty()) continue;
      Choice candidate = null;
      int lowest = 99;
      for (Ocr.Word w : words) {
        String seen = clean(w.text);
        int cost = MenuText.cost(seen, key);
        // The catalog also contains keywords transcribed from longer sentences.
        if (cost == 99 && key.length() >= 3 && seen.contains(key)) cost = 2;
        if (cost != 0 && cost != 99 && !NON_NEGATION.matcher(seen).replaceAll("")
            .equals(NON_NEGATION.matcher(key).replaceAll(""))) continue;
        if (cost == 99 || cost > lowest) continue;
        if (cost == lowest) {candidate = null; continue;}
        lowest = cost;
        candidate = new Choice(label, cost, new Point(w.box.centerX(), w.box.centerY()));
      }
      if (candidate != null && (best == null || candidate.cost < best.cost)) best = candidate;
    }
    return best;
  }

  static Choice readChoice(Vision v, List<Point> badges, List<String> options) throws Exception {
    if (badges.isEmpty()) return match(v.words(ANSWERS), options);
    ArrayList<Ocr.Word> rows = new ArrayList<>();
    for (Point badge : badges) {
      Rect area = new Rect(badge.x + 31, badge.y - 25, Math.min(1260, badge.x + 337), badge.y + 26);
      List<Ocr.Word> parts = new ArrayList<>(v.words(area));
      parts.sort(Comparator.comparingInt(w -> w.box.left));
      StringBuilder label = new StringBuilder();
      for (Ocr.Word w : parts) label.append(w.text);
      rows.add(new Ocr.Word(label.toString(), area));
    }
    Choice best = match(rows, options);
    if (best != null && best.cost == 0) return best;
    // Small lettering can be missed by the text detector. Read the button itself once.
    ArrayList<Ocr.Word> lines = new ArrayList<>();
    for (Ocr.Word row : rows) {
      Rect b = row.box;
      Bitmap crop = Bitmap.createBitmap(v.image, b.left, b.centerY()-15, b.width(), 31);
      try {lines.add(new Ocr.Word(v.ocr.line(crop), b));} finally {crop.recycle();}
    }
    Choice other = match(lines, options);
    return other != null && (best == null || other.cost < best.cost) ? other : best;
  }

  static int resultCount(Vision v) throws Exception {
    List<Ocr.Word> parts = v.words(RESULT);
    for (Ocr.Word w : parts) {
      String text = clean(w.text);
      Matcher m = COUNT.matcher(text);
      if (m.matches()) return Integer.parseInt(m.group(1));
      if (!text.equals("相谈甚欢次数")) continue;
      for (Ocr.Word n : parts) {
        String digit = clean(n.text);
        if (Math.abs(w.box.centerY() - n.box.centerY()) <= 8
            && n.box.centerX() >= w.box.right - 4 && n.box.left <= w.box.right + 27
            && digit.matches("[0-9]{1,2}")) return Integer.parseInt(digit);
      }
    }
    // The detector sometimes drops a small turquoise digit. Read the entire caption in one pass.
    Bitmap crop = Bitmap.createBitmap(v.image, 562, 459, 178, 31);
    try {
      Matcher m = COUNT.matcher(clean(v.ocr.line(crop)));
      return m.matches() ? Integer.parseInt(m.group(1)) : -1;
    } finally {crop.recycle();}
  }

  // The heart is followed by the total and then a separate multiplier badge.
  // The invited guest has already been verified on the invitation page.
  static int gain(Vision v)throws Exception{
    Point at=v.anchored(1034,513,640,360);
    int points=FavorGain.amount(RoleLabel.at(v,at.x,at.y,56,20));
    if(points==0)points=FavorGain.amount(RoleLabel.at(v,at.x,at.y,52,17));
    return points;
  }

  private static boolean dialogueBox(int[] pixels) {
    int paper = 0, plaque = 0;
    for (int y = 522; y < 575; y += 14) for (int x = 230; x <= 1060; x += 71) {
      int c = pixels[y * 1280 + x], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
      if (r >= 217 && g >= 200 && r >= g && g - b >= 7 && g - b <= 45) paper++;
    }
    for (int y = 425; y < 449; y += 5) for (int x = 169; x < 381; x += 17) {
      int c = pixels[y * 1280 + x], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
      if (g > r + 23 && b > r + 12 && g < 165) plaque++;
    }
    return paper >= 29 && plaque >= 14;
  }

  static boolean atTeaTable(Runner r) throws Exception {
    if (!r.has("teaRoomMark") && r.exact("茶室", HEADER) == null) return false;
    return fullTable(r) || r.v.matchLayout("teaRoomOther", new Rect(995,94,1181,259)) != null;
  }

  static boolean fullTable(Runner r) throws Exception {
    return r.has("teaUsedAll") || r.has("teaUsedAllBright");
  }

  static String finish(Runner r, String name, List<String> options, Map<String, List<String>> replies) throws Exception {
    String previous = "";
    String tapped = "";
    int answered = 0;
    List<String> allowed = options;
    int attempts = 0;
    long next = 0;
    long unreadableSince = 0;
    int lastCount = -1, lastGain = -1, reads = 0;
    long roomSince = -1, lastKnown = r.elapsed();
    while (true) {
      r.watch();
      boolean line = dialogueBox(r.v.pixels);
      if (r.has("teaDone") || (!line && r.first(RESULT, "相谈甚欢次数", "饮茶收获", "前往感应") != null)) {
        roomSince = -1; lastKnown = r.elapsed();
        int count = resultCount(r.v);
        boolean track=!Store.accountKey(r.p).isEmpty()&&!FavorBook.maxed(r.store.favor(r.p,name));
        int points=0;
        if(track)try{points=gain(r.v);}catch(Exception e){r.svc.check(r.token);}
        reads++;
        if (count >= 0 && count == lastCount && (!track || points>0&&points==lastGain || reads>=5)) {
          if(track){
            if(points>0&&points==lastGain)FavorGain.add(r,"喝茶",name,points);
            else r.log("喝茶 · 未确认 "+name+" 的好感增量，保留原记录");
          }
          r.log("喝茶 · 已确认 " + (answered + (tapped.isEmpty() ? 0 : 1))
              + " 次选答，结算显示相谈甚欢 " + count + " 次");
          return "已看到品茗结算，相谈甚欢 " + count + " 次";
        }
        lastCount = count;
        lastGain = points;
        if (!"结算".equals(previous)) {
          previous = "结算"; unreadableSince = r.elapsed();
          r.progress("核对相谈甚欢次数");
        }
        if (r.elapsed() - unreadableSince >= 15000)
          throw new Exception("已到品茗结算，未能确认相谈甚欢次数");
        continue;
      }
      lastCount = lastGain = -1;
      reads = 0;
      long now = r.elapsed();
      if (atTeaTable(r)) {
        if (roomSince < 0) {roomSince = now; r.progress("已回到茶室，核对品茗状态");}
        if (now - roomSince < (answered > 0 ? 1400 : 8000)) continue;
        if (answered > 0 && fullTable(r))
          return "已返回茶室，茶桌 7/7，已确认 " + answered + " 次选答，相谈甚欢次数未读到";
        throw new Exception("已返回茶室，已确认 " + answered + " 次选答，未核实品茗结算");
      }
      roomSince = -1;
      boolean title = r.has("dialogTitle") || r.txt("品茗", HEADER) != null;
      if (!title) {
        if (now - lastKnown > 40000) throw new Exception("品茗画面已离开，未能核实结算");
        continue;
      }
      lastKnown = now;
      List<Point> badges = line ? Collections.emptyList() : r.v.find("teaAnswerBadge", null, 5);
      boolean choosing = badges.size() >= 2 || r.has("dialogChoices") || (!line &&
          r.first(QUESTION, "请选择", "选择想要", "展开的话题") != null);
      String state;
      Point button;
      Choice choice = null;
      if (choosing) {
        state = "等待核对" + name + "的品茗选项";
        if (!tapped.isEmpty()) choice = readChoice(r.v, badges, Collections.singletonList(tapped));
        if (choice == null) choice = readChoice(r.v, badges, allowed);
        button = choice == null ? null : choice.point;
        if (choice != null) state = "选择「" + choice.label + "」";
      } else {
        state = line ? "继续" + name + "的对白" : "点开" + name + "的对白";
        // The dialogue panel can absorb taps on its text. The central scene also
        // advances the opening, and stays clear of both the return arrow and the choices.
        button = new Point(642, 284);
      }
      if (!tapped.isEmpty() && ((!choosing && line) || (choice != null && !tapped.equals(choice.label)))) {
        r.log("喝茶 · 已确认第 " + (++answered) + " 次选答「" + tapped + "」");
        tapped = ""; attempts = 0;
      }
      if (!previous.equals(state)) {
        r.progress(state); r.log("喝茶 · " + state);
        previous = state; next = 0;
        unreadableSince = r.elapsed();
        // A blank portrait can also be the short transition into results.
        if (!choosing && !line && answered > 0) next = unreadableSince + 1400;
      }
      if (choosing && button == null && r.elapsed() - unreadableSince >= 20000)
        throw new Exception("无法核对" + name + "的选项文字");
      if (button == null || r.elapsed() < next) continue;
      if (choice != null && attempts >= 5)
        throw new Exception("已核对「" + choice.label + "」，多次点选后仍停在同一题");
      r.navigate(button);
      if (choice != null) {
        tapped = choice.label; attempts++;
        allowed = replies.getOrDefault(tapped, options);
      }
      next = r.elapsed() + (choosing ? 1200 : 650);
    }
  }
}
