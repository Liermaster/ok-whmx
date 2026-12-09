package cn.wuhua.daybook;

import android.graphics.*;
import android.os.SystemClock;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class GameReader {
  final Runner r;
  final Store store;
  final ShelfRewards rewards;
  final Set<String> names = new HashSet<>(),
      events = new HashSet<>(),
      sections = new HashSet<>(),
      mapStages = new HashSet<>();
  Set<String> roster = new LinkedHashSet<>();
  String event = "", section = "", lastScene = "", lastProof = "", verifiedPhone = "";
  int rolesAdded = 0;
  final Map<String, String> editions = new HashMap<>();
  final Map<Point, byte[]> unidentified = new LinkedHashMap<>();
  String lastShelf = "", pendingItem = "";
  final Set<String> checkedStages = new LinkedHashSet<>();
  final Set<String> inspectedEvents = new HashSet<>();
  final int[][] priorBanners = new int[2][];
  final String[] homeLabels = {"", ""};
  int inspected;
  final Set<String> pending = new LinkedHashSet<>();
  boolean eventsOnly;
  String startedAtEvent = "", requestedSection = "";
  String pendingTitle = "";
  int pendingSlot = -1;
  long epoch;

  GameReader(Runner r) throws Exception {
    this(r, r.store);
  }

  GameReader(Runner r, Store store) throws Exception {
    this.r = r;
    this.store = store;
    rewards = new ShelfRewards(store);
    GameData data = new GameData(store);
    for (int i = 0; i < data.people.length(); i++)
      names.add(data.people.getJSONObject(i).getString("name"));
    events.addAll(data.eventStatus.keySet());
    editions.putAll(data.editions);
    epoch = r == null || r.svc == null ? 0 : r.svc.focusEpoch;
  }

  static final class Screen {
    final List<Ocr.Word> words;
    String identified = "";

    Screen(List<Ocr.Word> w) {
      words = w;
    }

    Ocr.Word exact(String text, int x1, int y1, int x2, int y2) {
      for (Ocr.Word w : words)
        if (inside(w, x1, y1, x2, y2) && w.text.trim().equals(text)) return w;
      return null;
    }

    boolean has(String t) {
      for (Ocr.Word w : words) if (w.text.trim().equals(t)) return true;
      return false;
    }

    static boolean inside(Ocr.Word w, int x, int y, int xx, int yy) {
      return w.box.centerX() >= x
          && w.box.centerX() <= xx
          && w.box.centerY() >= y
          && w.box.centerY() <= yy;
    }

    String title() {
      if (!identified.isEmpty()) return identified;
      if (EventLayout.overview(this)) {
        String centered = "";
        for (Ocr.Word w : words) {
          String n = EventLayout.clean(w.text);
          if (n.startsWith("活动名称：") || n.startsWith("活动名称:")) {
            String named = n.substring(5).trim();
            if (PublicUpdates.name(named)) return named;
          }
          if (inside(w, 365, 8, 915, 108)
              && PublicUpdates.name(n)
              && !n.matches(".*(?:返回|活动总览|关卡|活动时间|主页|材料|更新|日课|日常助手|公告|详情|待核).*")) {
            if (!centered.isEmpty() && !centered.equals(n)) centered = "?";
            else centered = n;
          }
        }
        if (PublicUpdates.name(centered)) return centered;
      }
      for (Ocr.Word w : words)
        if ((inside(w, 80, 12, 175, 51)
                || (w.box.left >= 64 && w.box.left <= 112 && inside(w, 80, 12, 345, 51)))
            && PublicUpdates.name(w.text.trim())
            && !w.text.trim().equals("返回")) return w.text.trim();
      return "";
    }

    boolean notice() {
      return has("活动公告") && (has("冬谷资讯") || has("系统公告"));
    }

    boolean roster() {
      return title().equals("器者列表") && (has("关心") || has("稀有度"));
    }

    boolean detail() {
      return title().equals("器者") && has("器者档案") && has("深造");
    }

    boolean notebook() {
      return title().equals("茶室") && has("茶友记录") && has("感应等级");
    }

    boolean prep() {
      return preparation()
          && (exact("固定", 38, 300, 111, 450) != null && exact("随机", 38, 465, 111, 590) != null
              || EventLayout.textDrops(this, "固定") != null
                  && EventLayout.textDrops(this, "随机") != null);
    }

    boolean preparation() {
      return !EventLayout.prepTitle(this).isEmpty() && (has("速通") || has("扫荡"));
    }

    Ocr.Word rewardTab() {
      Ocr.Word moved = EventLayout.unique(this, "物资奖励");
      if (moved != null) return moved;
      Ocr.Word rewards = exact("奖励", 960, 540, 1040, 600);
      return rewards != null && exact("物资", 960, 525, 1040, 562) != null
          ? rewards
          : exact("物资奖励", 937, 500, 1087, 610);
    }

    Ocr.Word node(String name) {
      for (Ocr.Word w : words)
        if (inside(w, 10, 76, 1270, 675) && stageName(w.text).equals(name)) return w;
      return null;
    }

    List<Ocr.Word> cards() {
      List<Ocr.Word> out = new ArrayList<>();
      for (Ocr.Word w : words) {
        int y = w.box.centerY(), x = w.box.centerX();
        if (x > 38
            && x < 1240
            && (Math.abs(y - 342) < 15 || Math.abs(y - 655) < 15)
            && PublicUpdates.name(w.text.trim())) out.add(w);
      }
      return out;
    }

    String detailName() {
      for (Ocr.Word w : words)
        if (inside(w, 195, 601, 492, 644) && PublicUpdates.name(w.text.trim()))
          return w.text.trim();
      return "";
    }

    JSONObject noticeEvent() throws Exception {
      if (!notice()) return null;
      String announced = "";
      LocalDate date = null;
      for (Ocr.Word w : words) {
        String t = w.text.trim();
        if (inside(w, 120, 98, 285, 138) && t.matches("\\d{4}/\\d{2}/\\d{2}"))
          date = LocalDate.parse(t.replace('/', '-'));
        if (inside(w, 375, 220, 1200, 620)) {
          String n = PublicUpdates.match("[「【]([^」】]+)[」】]\\s*(?:主题|限时)活动", t);
          if (!n.isEmpty()) announced = n;
        }
      }
      if (date == null || !PublicUpdates.name(announced)) return null;
      for (Ocr.Word header : words) {
        if (!inside(header, 370, 245, 1180, 620)
            || !header.text.replaceFirst("^[一二三四五六七八九十0-9]+[、.．]\\s*", "").trim().equals(announced))
          continue;
        for (Ocr.Word w : words)
          if (inside(w, 370, header.box.centerY() + 8, 1180, header.box.centerY() + 41)
              && w.text.contains("活动时间"))
            return PublicUpdates.period(announced, w.text.replace(" ", ""), date, "游戏内活动公告");
      }
      return null;
    }

    String itemTitle() {
      boolean inventory = false;
      for (Ocr.Word w : words)
        if (inside(w, 744, 230, 880, 280) && w.text.contains("库存")) inventory = true;
      if (!inventory) return "";
      for (Ocr.Word w : words) {
        String n = w.text.trim();
        if (w.box.left >= 490
            && w.box.left < 550
            && inside(w, 505, 282, 820, 328)
            && n.matches("[\\p{IsHan}A-Za-z0-9ⅠⅡⅢⅣⅤ·\\-]{2,24}")) return n;
      }
      return "";
    }

    static String stageName(String s) {
      s = s.trim().replaceFirst("^[X×✕]\\s*(?=[\\p{IsHan}])", "").replaceAll("\\s+", "");
      if (s.matches("(?:[A-Za-z]{1,5})?[0-9]{1,2}-[0-9]{1,3}")) return s;
      return s.matches("[\\p{IsHan}A-Za-z]{1,12}[·•.\\-][0-9]{1,3}")
          ? s.replaceAll("[•.\\-]", "·")
          : "";
    }

    Set<String> stageLabels() {
      Set<String> a = new LinkedHashSet<>();
      for (Ocr.Word w : words)
        if (inside(w, 10, 76, 1270, 675)) {
          String n = stageName(w.text);
          if (!n.isEmpty()) a.add(n);
        }
      return a;
    }
  }

  void clearContext() {
    event = section = lastProof = lastScene = verifiedPhone = requestedSection = "";
    pendingTitle = "";
    pendingSlot = -1;
    Arrays.fill(priorBanners, null);
    unidentified.clear();
    lastShelf = pendingItem = "";
    roster.clear();
    sections.clear();
    mapStages.clear();
  }

  Screen read() throws Exception {
    r.shot();
    r.svc.check(r.token);
    if (epoch != r.svc.focusEpoch) {
      clearContext();
      epoch = r.svc.focusEpoch;
    }
    return new Screen(r.v.words(Runner.ALL));
  }

  static Point center(Ocr.Word w) {
    return w == null ? null : new Point(w.box.centerX(), w.box.centerY());
  }

  boolean confirmed(String value) {
    boolean yes = value.equals(lastProof);
    lastProof = value;
    return yes;
  }

  String observe(Screen f, int[] pixels, boolean home) throws Exception {
    if (!home) {
      String title = EventLayout.heading(f, events);
      boolean map = !f.stageLabels().isEmpty() && !f.preparation();
      if (map
          && !requestedSection.isEmpty()
          && !EventLayout.heading(f, Arrays.asList("关卡选择", "关卡列表", "关卡一览", "挑战地图")).isEmpty())
        f.identified = requestedSection;
      else if (!title.isEmpty() && EventLayout.overview(f)) f.identified = title;
      else if (!event.isEmpty() && map) {
        String branch = EventLayout.heading(f, sections);
        if (!branch.isEmpty()) f.identified = branch;
      }
      if (f.preparation()) f.identified = "战前准备";
    }
    String scene = f.title();
    if (scene.isEmpty() && !home && !requestedSection.isEmpty() && !f.has("登录") && !f.has("切换账号")) {
      lastScene = lastProof = "";
      return "";
    }
    String item = f.itemTitle();
    if (!item.isEmpty() && !unidentified.isEmpty() && !lastShelf.isEmpty()) {
      if (item.equals(pendingItem)) {
        byte[] popup = ShelfRewards.sample(pixels, 430, 325, 1.3);
        int best = 1000, next = 1000;
        byte[] hit = null;
        for (byte[] ref : unidentified.values()) {
          int d = ShelfRewards.gap(ref, popup);
          if (d < best) {
            if (hit != null && ShelfRewards.gap(hit, ref) > 8) next = best;
            best = d;
            hit = ref;
          } else if (hit != null && ShelfRewards.gap(hit, ref) > 8) next = Math.min(next, d);
        }
        if (best <= 20 && next - best >= 5) rewards.learn(item, hit);
      }
      pendingItem = item;
      lastScene = "掉落物详情";
      return lastScene;
    }
    pendingItem = "";
    if (!f.prep()) {
      lastShelf = "";
      unidentified.clear();
    }
    if (!home && !scene.isEmpty() && r != null && back(f) != null) {
      if (lastScene.equals("主页")) {
        pendingSlot =
            !homeLabels[0].equals(homeLabels[1])
                ? scene.equals(homeLabels[0]) ? 0 : scene.equals(homeLabels[1]) ? 1 : -1
                : -1;
        pendingTitle = scene;
      } else if (pendingSlot >= 0 && pendingTitle.equals(scene)) {
        bindBanner(pendingSlot, priorBanners[pendingSlot], scene);
        pendingSlot = -1;
      } else pendingSlot = -1;
    } else pendingSlot = -1;
    if (!home
        && event.isEmpty()
        && requestedSection.isEmpty()
        && f.stageLabels().isEmpty()
        && !events.contains(scene)
        && EventLayout.overview(f)
        && !f.notice()
        && PublicUpdates.name(scene)
        && !scene.equals("活动总览")
        && scene.equals(lastScene)
        && r != null
        && back(f) != null) events.add(scene);
    if (f.notice()) {
      scene = "活动公告";
      JSONObject a = f.noticeEvent();
      if (a != null && confirmed("公告" + a.toString())) {
        String n = a.getString("name");
        events.add(n);
        if (Discovery.remember(store, "events", n, a) || !editions.containsKey(n))
          editions.putAll(new GameData(store).editions);
      }
      event = section = "";
      sections.clear();
      mapStages.clear();
    } else if (f.roster()) {
      scene = "器者列表";
      roster.clear();
      for (Ocr.Word w : f.cards()) roster.add(w.text.trim());
      event = section = lastProof = "";
    } else if (f.detail()) {
      String n = f.detailName();
      scene = "器者详情";
      if (!n.isEmpty()
          && (names.contains(n) || roster.contains(n) || f.exact(n, 190, 645, 495, 680) != null)
          && confirmed("器者" + n)) {
        if (names.add(n)) {
          Discovery.recordRole(store, n, "游戏内器者资料");
          rolesAdded++;
        }
        if (!verifiedPhone.isEmpty())
          for (Ocr.Word w : f.words)
            if (Screen.inside(w, 44, 180, 66, 208) && w.text.matches("[1-9]|10"))
              store.setFavor(r.p, n, w.text);
      }
    } else if (f.notebook()) {
      scene = "茶友记录";
      for (Ocr.Word w : f.words)
        if (Screen.inside(w, 1000, 170, 1120, 680)
            && names.contains(w.text)
            && !verifiedPhone.isEmpty()) {
          for (Ocr.Word level : f.words)
            if (Screen.inside(level, 1135, w.box.centerY() + 5, 1173, w.box.centerY() + 25)
                && level.text.matches("[1-9]|10")) store.setFavor(r.p, w.text, level.text);
        }
    } else if (events.contains(scene) && EventLayout.overview(f)) {
      event = scene;
      section = "";
      mapStages.clear();
      sections.clear();
      for (Ocr.Word w : f.words)
        if (Screen.inside(w, 10, 80, 1270, 675)) {
          String s = EventLayout.clean(w.text);
          if (PublicUpdates.name(s)) sections.add(s);
        }
      mapStages.addAll(f.stageLabels());
    } else if (!event.isEmpty() && sections.contains(scene) && !f.stageLabels().isEmpty()) {
      section = scene;
      mapStages.clear();
      mapStages.addAll(f.stageLabels());
      lastProof = "";
    } else if (f.prep() && !event.isEmpty() && !mapStages.isEmpty()) {
      for (Ocr.Word w : f.words)
        if (Screen.inside(w, 10, 56, 1270, 660)) {
          String name = Screen.stageName(w.text);
          if (!mapStages.contains(name)) continue;

          rewards.scope(event + "/" + editions.get(event));
          unidentified.clear();
          for (String kind : new String[] {"固定", "随机"}) {
            Ocr.Word label =
                kind.equals("固定")
                    ? f.exact(kind, 38, 300, 111, 450)
                    : f.exact(kind, 38, 465, 111, 590);
            if (label == null) continue;
            int y = label.box.centerY() + 11;
            for (int i = 0; i < 6; i++) {
              int x = 200 + 115 * i;
              if (rewards.item(pixels, x, y) == null)
                unidentified.put(new Point(x, y), ShelfRewards.sample(pixels, x, y, 1));
            }
          }
          lastShelf = stageKey(name);
          JSONObject stage = readStage(f, pixels, name);
          if (stage == null) stage = stageIdentity(name).put("verified", false);
          if (confirmed(stage.toString())) {
            String key = stageKey(name);
            if (stage.optBoolean("verified")) checkedStages.add(key);
            Discovery.remember(
                store, editions.containsKey(event) ? "stages" : "pendingStages", key, stage);
          }
        }
    } else {
      if (home) {
        scene = "主页";
        String nick = PhoneGate.nickname(r.v);
        if (!store.uniqueNickname(r.p, store.profiles(), nick)) verifiedPhone = "";
        else if (confirmed("主页" + nick)) verifiedPhone = r.p.optString("phone");
        rememberBanners(f, pixels);
        event = section = "";
        roster.clear();
        sections.clear();
        mapStages.clear();
      } else {
        // A changed screen breaks the chain linking a personal reading or reward to a previous
        // page.
        if (!scene.equals("感应") && !scene.equals("战前准备")) {
          event = section = "";
          roster.clear();
          mapStages.clear();
          sections.clear();
        }
        if (scene.isEmpty() || f.has("登录") || f.has("切换账号")) verifiedPhone = "";
        lastProof = "";
      }
    }
    lastScene = scene;
    return scene;
  }

  JSONObject readStage(Screen f, int[] pixels, String n) throws Exception {
    int cost = EventLayout.cost(f);
    if (cost < 0) return null;
    JSONArray a = EventLayout.textDrops(f, "固定"), b = EventLayout.textDrops(f, "随机");
    if (a == null || b == null) {
      Ocr.Word fixed = f.exact("固定", 38, 300, 111, 450), rand = f.exact("随机", 38, 465, 111, 590);
      if (fixed == null || rand == null) return null;
      rewards.scope(event + "/" + editions.get(event));
      a = rewards.row(pixels, fixed.box.centerY() + 11);
      b = rewards.row(pixels, rand.box.centerY() + 11);
    }
    if (a == null || b == null || a.length() + b.length() == 0) return null;
    return stageIdentity(n)
        .put("verified", true)
        .put("cost", cost)
        .put("repeatable", true)
        .put("fixed", a)
        .put("random", b)
        .put(
            "note",
            EventLayout.textDrops(f, "固定") == null ? "游戏内重复掉落，数量待核" : "游戏内关卡详情，未标数量的材料数量待核");
  }

  String stageKey(String n) {
    return event + (section.isEmpty() ? "" : "／" + section) + "\n" + n;
  }

  Point back(Screen f) throws Exception {
    Point label = EventLayout.back(f);
    if (label != null) return label;
    return r.tpl("readEventBack");
  }

  void previous(Screen f) throws Exception {
    Point arrow = back(f);
    if (arrow == null) throw new Exception("当前页面的返回入口待核对");
    r.touch(arrow);
  }

  JSONObject stageIdentity(String name) throws Exception {
    JSONObject audit =
        Discovery.group(Discovery.layer(store, "seen"), "audits").optJSONObject(event);
    String ed = editions.get(event);
    return new JSONObject()
        .put("event", event)
        .put("section", section)
        .put("name", name)
        .put("edition", ed)
        .put(
            "round",
            audit != null && audit.optString("edition").equals(ed) ? audit.optString("round") : "");
  }

  Point rewardTab(Screen screen) throws Exception {
    if (!screen.preparation() || screen.prep()) return null;
    Point text = center(screen.rewardTab());
    return text != null ? text : r.first(Runner.ALL, "@readRewardTab", "@readRewardTabDim");
  }

  String summary() {
    return (eventsOnly ? "" : "新器者 " + rolesAdded + " 位 · ")
        + (startedAtEvent.isEmpty() ? "主页入口 " + inspected + " 个" : startedAtEvent)
        + " · 已核关卡 "
        + checkedStages.size()
        + " 个"
        + (pending.isEmpty() ? "" : " · 待核：" + String.join("、", pending));
  }

  void rememberBanners(Screen f, int[] pixels) throws Exception {
    HomeBanners band = HomeBanners.locate(pixels);
    if (band == null) return;
    int[][] current = {band.sample(pixels, 0), band.sample(pixels, 1)};
    boolean stable =
        HomeBanners.same(priorBanners[0], current[0])
            && HomeBanners.same(priorBanners[1], current[1]);
    priorBanners[0] = current[0];
    priorBanners[1] = current[1];
    if (!stable) return;
    JSONObject saved = Discovery.group(Discovery.layer(store, "seen"), "banners");
    for (int i = 0; i < 2; i++) {
      String key = Integer.toString(i + 1), label = HomeBanners.label(f, band.center(i));
      JSONObject old = saved.optJSONObject(key);
      int[] oldArt = old == null ? null : HomeBanners.read(old.optJSONArray("art"));
      boolean same = band.matches(oldArt, pixels, i);
      if (!same
          && old != null
          && editions.containsKey(old.optString("page"))
          && !band.matches(oldArt, pixels, 1 - i)) {
        String previous = old.getString("page");
        Discovery.remember(
            store,
            "audits",
            previous,
            new JSONObject()
                .put("name", previous)
                .put("edition", editions.get(previous))
                .put("round", UUID.randomUUID().toString()));
      }
      if (!same
          || !HomeBanners.same(oldArt, current[i])
          || !label.isEmpty() && old.optString("label").isEmpty()) {
        JSONObject replacement =
            same ? old : new JSONObject().put("art", HomeBanners.json(current[i]));
        JSONObject other = saved.optJSONObject(Integer.toString(2 - i));
        if (!same
            && other != null
            && other.has("page")
            && band.matches(HomeBanners.read(other.optJSONArray("art")), pixels, i))
          replacement.put("page", other.getString("page"));
        replacement.put("art", HomeBanners.json(current[i]));
        if (!same || !label.isEmpty()) replacement.put("label", label);
        Discovery.remember(store, "banners", key, replacement);
      }
      homeLabels[i] = label;
    }
  }

  void bindBanner(int i, int[] art, String title) throws Exception {
    String key = Integer.toString(i + 1);
    JSONObject record =
        Discovery.group(Discovery.layer(store, "seen"), "banners").optJSONObject(key);
    if (record == null || !HomeBanners.same(HomeBanners.read(record.optJSONArray("art")), art))
      return;
    record.put("page", title);
    Discovery.remember(store, "banners", key, record);
  }

  void visitBanners(boolean inspectMaps) throws Exception {
    for (int i = 0; i < 2; i++) {
      Screen s = sample();
      if (!lastScene.equals("主页")) throw new Exception("活动入口检查需从主页开始");
      HomeBanners layout = HomeBanners.locate(r.v.pixels);
      if (layout == null) {
        pending.add("主页横幅");
        continue;
      }
      int[] art = layout.sample(r.v.pixels, i);
      if (inspectMaps) {
        JSONObject slot =
            Discovery.group(Discovery.layer(store, "seen"), "banners")
                .optJSONObject(Integer.toString(i + 1));
        if (slot == null
            || slot.optString("page").isEmpty()
            || !layout.matches(HomeBanners.read(slot.optJSONArray("art")), r.v.pixels, i)) continue;
      }
      s = sample();
      layout = HomeBanners.locate(r.v.pixels);
      if (!lastScene.equals("主页") || layout == null || !layout.matches(art, r.v.pixels, i))
        continue;
      r.progress("核对主页第 " + (i + 1) + " 个活动入口");
      r.xy(132, layout.center(i));
      r.sleep(420);
      long deadline = SystemClock.elapsedRealtime() + 6500;
      String prior = "";
      boolean recognized = false;
      while (SystemClock.elapsedRealtime() < deadline) {
        Screen landing = sample();
        String title = landing.title();
        if (!lastScene.equals("主页") && PublicUpdates.name(title) && back(landing) != null) {
          if (title.equals(prior)) {
            bindBanner(i, art, title);
            if (!inspectMaps) inspected++;
            if (inspectMaps && inspectedEvents.add(title)) {
              if (EventLayout.overview(landing)) {
                String status = new GameData(store).eventStatus.getOrDefault(title, "");
                if (status.isEmpty() || status.equals("开放中")) {
                  events.add(title);
                  observe(landing, r.v.pixels, false);
                  if (status.isEmpty()) pending.add(title + "开放时间");
                  new EventMaps(this).inspect(title, landing);
                  waitPage(title);
                }
              } else pending.add(title + "活动布局");
            }
            previous(sample());
            waitPage("主页");
            recognized = true;
            break;
          }
          prior = title;
        } else prior = "";
        r.sleep(150);
      }
      if (!recognized && !lastScene.equals("主页")) {
        Screen unknown = sample();
        pending.add("横幅 " + (i + 1) + " 标题");
        Point back = back(unknown);
        if (back == null) throw new Exception("当前入口的返回按钮未确认，已停止翻看");
        r.progress("横幅标题待核，返回主页");
        r.touch(back);
        waitPage("主页");
      }
    }
  }

  Screen sample() throws Exception {
    Screen s = read();
    observe(s, r.v.pixels, r.homeScreen());
    return s;
  }

  String browse() throws Exception {
    r.stage("随我浏览", "在游戏内浏览，点停止即可结束");
    for (; ; ) {
      Screen s = sample();
      r.progress((lastScene.isEmpty() ? "等待资料页面" : lastScene) + " · " + summary());
      r.sleep(750);
    }
  }

  Screen waitPage(String title) throws Exception {
    long until = SystemClock.elapsedRealtime() + 5500;
    do {
      Screen f = sample();
      if (lastScene.equals(title)) return f;
      r.sleep(160);
    } while (SystemClock.elapsedRealtime() < until);
    throw new Exception("未确认" + title + "，已停止翻页");
  }

  void returnHome(Screen s) throws Exception {
    if (s.notice()) {
      Ocr.Word x = s.exact("X", 1110, 48, 1228, 139);
      if (x == null) throw new Exception("未识别公告关闭按钮");
      r.touch(center(x));
    } else if (s.roster()) r.xy(55, 32);
    else throw new Exception("当前页面不能自动返回");
    waitPage("主页");
  }

  String scan() throws Exception {
    eventsOnly = r.p.optBoolean("eventOnly");
    r.stage(eventsOnly ? "检查活动更新" : "只读查更新", "核对游戏内活动入口");

    Screen first = sample();
    if (eventsOnly && first.title().isEmpty() && !lastScene.equals("主页") && !first.notice()) {
      long deadline = SystemClock.elapsedRealtime() + 45000;
      r.progress("等待游戏主页或活动总览");
      while (SystemClock.elapsedRealtime() < deadline
          && first.title().isEmpty()
          && !lastScene.equals("主页")
          && !first.notice()) {
        if (first.has("登录") || first.has("进入游戏")) r.progress("请在游戏中完成登录，进入主页后继续检查");
        r.sleep(350);
        first = sample();
      }
    }
    if (eventsOnly
        && EventLayout.overview(first)
        && !first.notice()
        && !lastScene.equals("主页")
        && PublicUpdates.name(first.title())
        && back(first) != null) {
      String name = first.title();
      Screen second = sample();
      if (!second.title().equals(name) || !EventLayout.overview(second))
        throw new Exception("活动页标题待核对");
      String status = new GameData(store).eventStatus.getOrDefault(name, "");
      if (!status.isEmpty() && !status.equals("开放中")) return name + " · " + status;
      if (status.isEmpty()) pending.add(name + "开放时间");
      startedAtEvent = name;
      events.add(name);
      observe(second, r.v.pixels, false);
      new EventMaps(this).inspect(name, second);
      return summary();
    }
    if (!lastScene.equals("主页") && !first.roster() && !first.notice())
      throw new Exception("请从游戏主页、活动公告或器者列表开始");
    if (lastScene.equals("主页")) {
      sample();
      visitBanners(false);
      sample();
      if (!lastScene.equals("主页")) throw new Exception("主页已切换");
      Point notice = r.exact("公告", new Rect(0, 590, 110, 710));
      if (notice == null) notice = r.tpl("readHomeNotice");
      if (notice == null) pending.add("活动公告入口");
      else {
        r.touch(notice);
        first = waitPage("活动公告");
      }
    }
    if (first.notice()) {
      Set<String> visited = new HashSet<>();
      for (int i = 0; i < 7; i++) {
        Screen s = sample();
        if (!s.notice()) throw new Exception("公告已切换");
        sample();
        if (!lastScene.equals("活动公告")) throw new Exception("公告已关闭");
        Ocr.Word next = null;
        for (Ocr.Word w : s.words)
          if (Screen.inside(w, 120, 145, 355, 584)
              && w.text.contains("活动")
              && visited.add(w.text)) {
            next = w;
            break;
          }
        if (next == null) break;
        r.touch(center(next));
        r.sleep(300);
      }
      returnHome(sample());
      first = sample();
    }
    if (eventsOnly && first.roster()) returnHome(first);
    if (lastScene.equals("主页")) {
      visitBanners(true);
      if (eventsOnly) return summary();
      sample();
      Point list = r.exact("器者", new Rect(944, 64, 1087, 240));
      if (list == null) list = r.tpl("readHomeRoster");
      if (list == null) throw new Exception("未识别主页器者入口");
      r.touch(list);
      first = waitPage("器者列表");
    }
    Set<String> attempted = new HashSet<>();
    String previous = "";
    for (int i = 0; i < 32; i++) {
      Screen s = sample();
      if (!s.roster()) throw new Exception("未确认器者列表");
      String signature = roster.toString();
      if (signature.equals(previous)) break;
      previous = signature;
      for (Ocr.Word w : s.cards()) {
        String n = w.text.trim();
        if (names.contains(n) || !attempted.add(n)) continue;
        Screen check = sample();
        if (!check.roster()) throw new Exception("器者列表已切换");
        Ocr.Word hit =
            check.exact(
                n,
                w.box.centerX() - 16,
                w.box.centerY() - 15,
                w.box.centerX() + 16,
                w.box.centerY() + 15);
        if (hit == null) continue;
        r.touch(center(hit));
        Screen d = waitPage("器者详情");
        d = sample();
        if (!d.detail()) throw new Exception("未确认器者详情");
        r.xy(55, 32);
        waitPage("器者列表");
      }
      if (!sample().roster()) throw new Exception("器者列表已切换");
      r.progress("翻看器者列表 · 第 " + (i + 1) + " 页");
      r.swipe(1090, 435, 300, 435);
      r.sleep(330);
    }
    returnHome(sample());
    return summary();
  }
}
