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

  boolean has(String key) throws Exception {
    return score(key, 0, 0, 4) >= .80;
  }

  Point center(String key) throws Exception {
    Rect b = bounds(key);
    return new Point(b.centerX(), b.centerY());
  }

  boolean emptyBossSlot() throws Exception {
    // The four plus icons have the same design and appear only in empty character slots.
    for (int dx : new int[] {0, 90, 179, 269}) if (score("bossSlots", dx, 0, 3) > .78) return true;
    return false;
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

  int missingCombatSlots(int expected) throws Exception {
    int vacant = 0, restricted = 0;
    for (int i = 0; i < 6; i++) {
      int dx = Math.round((i - 5) * 153.75f);
      if (score("prepVacant", dx, 0, 3) >= .82) vacant++;
      else if (score("prepRestricted", dx, 0, 3) >= .80) restricted++;
    }
    int available = 6 - restricted;
    return Math.max(0, Math.min(expected, available) - (available - vacant));
  }

  private static final Rect ENTRY_BUTTON = new Rect(937, 604, 1276, 710);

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
    return has("rosterMark") && (has("rosterFilters") || has("roster") || has("counter"));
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

  Page page() throws Exception {
    if (has("success") && has("rollEnd")) return Page.SUCCESS;
    if (has("stats") && has("statsOK")) return Page.STATS;
    if (has("shortTeam")) return Page.SHORT_TEAM;
    if (has("deploy")) return Page.DEPLOY;
    if ((has("battleHud") || has("battlePause") || has("battleRange"))
        && (has("auto") || has("fast") || has("onDuty") || has("autoEnabled") || manualBattle()))
      return Page.BATTLE;
    if (roster()) return Page.ROSTER;
    if (has("direction")) return Page.DIRECTION;
    if (has("bossPanel") || (has("bossPortrait") && (has("bossSlots") || has("bossAction"))))
      return Page.BOSS;
    if (has("bossList")) return Page.BOSSES;
    if (has("draft") && has("cardOK")) return Page.DRAFT;
    if (has("award")) return Page.AWARD;
    if (has("join")) return Page.JOIN;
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
    if (has("prep") && has("prepStage")) return Page.PREP;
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
