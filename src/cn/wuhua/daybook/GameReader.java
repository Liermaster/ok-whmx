package cn.wuhua.daybook;

import android.graphics.*;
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
  int learnedNodes;
  Set<String> roster = new LinkedHashSet<>();
  String event = "", section = "", lastScene = "", lastProof = "", verifiedPhone = "";
  int rolesAdded = 0;
  final Map<String, String> editions = new HashMap<>();
  final Map<Point, byte[]> unidentified = new LinkedHashMap<>();
  String lastShelf = "", pendingItem = "";
  final Set<String> checkedStages = new LinkedHashSet<>();
  final Set<String> inspectedEvents = new HashSet<>();
  final int[][] priorBanners = new int[3][];
  final String[] homeLabels = {"", "", ""};
  int inspected;
  final Set<String> pending = new LinkedHashSet<>();
  boolean eventsOnly;
  String startedAtEvent = "", requestedSection = "";
  String pendingTitle = "", currentTab = "", requestedStage = "";
  String observedMapTitle = "";
  final Set<String> announcedThemes = new LinkedHashSet<>();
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
    List<Ocr.Word> vertical=Collections.emptyList();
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
      for (Ocr.Word w : words) {
        String n = EventLayout.clean(w.text);
        if (w.box.left >= 24 && w.box.left <= 133 && inside(w, 49, 9, 313, 59)
            && PublicUpdates.name(n) && !n.matches("返回|活动名称|活动总览|活动详情|主页")) return n;
      }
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
          && (shelf("固定") != null && shelf("随机") != null
              || EventLayout.textDrops(this, "固定") != null
                  && EventLayout.textDrops(this, "随机") != null);
    }

    Ocr.Word shelf(String kind) {
      for (Ocr.Word w : words) if (inside(w,14,kind.equals("固定") ? 266 : 412,227,
          kind.equals("固定") ? 470 : 649) &&
          (w.text.equals(kind) || w.text.equals(kind+"奖励") || w.text.equals(kind+"掉落"))) return w;
      return null;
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
        if (inside(w, 10, 76, 1270, 675) && nodeName(w.text).equals(name)) return w;
      return null;
    }

    // If a blurred character differs, require the visible tab and two other card numbers
    // to agree on the prefix. Keep all digits from the individual card.
    String nodeName(String text) {
      String raw=stageName(text);
      int dot=raw.indexOf('·');
      if (dot<2) return raw;
      String prefix=raw.substring(0,dot), match="";
      for (Ocr.Word tab : EventLayout.mapTabs(this)) {
        String label=tab.text;
        if (label.equals(prefix)) return raw;
        if (label.length()!=prefix.length()) continue;
        int differences=0;
        for (int i=0;i<dot;i++) if (label.charAt(i)!=prefix.charAt(i)) differences++;
        if (differences!=1) continue;
        Set<String> peers=new HashSet<>();
        for (Ocr.Word w : words) {
          String peer=stageName(w.text);
          if (inside(w,10,76,1270,570) && peer.startsWith(label+"·")) peers.add(peer);
        }
        if (peers.size()<2) continue;
        if (!match.isEmpty()) return raw;
        match=label;
      }
      return match.isEmpty() ? raw : match+raw.substring(dot);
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
      s = EventLayout.clean(s).replaceAll("\\s+", "")
          .replaceFirst("^[Xx](?=[\\p{IsHan}])","").replaceAll("[・．•·∙]","·");
      if (s.matches("(?:[A-Za-z]{1,5})?[0-9]{1,2}-[0-9]{1,3}")) return s;
      return s.matches("[\\p{IsHan}A-Za-z]{1,12}[·•.\\-][0-9]{1,3}")
          ? s.replaceAll("[•.\\-]", "·")
          : "";
    }

    Set<String> stageLabels() {
      Set<String> a = new LinkedHashSet<>();
      for (Ocr.Word w : words)
        if (inside(w, 10, 76, 1270, 675)) {
          String n = nodeName(w.text);
          if (!n.isEmpty()) a.add(n);
        }
      return a;
    }
  }

  void clearContext() {
    event = section = lastProof = lastScene = verifiedPhone = requestedSection = "";
    pendingTitle = observedMapTitle = "";
    pendingSlot = -1;
    Arrays.fill(priorBanners, null);
    Arrays.fill(homeLabels,"");
    announcedThemes.clear();seasonReport=verifiedTheme=startedAtEvent="";
    if(r!=null)r.scope.clear();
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
    Screen page = r.v.analyze().event();
    if (!eventsOnly) return page;
    if (page.title().isEmpty()) supplement(page,new Rect(18,1,370,75));
    if (r.homeScreen()) {
      HomeBanners band=HomeBanners.locate(r.v.pixels);
      if (band==null) supplement(page,new Rect(4,75,285,366));
      else for (int i=0;i<band.count();i++)
        supplement(page,new Rect(4,band.edges[i],280,band.edges[i+1]));
    } else if (requestedSection.isEmpty() && !page.notice() && EventLayout.rightEntries(page).isEmpty()) {
      supplement(page,new Rect(785,208,1274,674));
    } else if (!requestedSection.isEmpty() && !page.preparation()) {
      if (EventLayout.mapTabs(page).size()<3) supplement(page,new Rect(220,569,1068,686));
      if (page.stageLabels().size()<2) supplement(page,new Rect(10,73,1268,398));
    }
    return page;
  }

  private void supplement(Screen page, Rect area) throws Exception {
    for (Ocr.Word w : r.v.words(area)) {
      boolean duplicate = false;
      for (Ocr.Word old : page.words) if (Math.abs(old.box.centerX()-w.box.centerX()) < 13
          && Math.abs(old.box.centerY()-w.box.centerY()) < 9
          && EventLayout.clean(old.text).equals(EventLayout.clean(w.text))) { duplicate=true; break; }
      if (!duplicate) page.words.add(w);
    }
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
      if (map && !startedAtEvent.isEmpty() && !requestedSection.isEmpty() && !f.title().equals(startedAtEvent)
          && PublicUpdates.name(f.title()) && EventLayout.rightEntries(f).isEmpty()
          && (requestedSection.equals(f.title()) || observedMapTitle.equals(f.title())
              || observedMapTitle.isEmpty() && f.stageLabels().size() >= 2 && EventLayout.mapTabs(f).size()==3)) {
        event = startedAtEvent;
        sections.add(requestedSection);
        observedMapTitle = f.title();
        f.identified = requestedSection;
      } else if (map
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
    String item = f.itemTitle();
    if (!item.isEmpty() && !unidentified.isEmpty() && !lastShelf.isEmpty()) {
      if (item.equals(pendingItem)) {
        byte[] popup = ShelfRewards.sample(pixels, 640-Math.round(210*rewards.sx),
            360-Math.round(35*rewards.sy), 1.3*rewards.sx, 1.3*rewards.sy);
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
    if (scene.isEmpty() && !home && !requestedSection.isEmpty() && !f.has("登录") && !f.has("切换账号")) {
      lastScene = lastProof = "";
      return "";
    }
    pendingItem = "";
    if (!f.prep()) {
      lastShelf = "";
      unidentified.clear();
    }
    if (!home && !scene.isEmpty() && r != null && back(f) != null) {
      if (lastScene.equals("主页")) {
        pendingSlot = -1;
        for (int i=0; i<homeLabels.length; i++) if (scene.equals(homeLabels[i])) {
          if (pendingSlot >= 0) { pendingSlot = -1; break; }
          pendingSlot = i;
        }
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
        for (Ocr.Word w : f.words) if (w.text.contains(n) && w.text.contains("主题活动")
            && GameData.timestamp(a,"endsAt").isAfter(Instant.now()) && !GameData.timestamp(a,"startsAt").isAfter(Instant.now()))
          announcedThemes.add(n);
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
      }
    } else if (f.notebook()) {
      // Inventory browsing cannot replace exact progress read from the character.
      scene = "茶友记录";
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
    } else if (!event.isEmpty() && sections.contains(scene)
        && (!f.stageLabels().isEmpty() || (!requestedSection.isEmpty() && !EventLayout.mapTabs(f).isEmpty()))) {
      section = scene;
      mapStages.clear();
      mapStages.addAll(f.stageLabels());
      lastProof = "";
    } else if (f.prep() && !event.isEmpty() && !mapStages.isEmpty()) {
      for (Ocr.Word w : f.words)
        if (Screen.inside(w, 10, 56, 1270, 660)) {
          String name = Screen.stageName(w.text);
          if (!mapStages.contains(name) || (!requestedStage.isEmpty() && !requestedStage.equals(name))) continue;

          rewards.scope(event + "/" + editions.get(event));
          unidentified.clear();
          for (String kind : new String[] {"固定", "随机"}) {
            Ocr.Word label = f.shelf(kind);
            if (label == null) continue;
            rewards.align(r==null ? null : r.v,label);
            int y = label.box.centerY() + Math.round(11*rewards.sy);
            for (int i = 0; i < 6; i++) {
              int x = rewards.slot(i);
              if (rewards.item(pixels, x, y) == null)
                unidentified.put(new Point(x, y), ShelfRewards.sample(pixels, x, y, rewards.sx, rewards.sy));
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
        if (!store.uniqueNickname(r.p, store.profiles(), nick)) {verifiedPhone = ""; r.scope.clear();}
        else if (confirmed("主页" + nick)) verifiedPhone = r.p.optString("phone");
        rememberBanners(f, pixels);
        event = section = "";
        roster.clear();
        sections.clear();
        mapStages.clear();
      } else {
        // A changed screen breaks the chain linking a personal reading or reward to a previous
        // page.
        boolean loadingStage = !requestedSection.isEmpty() && !requestedStage.isEmpty()
            && scene.isEmpty() && !f.has("登录") && !f.has("切换账号");
        if (!loadingStage && !scene.equals("感应") && !scene.equals("战前准备")) {
          event = section = "";
          roster.clear();
          mapStages.clear();
          sections.clear();
        }
        if (scene.isEmpty() || f.has("登录") || f.has("切换账号")) verifiedPhone = "";
        if (f.has("登录") || f.has("切换账号"))r.scope.clear();
        lastProof = "";
      }
    }
    lastScene = scene;
    return scene;
  }

  JSONObject readStage(Screen f, int[] pixels, String n) throws Exception {
    int cost = EventLayout.cost(f);
    if (cost < 0 && r != null && r.v != null && f.prep()) {
      SweepEnergy energy = new SweepEnergy(r, 0);
      cost = energy.stageCost(energy.costIcon());
    }
    return readStage(f, pixels, n, cost);
  }

  JSONObject readStage(Screen f, int[] pixels, String n, int cost) throws Exception {
    if (cost < 0) return null;
    JSONArray a = EventLayout.textDrops(f, "固定"), b = EventLayout.textDrops(f, "随机");
    if (a == null || b == null) {
      Ocr.Word fixed = f.shelf("固定"), rand = f.shelf("随机");
      if (fixed == null || rand == null) return null;
      rewards.scope(event + "/" + editions.get(event));
      rewards.align(r==null ? null : r.v,fixed);
      a = rewards.row(pixels, fixed.box.centerY() + Math.round(11*rewards.sy));
      rewards.align(r==null ? null : r.v,rand);
      b = rewards.row(pixels, rand.box.centerY() + Math.round(11*rewards.sy));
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
    return new JSONObject().put("event", event).put("section", section).put("name", name)
        .put("mapTitle", requestedSection.isEmpty() || observedMapTitle.isEmpty() ? null : observedMapTitle)
        .put("edition", editions.get(event)).put("tab", currentTab);
  }

  Point rewardTab(Screen screen) throws Exception {
    if (!screen.preparation() || screen.prep()) return null;
    Point text = center(screen.rewardTab());
    return text != null ? text : r.first(Runner.ALL, "@readRewardTab", "@readRewardTabDim");
  }

  String summary() {
    return (eventsOnly ? "" : "新器者 " + rolesAdded + " 位 · 补录材料 " + learnedNodes + " 个节点 · ")
        + (startedAtEvent.isEmpty() ? "主页入口 " + inspected + " 个" : startedAtEvent)
        + " · 已核关卡 "
        + checkedStages.size()
        + " 个"
        + (pending.isEmpty() ? "" : " · 待核：" + String.join("、", pending));
  }

  void rememberBanners(Screen f, int[] pixels) throws Exception {
    HomeBanners band = HomeBanners.locate(pixels,f);
    if (band == null) return;
    int[][] current = new int[band.count()][];
    boolean stable = true;
    for (int i=0; i<current.length; i++) {
      current[i] = band.sample(pixels,i);
      stable &= HomeBanners.same(priorBanners[i],current[i]);
      priorBanners[i] = current[i];
    }
    Arrays.fill(homeLabels, band.count(), homeLabels.length, "");
    if (!stable) return;
    JSONObject saved = Discovery.group(Discovery.layer(store, "seen"), "banners");
    for (int i = 0; i < band.count(); i++) {
      String key = Integer.toString(i + 1), label = HomeBanners.label(f, band.center(i));
      JSONObject old = saved.optJSONObject(key);
      int[] oldArt = old == null ? null : HomeBanners.read(old.optJSONArray("art"));
      boolean same = band.matches(oldArt, pixels, i);
      if (!same
          || !HomeBanners.same(oldArt, current[i])
          || !label.isEmpty() && old.optString("label").isEmpty()) {
        JSONObject replacement =
            same ? old : new JSONObject().put("art", HomeBanners.json(current[i]));
        if (!same) for (int j = 1; j <= 3; j++) {
          JSONObject other = saved.optJSONObject(Integer.toString(j));
          if (other != null && other.has("page") && band.matches(HomeBanners.read(other.optJSONArray("art")), pixels, i))
            replacement.put("page", other.getString("page"));
        }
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

  static boolean sideBanner(String name) {
    return name.contains("入职") || name.contains("入職") || name.contains("基金会") || name.contains("新手") || name.contains("签到");
  }

  private boolean mainOverview(Screen page) throws Exception {
    String name = page.title();
    if (!PublicUpdates.name(name) || sideBanner(name) || !EventLayout.overview(page)) return false;
    if(!page.vertical.isEmpty())return true;
    if (name.equals(verifiedTheme)) return true;
    if (!announcedThemes.isEmpty()) return announcedThemes.contains(name);
    if (!EventLayout.rightEntries(page).isEmpty()) {
      for (Ocr.Word w : page.words)
        if (w.text.contains("剩余") || w.text.contains("倒计时") || w.text.contains("短途游历")
            || w.text.contains("活动时间") || w.text.contains("积分兑换")) return true;
    }
    GameData data = new GameData(store);
    for (int i=0; i<data.stages.length(); i++) {
      JSONArray row = data.stages.getJSONArray(i);
      if (row.optString(0).equals("活动限时") && row.optString(1).split("／",2)[0].equals(name)) return true;
    }
    return false;
  }

  private void registerLiveEvent(String name, Screen page) throws Exception {
    if ("开放中".equals(new GameData(store).eventStatus.get(name))) return;
    if(name.equals(verifiedTheme)){
      SeasonBook season=new SeasonBook(store,r.p,r);
      if(season.live()&&name.equals(season.name())){
        Instant observed=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        Instant ends=Instant.ofEpochMilli(season.data.optLong("until"));
        JSONObject record=new JSONObject().put("name",name).put("startsAt",observed.toString())
            .put("endsAt",ends.toString()).put("source","已核对本期活动分区及游戏内时限");
        Discovery.remember(store,"events",name,record);
        editions.put(name,observed.toString());
        return;
      }
    }
    for (Ocr.Word label : page.words) {
      if (!label.text.contains("剩余") && !label.text.contains("倒计时")
          && !label.text.matches(".*活动.余时间.*")) continue;
      StringBuilder line = new StringBuilder(label.text);
      for (Ocr.Word w : page.words) if (w != label && Math.abs(w.box.centerY()-label.box.centerY())<13
          && w.box.left >= label.box.right-3 && w.box.left < label.box.right+260) line.append(w.text);
      Matcher m = Pattern.compile("(?:(\\d{1,3})天)?(\\d{1,2})(?:小时|时)(\\d{1,2})分").matcher(line.toString().replaceAll("\\s+",""));
      if (!m.find()) continue;
      int days = m.group(1)==null ? 0 : Integer.parseInt(m.group(1));
      int hours=Integer.parseInt(m.group(2)), minutes=Integer.parseInt(m.group(3));
      if (days>180 || hours>23 || minutes>59 || days+hours+minutes==0) continue;
      Instant seen = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
      JSONObject record = new JSONObject().put("name",name).put("startsAt",seen.toString())
          .put("endsAt",seen.plusSeconds(((days*24L+hours)*60+minutes)*60).toString())
          .put("source","游戏内主活动倒计时，起点为首次识别时间");
      Discovery.remember(store,"events",name,record);
      editions.put(name,seen.toString());
      return;
    }
  }

  void visitBanners(boolean inspectMaps) throws Exception {
    Screen home = sample();
    HomeBanners initial = HomeBanners.locate(r.v.pixels,home);
    if (initial == null) { pending.add("主页活动横幅"); return; }
    List<Integer> slots = new ArrayList<>();
    JSONObject saved = Discovery.group(Discovery.layer(store, "seen"), "banners");
    for (int i=0; i<initial.count(); i++) {
      String label = HomeBanners.label(home,initial.center(i));
      JSONObject old = saved.optJSONObject(Integer.toString(i+1));
      String page = old == null || !initial.matches(HomeBanners.read(old.optJSONArray("art")),r.v.pixels,i)
          ? "" : old.optString("page");
      if (sideBanner(label) || sideBanner(page)) continue;
      if (events.contains(label) || events.contains(page)) slots.add(0,i); else slots.add(i);
    }
    for (int i : slots) {
      Screen s = sample();
      if (!lastScene.equals("主页")) throw new Exception("活动入口检查需从主页开始");
      HomeBanners layout = HomeBanners.locate(r.v.pixels,s);
      if (layout == null || i >= layout.count()) {
        pending.add("主页横幅");
        continue;
      }
      int[] art = layout.sample(r.v.pixels, i);
      s = sample();
      layout = HomeBanners.locate(r.v.pixels,s);
      if (!lastScene.equals("主页") || layout == null || i >= layout.count() || !layout.matches(art, r.v.pixels, i))
        continue;
      r.progress("核对主页第 " + (i + 1) + " 个活动入口");
      r.xy(132, layout.center(i));
      r.sleep(420);
      long deadline = r.elapsed() + 6500;
      String prior = "";
      boolean recognized = false;
      while (r.elapsed() < deadline) {
        Screen landing = sample();
        String title = landing.title();
        if (!lastScene.equals("主页") && PublicUpdates.name(title) && back(landing) != null) {
          if (title.equals(prior)) {
            bindBanner(i, art, title);
            inspected++;
            if (inspectMaps && mainOverview(landing) && inspectedEvents.add(title)) {
              if (EventLayout.overview(landing)) {
                startedAtEvent = title; registerLiveEvent(title, landing);
                String status = new GameData(store).eventStatus.getOrDefault(title, "");
                if (status.isEmpty() || status.equals("开放中")) {
                  events.add(title);
                  observe(landing, r.v.pixels, false);
                  if (status.isEmpty()) pending.add(title + "开放时间");
                  scanOverviewExtras(title);
                  new EventMaps(this).inspect(title, landing);
                  waitPage(title);
                }
              } else pending.add(title + "活动布局");
            }
            previous(sample());
            waitPage("主页");
            recognized = true;
            if (!startedAtEvent.isEmpty()) return;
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

  private Point homeReadButton(boolean notice)throws Exception{
    if(!r.homeScreen())return null;
    if(notice){
      Point p=r.exact("公告",new Rect(0,590,110,710));
      return p!=null?p:r.tpl("readHomeNotice");
    }
    Point p=r.exact("器者",new Rect(944,64,1087,240));
    if(p==null)p=HomeMenu.button(r.v,"readHomeRoster");
    return p!=null?p:r.tpl("readHomeRoster");
  }

  private Point rosterCard(String name)throws Exception{
    Screen current=r.v.analyze().event();
    if(!current.roster())return null;
    Point p=null;
    for(Ocr.Word w:current.cards())if(w.text.trim().equals(name)){
      if(p!=null)return null;
      p=center(w);
    }
    return p;
  }

  Screen waitPage(String title) throws Exception {
    long until = r.elapsed() + 5500;
    do {
      Screen f = sample();
      if (lastScene.equals(title)) return f;
      r.sleep(160);
    } while (r.elapsed() < until);
    throw new Exception("未确认" + title + "，已停止翻页");
  }

  void returnHome(Screen s) throws Exception {
    if (s.notice()) {
      Ocr.Word x = s.exact("X", 1110, 48, 1228, 139);
      if (x == null) throw new Exception("未识别公告关闭按钮");
      r.touch(center(x));
    } else if (s.roster()) r.navigate(r.pageBack());
    else throw new Exception("当前页面不能自动返回");
    waitPage("主页");
  }

  private String seasonReport="",verifiedTheme="";
  private void readSections(SeasonRun season)throws Exception{
    seasonReport=season.scan();
    if(season.book.data.optBoolean("verified")||season.book.data.optLong("storyTime")>0)
      verifiedTheme=season.event;
  }
  private void scanOverviewExtras(String title) throws Exception {
    if (!seasonReport.isEmpty() || Store.accountKey(r.p).isEmpty()) return;
    SeasonRun season=new SeasonRun(r);
    if (season.overview() && title.equals(season.screen.title()) && season.open(true)) {
      readSections(season);
      r.stage("检查活动更新","核对战斗关卡和掉落");
    }
  }

  String scan() throws Exception {
    if (!r.p.optBoolean("eventOnly")) {
      String result=scanPages();
      return result+(seasonReport.isEmpty()?"":" · "+seasonReport);
    }
    SeasonRun season=new SeasonRun(r);
    if(!season.book.account.isEmpty()||season.book.anonymous){
      r.stage("检查活动更新","核对主活动、商店和剧情");
      r.watch();
      if(season.open(true))readSections(season);
    }
    String core=scanBoard();
    if(seasonReport.isEmpty()&&(!season.book.account.isEmpty()||season.book.anonymous)){
      r.watch();
      if(EventBoard.MAP.equals(season.screen.title()))season.back();
      if(season.open(true))readSections(season);
    }
    return core+" · "+(seasonReport.isEmpty()?"商店与剧情未确认":seasonReport);
  }

  private String scanBoard() throws Exception {
    EventBoard board=new EventBoard(this);
    try (EventUpdate update = new EventUpdate(store)) {
      r.stage("检查活动更新","定位主活动和战斗地图");
      if((verifiedTheme.isEmpty()||EventBoard.EVENT.equals(verifiedTheme)&&!new SeasonBook(store,r.p,r).differentBoard())&&board.enter(true))return board.inspect(update);
      String result = scanPages();
      r.svc.check(r.token);
      if (checkedStages.isEmpty() || startedAtEvent.isEmpty()) return result + " · 未更新，原资料已保留";
      StringBuilder details = new StringBuilder(startedAtEvent);
      JSONObject stages = Discovery.group(update.staged, editions.containsKey(startedAtEvent) ? "stages" : "pendingStages");
      for (String key : checkedStages) {
        JSONObject row = stages.optJSONObject(key);
        if (row == null || !row.optBoolean("verified") || !startedAtEvent.equals(row.optString("event"))) continue;
        String fixed=GameData.join(row.optJSONArray("fixed"),"、"), random=GameData.join(row.optJSONArray("random"),"、");
        details.append("\n\n").append(row.optString("name")).append("　体力 ").append(row.optInt("cost"))
            .append("\n固定掉落　").append(fixed.isEmpty() ? "无" : fixed)
            .append("\n随机掉落　").append(random.isEmpty() ? "无" : random);
      }
      update.publish(startedAtEvent, details.toString());
      return result;
    } catch (Exception interrupted) {
      try { board.keepClears(); }
      catch (Exception failure) { interrupted.addSuppressed(failure); }
      throw interrupted;
    }
  }

  private String scanPages() throws Exception {
    eventsOnly = r.p.optBoolean("eventOnly");
    r.stage(eventsOnly ? "检查活动更新" : "只读查更新", "核对游戏内活动入口");

    Screen first = sample();
    if (eventsOnly && !lastScene.equals("主页") && !first.roster() && !first.notice()
        && !EventLayout.overview(first) && first.stageLabels().isEmpty()) {
      long deadline = r.elapsed() + (first.title().isEmpty() ? 45000 : 6500);
      r.progress("等待游戏主页、主活动总览或关卡地图");
      do {
        if (first.has("登录") || first.has("进入游戏")) r.progress("请在游戏中完成登录，进入主页后继续检查");
        r.sleep(350);
        first = sample();
      } while (r.elapsed() < deadline && !lastScene.equals("主页") && !first.roster()
          && !first.notice() && !EventLayout.overview(first) && first.stageLabels().isEmpty());
    }
    // A map names its battle section, not the event. Trace its own back arrow to
    // the overview so the ordinary main-event check can establish ownership.
    if (eventsOnly && !lastScene.equals("主页") && !first.preparation()
        && !first.stageLabels().isEmpty() && EventLayout.mapTabs(first).size() >= 2) {
      Screen again = sample();
      if (!first.title().equals(again.title()) || Collections.disjoint(first.stageLabels(), again.stageLabels())
          || back(again) == null) throw new Exception("活动地图未稳定，请稍后再检查");
      r.progress("已识别关卡地图，返回总览核对主活动");
      previous(again);
      long deadline = r.elapsed() + 7000;
      do {
        r.sleep(180);
        first = sample();
        if (first.stageLabels().isEmpty() && mainOverview(first)) break;
      } while (r.elapsed() < deadline);
      if (!first.stageLabels().isEmpty() || !mainOverview(first))
        throw new Exception("未能从关卡地图确认所属主活动，原资料已保留");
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
      if (!mainOverview(second)) throw new Exception("当前页面尚未确认为主活动，请从主页开始");
      registerLiveEvent(name, second);
      String status = new GameData(store).eventStatus.getOrDefault(name, "");
      if (!status.isEmpty() && !status.equals("开放中")) return name + " · " + status;
      if (status.isEmpty()) pending.add(name + "开放时间");
      startedAtEvent = name;
      events.add(name);
      observe(second, r.v.pixels, false);
      scanOverviewExtras(name);
      if(!second.vertical.isEmpty())r.log("活动竖排入口 · "+String.join("、",second.vertical.stream().map(w->w.text).toArray(String[]::new)));
      new EventMaps(this).inspect(name, second);
      return summary();
    }
    if (!lastScene.equals("主页") && !first.roster() && !first.notice())
      throw new Exception("请从游戏主页、活动公告或器者列表开始");
    if (lastScene.equals("主页")) {
      sample();
      sample();
      if (!lastScene.equals("主页")) throw new Exception("主页已切换");
      Point notice = r.exact("公告", new Rect(0, 590, 110, 710));
      if (notice == null) notice = r.tpl("readHomeNotice");
      if (notice == null) pending.add("活动公告入口");
      else {
        if(!ViewEntry.open(r,"资料 · 活动公告",notice,550,()->homeReadButton(true),
            ()->r.v.analyze().event().notice(),false))throw new Exception("未确认活动公告");
        first = sample();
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
      if (eventsOnly) {
        if (startedAtEvent.isEmpty()) throw new Exception("未确认本期主活动，已保留原资料");
        return summary();
      }
      sample();
      Point list = r.exact("器者", new Rect(944, 64, 1087, 240));
      if (list == null) list = HomeMenu.button(r.v,"readHomeRoster");
      if (list == null) list = r.tpl("readHomeRoster");
      if (list == null) throw new Exception("未识别主页器者入口");
      if(!ViewEntry.open(r,"资料 · 器者列表",list,680,()->homeReadButton(false),
          ()->r.v.analyze().event().roster(),false))throw new Exception("未确认器者列表");
      first = sample();
    }
    JSONObject growth=GrowthData.load(store);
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
        if (names.contains(n) && GrowthData.count(growth,n)>=30 || !attempted.add(n)) continue;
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
        if(!ViewEntry.open(r,"资料 · "+n,center(hit),770,()->rosterCard(n),
            ()->r.v.analyze().event().detail(),false)){
          if(!r.v.analyze().event().roster())throw new Exception("器者列表已切换");
          r.log("资料 · 未打开「"+n+"」，保留原资料");continue;
        }
        sample(); // Discovery requires two independently observed detail frames.
        Screen d = sample();
        if (!d.detail()) throw new Exception("未确认器者详情");
        if(names.contains(n)&&n.equals(d.detailName()))learnedNodes+=GrowthData.learn(r,growth,n);
        r.navigate(r.pageBack());
        waitPage("器者列表");
      }
      if (!sample().roster()) throw new Exception("器者列表已切换");
      r.progress("翻看器者列表 · 第 " + (i + 1) + " 页");
      r.listSwipe(()->new Screen(r.v.words(Runner.ALL)).roster(),1090, 435, 300, 435);
      r.sleep(330);
    }
    returnHome(sample());
    return summary();
  }
}
