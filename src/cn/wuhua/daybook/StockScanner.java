package cn.wuhua.daybook;

import android.accessibilityservice.AccessibilityService;
import android.graphics.*;
import android.os.SystemClock;
import java.io.InputStream;
import java.util.*;

final class StockScanner {
  final Runner r;
  final Stock stock;
  final Set<String> wanted;
  StockShelf shelf;
  final Set<String> attempted = new LinkedHashSet<>();
  final Set<String> absent = new LinkedHashSet<>();
  final Map<String, String> seen = new LinkedHashMap<>();
  static final Rect ENTRY = new Rect(980, 625, 1125, 711), RAIL = new Rect(66, 197, 234, 426);
  static final int[] CENTERS = {245, 320, 394};

  StockScanner(Runner r) {
    this.r = r;
    stock = new Stock(r.svc, r.p.optString("pkg"), r.p.optString("phone"));
    wanted = stock.selected();
  }

  String scan() throws Exception {
    if (wanted.isEmpty()) return "跳过 · 未选择材料";
    shelf = new StockShelf(r.svc);
    try {
      for (int i = 0; i < Stock.GROUPS.length; i++) {
        List<Stock.Item> group = new ArrayList<>();
        Set<String> required = new LinkedHashSet<>();
        for (Stock.Item item : stock.items)
          if (item.group.equals(Stock.GROUPS[i])) {
            group.add(item);
            if (wanted.contains(item.name)) required.add(item.name);
          }
        if (required.isEmpty()) continue;
        String label = Stock.GROUPS[i];
        for (int pass = 0; pass < 2; pass++) {
          r.home();
          int groupId = i;
          Rect tab = new Rect(65, CENTERS[i] - 31, 234, CENTERS[i] + 31);
          r.openPage("物资库", () -> r.homeScreen() ? r.first(ENTRY, "@homeWarehouseLabel", "=物资库") : null,
              () -> r.exact(label, tab));
          r.openPage("库存分类 " + label, () -> r.exact(label, tab),
              () -> r.exact(label, new Rect(0,0,445,105)) != null
                  || r.has("stockHome") && StockShelf.selectedTab(r.v.pixels, groupId) ? new Point() : null);
          try (StockViewport layout = new StockViewport(r, i)) {
            r.stockViewport = layout;
            try { scanGroup(group, required); } finally { r.stockViewport = null; }
          }
          attempted.addAll(required);
          leave();
          if (seen.keySet().containsAll(required)) break;
          Set<String> missing = new LinkedHashSet<>(required);
          missing.removeAll(seen.keySet());
          r.log((pass == 0 ? "逐行复扫 · " : "本次未确认 · ") + label + " · " + String.join("、", missing));
        }
      }
    } finally {
      boolean stopped = r.svc.generation.get() != r.token;
      attempted.addAll(seen.keySet());
      if (!stopped || !attempted.isEmpty())
        stock.record(attempted, seen, System.currentTimeMillis(), absent);
    }
    String summary =
        "已更新 "
            + seen.size()
            + " / "
            + wanted.size()
            + " 种材料"
            + (absent.isEmpty() ? "" : "（含 " + absent.size() + " 种已确认未持有）");
    if (!seen.keySet().containsAll(wanted)) throw new Exception(summary + "，其余本次未确认");
    return summary;
  }

  boolean warehouse(String group) throws Exception {
    int tabs = 0;
    for (String tab : Stock.GROUPS) if (r.exact(tab, RAIL) != null) tabs++;
    return tabs >= 2
        || r.exact(group, new Rect(0, 0, 445, 105)) != null
        || (r.exact("物资库", new Rect(0, 0, 445, 105)) != null && tabs > 0);
  }

  void leave() throws Exception {
    for (int j = 0; j < 2; j++) {
      r.shot();
      if (r.homeScreen()) return;
      if (r.has("stockHome")) {
        r.touch(r.tpl("stockHome"));
        r.home();
        return;
      }
      r.svc.guard(r.token);
      if (!r.svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        throw new Exception("无法从物资库返回");
    }
    r.home();
  }

  void scanGroup(List<Stock.Item> group, Set<String> required) throws Exception {
    List<Icon> icons = new ArrayList<>();
    for (Stock.Item item : group) {
      try (InputStream in = r.svc.getAssets().open(item.file)) {
        Bitmap b = BitmapFactory.decodeStream(in);
        try {
          icons.add(new Icon(item.name, new Vision.Patch(b)));
        } finally {
          b.recycle();
        }
      }
    }
    Set<String> triedDetails = new HashSet<>();
    Grid previous = null;
    int groupId = Arrays.asList(Stock.GROUPS).indexOf(group.get(0).group);
    StockShelf.Coverage coverage = new StockShelf.Coverage();
    int stalled = 0;
    for (int page = 0; page < 160; page++) {
      r.progress(
          group.get(0).group
              + " · 第 "
              + (page + 1)
              + " 页 · 已读 "
              + seen.size()
              + "/"
              + wanted.size());
      Grid grid = settled(previous, group.get(0).group);
      if (previous == null && r.has("stockHome") && StockShelf.selectedTab(r.v.pixels, groupId)) {
        // Unity can remember the last scroll position when a warehouse category is reopened.
        for (int back = 0, still = 0; back < 160; back++) {
          StockShelf.Page start = shelf.page(r.v.pixels, groupId, stock.items);
          if (start.top || start.rows.isEmpty() || still >= 3) break;
          r.progress(group.get(0).group + " · 逐行回到顶部");
          scrollRow(false);
          Grid earlier = settled(grid, group.get(0).group);
          still = earlier.same(grid) ? still + 1 : 0;
          grid = earlier;
        }
      }
      if (previous != null && previous.same(grid)) {
        if (coverage.previous == null || !coverage.previous.bottom) {
          if (++stalled < 4) {
            r.progress(group.get(0).group + " · 列表未移动，重试逐行滑动");
            scrollRow(true);
            continue;
          }
          r.log(group.get(0).group + " · 未确认底部，保留未读项");
          break;
        }
        r.progress(group.get(0).group + " · 已确认列表末尾");
        if (coverage.complete() && StockShelf.selectedTab(r.v.pixels, groupId)) {
          for (String name : required)
            if (!coverage.present.contains(name) && !seen.containsKey(name)) {
              seen.put(name, "0");
              absent.add(name);
            }
        }
        break;
      }
      stalled = 0;
      previous = grid;
      List<Hit> currencies = new ArrayList<>();
      if (r.has("stockHome") && StockShelf.selectedTab(r.v.pixels, groupId)) {
        StockShelf.Page cards = shelf.page(r.v.pixels, groupId, stock.items);
        if (page == 0 && cards.rows.isEmpty() && emptyShelfLabel()) {
          r.shot();
          if (grid.same(new Grid(r.v.pixels))
              && r.has("stockHome")
              && StockShelf.selectedTab(r.v.pixels, groupId)
              && emptyShelfLabel()) {
            for (String name : required) {
              seen.put(name, "0");
              absent.add(name);
            }
            break;
          }
        }
        for (List<StockShelf.Cell> row : cards.rows)
          for (StockShelf.Cell cell : row) {
            r.svc.check(r.token);
            if (cell.key == null) {
              Hit match = cardIcon(r.v.pixels, icons, cell);
              if (match != null) {
                cell.key = match.name;
                cell.name = match.name;
              }
            }
            if (cell.name == null || !required.contains(cell.name) || seen.containsKey(cell.name))
              continue;
            Hit h = new Hit(cell.name, 356 + 150 * cell.col, cell.y - 42, 1);
            r.progress("读取" + cell.name + " · 已读 " + seen.size() + "/" + wanted.size());
            String q = readQuantity(r.v, h);
            if (!q.isEmpty()) seen.put(h.name, q);
            if (stock.needsExact(h.name, q) && triedDetails.add(h.name)) currencies.add(h);
          }
        coverage.add(cards);
        android.util.Log.d(
            "DAYBOOK_STOCK",
            "category="
                + groupId
                + " rows="
                + cards.rows.size()
                + " top="
                + cards.top
                + " bottom="
                + cards.bottom
                + " covered="
                + coverage.valid);
      } else {
        coverage.valid = false;
        for (int col = 0; col < 6; col++) {
          r.svc.check(r.token);
          List<Hit> hits = column(r.v.pixels, icons, col, required, r);
          r.v.recognized();
          for (Hit h : hits) {
            if (!required.contains(h.name) || seen.containsKey(h.name)) continue;
            r.progress("读取" + h.name + " · 已读 " + seen.size() + "/" + wanted.size());
            String q = readQuantity(r.v, h);
            logDecision(q.isEmpty() ? "unread" : "record");
            if (!q.isEmpty()) seen.put(h.name, q);
            if (stock.needsExact(h.name, q) && triedDetails.add(h.name)) currencies.add(h);
          }
        }
      }
      for (Hit h : currencies) readCoin(h, grid, group.get(0).group);
      boolean complete = seen.keySet().containsAll(required);
      logDecision(complete ? "finish" : "scroll");
      android.util.Log.d(
          "DAYBOOK_STOCK",
          "page="
              + (page + 1)
              + " read="
              + seen.size()
              + "/"
              + wanted.size()
              + " next="
              + (complete ? "finish" : "scroll"));
      if (complete) break;
      scrollRow(true);
    }
  }

  void scrollRow(boolean forward) throws Exception {
    // A warehouse row is 128px high on the normalized 1280px-wide game surface.
    r.svc.gesture(r.token, r.v.sx(800), r.v.sy(forward ? 615 : 491), r.v.sx(800), r.v.sy(forward ? 491 : 615),
        780, false, r.v.recognizedAt);
    r.sleep(280);
  }

  boolean emptyShelfLabel() throws Exception {
    return r.first(
            new Rect(350, 180, 1215, 613), "=暂无物品", "=暂无道具", "=该分类暂无物品", "=暂无资源", "=暂无票券", "=暂无徽章")
        != null;
  }

  // The name is on the green strip immediately below and to the left of the balance label.
  static String detailTitle(List<Ocr.Word> words, int[] pixels) {
    Set<String> candidates = new HashSet<>();
    for (Ocr.Word balance : words) {
      if (!CoinDetail.clean(balance.text).matches("^(库存|拥有|持有)[:：]?[0-9,，]*$")) continue;
      for (Ocr.Word word : words) {
        String text = CoinDetail.clean(word.text);
        int dy = word.box.centerY() - balance.box.centerY();
        if (dy < 19 || dy > 65 || word.box.left >= balance.box.left - 40
            || !text.matches("[\\p{IsHan}A-Za-z0-9·•—\\-]{2,24}")) continue;
        int green = 0, total = 0;
        for (int y = word.box.top; y < word.box.bottom; y += 3)
          for (int x = word.box.left; x < word.box.right; x += 3) {
            int rgb = pixels[y * 1280 + x], red = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
            if (g > red + 17 && b > red + 8) green++;
            total++;
          }
        if (total > 0 && green * 4 >= total) candidates.add(text);
      }
    }
    return candidates.size() == 1 ? candidates.iterator().next() : "";
  }

  static String detailAmount(Vision v, List<Ocr.Word> words, String title) throws Exception {
    if (title.isEmpty()) return "";
    String value = CoinDetail.read(words, title, "");
    if (!value.isEmpty()) return value;
    // Tiny isolated digits sometimes disappear in text detection. Read the entire balance badge
    // as one line and require the inventory label and all the digits to survive two crops.
    Set<String> values = new HashSet<>();
    int votes = 0;
    for (Ocr.Word w : words) {
      if (!CoinDetail.clean(w.text).matches("库存[:：]?")) continue;
      int cy = w.box.centerY(), cx = w.box.centerX();
      int right = w.box.right + 8, darkRun = 0;
      while (right < Math.min(1090, cx + 185)) {
        int light = 0;
        for (int dy : new int[]{-10, -7, 7, 10}) if (StockShelf.light(v.pixels[(cy+dy)*1280+right]) > 133) light++;
        darkRun = light < 2 ? darkRun + 1 : 0;
        if (darkRun >= 4) { right -= 3; break; }
        right++;
      }
      if (right < cx + 38 || right >= cx + 185) continue;
      for (int h : new int[]{9, 10, 11, 12, 14}) {
        int left = Math.max(0, w.box.left - 3);
        Bitmap line = Bitmap.createBitmap(v.image, left, cy-h, right-left, 2*h+1);
        try {
          String text = CoinDetail.clean(v.ocr.line(line, .70f));
          if (!text.matches("库存[:：]?[0-9][0-9,，]*")) continue;
          String number = CoinDetail.integer(text.replaceFirst("^库存[:：]?", ""));
          if (!number.isEmpty()) { values.add(number); votes++; }
        } finally { line.recycle(); }
      }
    }
    return votes >= 2 && values.size() == 1 ? values.iterator().next() : "";
  }

  static final class ShiftedShelf extends Exception {}

  void readCoin(Hit hit, Grid grid, String group) throws Exception {
    // Reacquire the card on a fresh frame after scanning all columns.
    r.shot();
    Grid current = new Grid(r.v.pixels);
    r.v.recognized();
    boolean unchanged = grid.same(current);
    if (!unchanged) return;

    boolean realWarehouse =
        r.has("stockHome")
            && StockShelf.selectedTab(r.v.pixels, Arrays.asList(Stock.GROUPS).indexOf(group));
    r.progress("读取" + hit.name + "详情");
    Point card = new Point(hit.x+55, hit.y+32);
    try {
      r.openPage(hit.name + "详情", () -> {
        if (grid.dimmed(r.v.pixels) || !warehouse(group)) return null;
        if (!grid.same(new Grid(r.v.pixels))) throw new ShiftedShelf();
        return card;
      }, () -> CoinDetail.titled(r.v.words(CoinDetail.PANEL), hit.name)
          && !grid.same(new Grid(r.v.pixels)) ? new Point() : null);
    } catch (ShiftedShelf changed) {
      return;
    }
    String gridValue = seen.getOrDefault(hit.name, ""), previous = "";
    for (int i = 0; i < 15; i++) {
      r.watch();
      if (grid.same(new Grid(r.v.pixels))) continue;
      List<Ocr.Word> words = r.v.words(new Rect(330, 95, 930, 380));
      if (!CoinDetail.titled(words, hit.name) || CoinDetail.read(words, hit.name, gridValue).isEmpty())
        words = r.v.words(CoinDetail.PANEL);
      String exact = CoinDetail.titled(words,hit.name) ? CoinDetail.read(words,hit.name,gridValue) : "";
      if (!exact.isEmpty() && exact.equals(previous)) { seen.put(hit.name,exact); break; }
      if (exact.isEmpty() && realWarehouse && hit.name.equals(detailTitle(words, r.v.pixels))) {
        exact = detailAmount(r.v, words, hit.name);
        if (!CoinDetail.compatible(gridValue, exact)) exact = "";
        if (!exact.isEmpty() && exact.equals(previous)) { seen.put(hit.name, exact); break; }
      }
      previous = exact;
    }
    r.progress("返回货币库存");
    long nextClose = 0;
    while (true) {
      r.watch();
      boolean shelfVisible = realWarehouse && r.has("stockHome")
          && StockShelf.selectedTab(r.v.pixels, Arrays.asList(Stock.GROUPS).indexOf(group))
          && !grid.dimmed(r.v.pixels);
      if (shelfVisible || (grid.same(new Grid(r.v.pixels)) && warehouse(group))) return;
      if (r.elapsed() < nextClose
          || !CoinDetail.titled(r.v.words(CoinDetail.PANEL), hit.name)) continue;
      if (realWarehouse && grid.dimmed(r.v.pixels)) r.navigate(new Point(1176,540));
      else if (r.has("stockCoinDialog") || r.txt("获取途径", new Rect(354,247,532,482)) != null)
        r.navigate(new Point(958,523));
      else r.back();
      nextClose = r.elapsed() + 1400;
    }
  }

  void logDecision(String action) {
    long recognized = r.v.recognizedAt;
    if (recognized > 0)
      android.util.Log.d(
          "DAYBOOK_STOCK",
          "decision="
              + action
              + " recognizeToDecision="
              + (SystemClock.uptimeMillis() - recognized));
  }

  Grid settled(Grid priorPage, String group) throws Exception {
    long start = SystemClock.uptimeMillis();
    Grid last = null;
    int stableFrames = 0;
    while (true) {
      r.watch();
      Grid next = new Grid(r.v.pixels);
      r.v.recognized();
      boolean stable = last != null && last.same(next);
      boolean stillOnPrior = priorPage != null && priorPage.same(next);
      stableFrames = stable ? stableFrames + 1 : 1;
      boolean ready = stableFrames >= 3 && (!stillOnPrior || SystemClock.uptimeMillis() - start > 1450);
      logDecision(ready ? "read" : "wait");
      if (ready && warehouse(group)) return next;
      last = next;
    }
  }

  // Compare samples in all six card columns. Small animation or compression changes
  // may occur in a stationary grid; meaningful changes within one column still count.
  static final class Grid {
    static final int W = 10, H = 57;
    final int[] samples = new int[6 * W * H];

    Grid(int[] pixels) {
      int i = 0;
      for (int col = 0; col < 6; col++)
        for (int row = 0; row < H; row++)
          for (int x = 0; x < W; x++)
            samples[i++] = pixels[(119 + row * 9) * 1280 + 360 + col * 150 + x * 11];
    }

    boolean dimmed(int[] pix) {
      int dark = 0, tested = 0;
      for (int y = 0; y < H; y += 3)
        for (int x = 0; x < W; x += 2) {
          int old = StockShelf.light(samples[5 * W * H + y * W + x]);
          if (old < 80) continue;
          int now = StockShelf.light(pix[(119 + y * 9) * 1280 + 1110 + x * 11]);
          tested++;
          if (now < old * .60 && now > old * .10) dark++;
        }
      return tested >= 10 && dark >= tested * .89;
    }

    boolean same(Grid other) {
      int total = 0;
      for (int col = 0; col < 6; col++) {
        int changed = 0;
        for (int i = col * W * H; i < (col + 1) * W * H; i++) {
          int a = samples[i], b = other.samples[i];
          if (Math.abs((a >> 16 & 255) - (b >> 16 & 255)) > 23
              || Math.abs((a >> 8 & 255) - (b >> 8 & 255)) > 23
              || Math.abs((a & 255) - (b & 255)) > 23) changed++;
        }
        if (changed > W * H * .105) return false;
        total += changed;
      }
      return total < samples.length * .032;
    }
  }

  static final class Icon {
    final String name;
    final Vision.Patch p;

    Icon(String name, Vision.Patch p) {
      this.name = name;
      this.p = p;
    }
  }

  static final class Hit {
    final String name;
    final int x, y;
    final double score;

    Hit(String name, int x, int y, double score) {
      this.name = name;
      this.x = x;
      this.y = y;
      this.score = score;
    }
  }

  // A scroll changes the vertical offset of every row. Search the complete strip for each
  // icon, and let unselected lookalikes compete before reading the winning card's count.
  static List<Hit> column(int[] pixels, List<Icon> icons, int col) {
    try {
      return column(pixels, icons, col, null, null);
    } catch (Exception unexpected) {
      throw new IllegalStateException(unexpected);
    }
  }

  private static List<Hit> column(
      int[] pixels, List<Icon> icons, int col, Set<String> selected, Runner runner)
      throws Exception {
    int left = 356 + 150 * col;
    List<Hit> candidates = new ArrayList<>();
    for (Icon icon : icons) {
      if (runner != null) runner.svc.check(runner.token);
      if (selected != null && !selected.contains(icon.name)) continue;
      Hit h = locate(pixels, icon, left, 100, 672 - icon.p.h);
      if (h != null) candidates.add(h);
    }
    // Unselected lookalikes can invalidate a hit. Search around each candidate
    // row instead of searching the entire column for every unselected item.
    if (selected != null && !candidates.isEmpty()) {
      List<Hit> wanted = new ArrayList<>(candidates);
      for (Icon icon : icons) {
        if (runner != null) runner.svc.check(runner.token);
        if (selected.contains(icon.name)) continue;
        for (Hit h : wanted) {
          Hit alternate =
              locate(
                  pixels, icon, left, Math.max(100, h.y - 63), Math.min(672 - icon.p.h, h.y + 63));
          if (alternate != null) candidates.add(alternate);
        }
      }
    }
    candidates.sort((a, b) -> Double.compare(b.score, a.score));
    List<Hit> result = new ArrayList<>();
    for (Hit h : candidates) {
      if (selected != null && !selected.contains(h.name)) continue;
      boolean clear = true;
      for (Hit rival : candidates)
        if (rival != h && Math.abs(h.y - rival.y) < 64 && rival.score > h.score - .035) {
          clear = false;
          break;
        }
      if (clear) result.add(h);
    }
    return result;
  }

  static Hit cardIcon(int[] pixels, List<Icon> icons, StockShelf.Cell cell) {
    Hit best = null;
    double runnerUp = 0;
    for (Icon icon : icons) {
      Hit candidate =
          locate(
              pixels,
              icon,
              356 + 150 * cell.col,
              Math.max(100, cell.y - 65),
              Math.min(672 - icon.p.h, cell.y - 12));
      if (candidate == null) continue;
      if (best == null || candidate.score > best.score) {
        if (best != null) runnerUp = best.score;
        best = candidate;
      } else runnerUp = Math.max(runnerUp, candidate.score);
    }
    return best != null && best.score >= .875 && best.score - runnerUp >= .055 ? best : null;
  }

  static Hit locate(int[] pixels, Icon icon, int left, int y0, int y1) {
    Vision.Patch p = icon.p;
    double best = .79;
    int hitY = -1, maxX = left + 114 - p.w;
    for (int y = y0; y <= y1; y += 2)
      for (int x = left; x <= maxX; x += 2) {
        if (p.score(pixels, x, y) < .57) continue;
        for (int yy = Math.max(100, y - 1); yy <= Math.min(672 - p.h, y + 1); yy++)
          for (int xx = Math.max(left, x - 1); xx <= Math.min(maxX, x + 1); xx++) {
            double score = p.score(pixels, xx, yy);
            if (score > best) {
              best = score;
              hitY = yy;
            }
          }
      }
    return hitY < 0 ? null : new Hit(icon.name, left, hitY, best);
  }

  static String readQuantity(Vision v, Hit h) throws Exception {
    Map<String, Integer> votes = new HashMap<>();
    for (int offset = 70; offset <= 110; offset += 4) {
      int y = h.y + offset;
      if (y + 24 > 691) continue;
      Bitmap crop = Bitmap.createBitmap(v.image, h.x + 15, y, 102, 24);
      try {
        String q = Stock.quantity(v.ocr.line(crop, .68f));
        if (!q.isEmpty()) votes.put(q, votes.getOrDefault(q, 0) + 1);
      } finally {
        crop.recycle();
      }
    }
    v.recognized();
    String best = "";
    int high = 0, runnerUp = 0;
    for (Map.Entry<String, Integer> vq : votes.entrySet()) {
      int n = vq.getValue();
      if (n > high) {
        runnerUp = high;
        high = n;
        best = vq.getKey();
      } else runnerUp = Math.max(runnerUp, n);
    }
    return high >= 2 && high > runnerUp ? best : "";
  }
}
