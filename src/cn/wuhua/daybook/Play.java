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
    r = runner;
    v = r.v;
    p = r.p;
    this.catalog = catalog;
  }

  String stamina() throws Exception {
    try {
      return sweepStage();
    } catch (SweepEnergy.Skip e) {
      return "跳过 · " + e.getMessage();
    }
  }

  private String sweepStage() throws Exception {
    String stageKey = catalog.selectedKey(p);
    JSONArray stage = catalog.stages.optJSONArray(catalog.index(stageKey));
    if (stage == null) throw new Exception("所选关卡未开放或已下架，请重新选择刷取目标");
    if (!catalog.selectionCurrent(p, stage)) throw new Exception("活动期次、消耗或掉落已变，请重新选择刷取目标");
    String path = stage.getString(1), name = stage.getString(2);
    String[] pathParts = path.split("／");
    String[] parts = name.split("·", 2);
    String type = parts[0];
    String num = parts.length > 1 ? parts[1].replaceAll("（.*", "") : "";
    boolean event = "活动限时".equals(stage.getString(0));
    boolean training = !event && path.startsWith("演训");
    SweepEnergy energy = new SweepEnergy(r, stage.getInt(3));
    r.watch();
    energy.checkHome();
    if (training) {
      Runner.ScreenButton begin = () -> r.first(ALL,"@yx_ksxl","开始训练");
      Runner.ScreenButton group = () -> r.exact(pathParts[2],LEFT);
      String menu = type.replace("的进阶", "").replace("共振场域", "场域");
      Runner.ScreenButton category = () -> r.first(LEFT, "=" + menu, menu);
      r.openPage("演训", () -> r.homeScreen() ? r.first(ALL,"@homeField","@yanxun","=演训") : null, begin);
      r.openPage("基础训练", begin, () -> category.read() != null ? new Point() : group.read());
      r.openPage("训练类别 " + menu, group, category);
      r.navigate(category.read());
    } else if (!event && path.startsWith("执行")) {
      Runner.ScreenButton map = () -> r.first(ALL,"@daditu","大地图");
      r.openPage("执行", () -> r.homeScreen() ? r.first(ALL,"@homeExec","@zhixing","=执行") : null, map);
      String[] chapters = {"来古", "汴都", "申海", "粤州", "常安", "塞北"};
      String chapter = name.equals("实验室") ? "塞北" : type;
      if (!Arrays.asList(chapters).contains(chapter)) throw new Exception("关卡章节资料缺失");
      r.openPage("大地图", map, () -> r.first(ALL, chapters));
      seekText(chapter, ALL);
      r.openPage("资源页入口", () -> r.exact(chapter,ALL), () -> r.first(ALL,"@ziyuan","=资源"));
      r.navigate(r.first(ALL,"@ziyuan","=资源"));
    } else {
      openEvent(pathParts);
    }
    Runner.ScreenButton preparation = () ->
        r.first(new Rect(4, 4, 450, 72), "战前准备", "战斗准备") == null ? null
            : stageText(name, type, num, training, true, event);
    for (int i = 0; ; i++) {
      r.watch();
      Point target = stageText(name, type, num, training, false, event);
      if (target != null) {
        if (event) {
          String map = pathParts[pathParts.length - 1];
          r.openPage(
              name,
              () -> {
                Point selected = stageText(name, type, num, false, false, true);
                if (selected == null) return null;
                Point next = r.first(new Rect(644, 384, 1279, 707), "=进入关卡", "=作战准备");
                if (next != null) return next;
                return r.menu(new Rect(65, 5, 915, 80), map) != null ? selected : null;
              },
              preparation);
        } else {
          r.openPage(name, () -> {
            Point next = r.first(new Rect(640,350,1278,710),"=进入关卡","=作战准备");
            return next != null ? next : stageText(name,type,num,training,false,false);
          }, preparation);
        }
        break;
      }
      if (i % 10 < 5) r.swipe(1000, 385, 260, 385);
      else r.swipe(270, 385, 1030, 385);
    }
    r.progress("核对" + name + "的体力和消耗");
    for (int read = 0; ; read++) {
      if (preparation.read() == null) energy.interrupted();
      else if (energy.ready()) break;
      if (read >= 15) throw new Exception("持续未能核对战前页面与目标「" + name + "」，未提交速通");
      r.sleep(250);
      r.watch();
    }
    if (event) verifyEventStage(stage, pathParts, name);
    Runner.ScreenButton preview = () -> r.first(ALL, "@sweepDialog", "@sutong_dialog", "速通战斗");
    Runner.ScreenButton insufficient = () -> SweepEnergy.shortagePrompt(r);
    r.openPage("速通预览",
        () -> {
          if (preparation.read() == null) { energy.interrupted(); return null; }
          return energy.ready() ? r.first(BOTTOM, "@sutong", "@st", "=速通") : null;
        },
        () -> insufficient.read() != null ? new Point() : preview.read());
    if (insufficient.read() != null) throw new SweepEnergy.Skip("游戏提示可用体力不足");
    int requested = p.optInt("runs", 1);
    int limit = energy.runLimit(requested);
    Rect counter = new Rect(700, 308, 784, 365);
    if (requested == 0) {
      Point largest = r.await("等待最大次数", () -> {
        if (insufficient.read() != null) throw new SweepEnergy.Skip("游戏提示可用体力不足");
        return preview.read() == null ? null : r.exact("最大", MODAL);
      });
      r.navigate(largest);
    }
    int last = -1;
    long lastTap = 0;
    while (true) {
      r.watch();
      if (insufficient.read() != null) throw new SweepEnergy.Skip("游戏提示可用体力不足");
      if (preview.read() == null) continue;
      int n = r.number(counter);
      if (n < 1) continue;
      if (n == limit || (requested == 0 && n < limit)) break;
      if (SystemClock.elapsedRealtime() - lastTap < 1500) continue;
      if (last == n) {
        if (n < limit) break; // The game may also impose a daily run cap.
        throw new Exception("速通次数超过可用体力，已停止提交");
      }
      r.navigate(new Point(n < limit ? 867 : 606, 338));
      lastTap = SystemClock.elapsedRealtime();
      last = n;
    }
    int batches, previous = -1;
    Point ok;
    while (true) {
      r.watch();
      if (insufficient.read() != null) throw new SweepEnergy.Skip("游戏提示可用体力不足");
      if (preview.read() == null) { previous = -1; continue; }
      batches = r.number(counter);
      ok = r.first(MODAL, "@sutong_ok", "@duigou1");
      if (ok == null && r.has("sweepDialog")) ok = new Point(858, 420);
      if (batches == previous && batches > limit) throw new Exception("确认页次数超过可用体力，已停止提交");
      if (ok != null && batches == previous && batches > 0 && batches <= limit) break;
      previous = batches;
    }
    if (event) {
      GameData latest = new GameData(r.store);
      JSONArray selected = latest.stages.optJSONArray(latest.index(stageKey));
      if (!latest.selectionCurrent(p, selected)
          || !latest.selectionRevision(selected).equals(catalog.selectionRevision(stage)))
        throw new Exception("所选活动或掉落已更新，需要重选目标");
    }
    r.progress("提交 " + name + " 速通 " + batches + " 次");
    r.submit(ok);
    awaitSweepResult(name, batches);
    return name + "，已结算 " + batches + " 次";
  }

  void awaitSweepResult(String name, int batches) throws Exception {
    boolean continued = false;
    SweepResult.Connection connection = new SweepResult.Connection();
    r.progress("等待 " + name + " 速通结算");
    while (true) {
      r.shot();
      r.svc.check(r.token);
      SweepNotice notice = SweepNotice.read(r);
      if (notice != null) {
        if (notice.purchase && SweepEnergy.shortagePrompt(r) != null)
          throw new SweepEnergy.Skip("游戏提示可用体力不足");
        if (notice.purchase) throw new Exception("速通弹窗内容未确认 · 游戏提示购买或补充活力");
        if (notice.affinityFull && !continued) {
          r.touch(notice.proceed);
          continued = true;
          r.log("清体力 · 部分器者好感已满，已确认继续 " + name + " " + batches + " 次");
          r.progress("已确认好感提示，等待速通结算");
        }
        if (!notice.affinityFull) connection.handle(r);
        continue;
      }
      if (SweepResult.visible(r)) {
        SweepResult.leave(r);
        return;
      }
      if (SweepEnergy.shortagePrompt(r) != null) throw new SweepEnergy.Skip("游戏提示可用体力不足");
      if (connection.handle(r)) continue;
      if (p.optBoolean("popups", true)) r.closeNotice();
    }
  }

  void openEvent(String[] path) throws Exception {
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
        () -> r.menu(title, event, catalog.eventStatus.keySet()));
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
        () -> r.menu(title, branch, branches));
  }

  void verifyEventStage(JSONArray row, String[] path, String name) throws Exception {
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
      long now = SystemClock.elapsedRealtime();
      if (readableSince == 0) readableSince = now;
      if (now - readableSince >= 6000) throw new Exception(name + " · " + missing + "，已跳过刷取");
      if (EventLayout.cost(screen) < 0) {
        List<Ocr.Word> words = new ArrayList<>(screen.words);
        words.addAll(v.words(new Rect(1107, 635, 1165, 680)));
        screen = new GameReader.Screen(words);
      }
      JSONObject seen = reader.readStage(screen, v.pixels, name);
      if (seen == null) {
        prev = "";
        missing = EventLayout.cost(screen) < 0 ? "体力消耗未读清" : "固定或随机掉落未读清";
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
    Rect area = prep ? new Rect(0, 50, 665, 180) : new Rect(125, 76, 1278, 653);
    String stem = name.replaceAll("（.*", "");
    String alt = name.contains("（") ? name.substring(name.indexOf('（') + 1).replace("）", "") : "";
    if (event) {
      Set<String> names = new HashSet<>();
      for (int i = 0; i < catalog.stages.length(); i++) {
        JSONArray row = catalog.stages.getJSONArray(i);
        if ("活动限时".equals(row.getString(0))) names.add(row.getString(2));
      }
      List<Ocr.Word> labels = new ArrayList<>();
      for (Ocr.Word w : v.words(area)) {
        String parsed = GameReader.Screen.stageName(w.text);
        labels.add(parsed.isEmpty() ? w : new Ocr.Word(parsed, w.box));
      }
      Ocr.Word match = MenuText.word(labels, name, names);
      return match == null ? null : new Point(match.box.centerX(), match.box.centerY());
    }
    for (Ocr.Word word : v.words(area)) {
      String s = Vision.norm(word.text);
      if (s.contains(Vision.norm(stem))) return new Point(word.box.centerX(), word.box.centerY());
      if (training
          && s.contains(type.replace("的进阶", "").replace("共振场域", "场域"))
          && (!num.isEmpty() && s.contains(num) || !alt.isEmpty() && s.contains(alt)))
        return new Point(word.box.centerX(), word.box.centerY());
    }
    return null;
  }

  void seekText(String chapter, Rect area) throws Exception {
    for (int pass = 0; ; pass++) {
      r.watch();
      Point target = r.first(area, "=" + chapter, chapter);
      if (target != null) { r.navigate(target); return; }
      if (pass % 10 < 5) r.swipe(980,390,295,390); else r.swipe(295,390,980,390);
    }
  }

  private boolean sharedCatFrame(FastCapture feed, long after, int wait) throws Exception {
    FastCapture.Frame frame = feed.next(after, wait);
    if (frame == null) return false;
    if (Math.abs((double) frame.bitmap.getWidth() / frame.bitmap.getHeight() - 1280.0 / 720)
        > .025) {
      frame.bitmap.recycle();
      return false;
    }
    int left = v.left, top = v.top, width = v.viewW, height = v.viewH;
    v.frame(frame.bitmap);
    v.left = left;
    v.top = top;
    v.viewW = width;
    v.viewH = height;
    r.svc.frameUptime = frame.uptime;
    r.svc.streamFrame = true;
    return true;
  }

  private boolean inCatRoom(int room, String name) throws Exception {
    if (room == 0 && r.has("officeRoomLight")) return true;
    if (room < 2 && r.has(room == 0 ? "officeRoomTitle" : "workshopRoomTitle")) return true;
    return r.txt(name, new Rect(62, 5, 237, 65)) != null;
  }

  String cats() throws Exception {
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
    FastCapture verified = null;
    long verifiedEpoch = -1;
    int[] emptySweeps = new int[rooms.length];
    int workshopVisits = 0;
    search: while (count < 3) {
      r.progress("查看四个门牌 · 已抓 " + count + " 只");
      CompanyDoors doors;
      int lastRoom = -1, clearFrames = 0;
      long clearSince = 0;
      while (true) {
        r.watch();
        if (!r.companyOverview()) {
          clearFrames = 0;
          lastRoom = -1;
          // If the previous navigation didn't leave the room, recover using its own back button.
          if (r.has("officeRoomLight") || r.has("officeRoomTitle") || r.has("workshopRoomTitle"))
            r.company();
          continue;
        }
        if (r.first(ALL, "今日抓猫次数已用尽", "今日寻猫次数已用尽", "今日抓猫次数0", "今日抓猫已完成") != null)
          return "跳过 · 今日抓猫次数已用完";
        doors = CompanyDoors.read(v);
        if (doors.marked >= 0 && doors.marked == lastRoom) break;
        lastRoom = doors.marked;
        if (!doors.allClear) { clearFrames = 0; continue; }
        if (clearFrames++ == 0) clearSince = SystemClock.elapsedRealtime();
        if (clearFrames >= 4 && SystemClock.elapsedRealtime() - clearSince >= 6500) {
          return count > 0 ? "已抓 " + count + " 只，四个门牌已无猫爪" : "跳过 · 四个门牌均无猫爪";
        }
      }
      int room = doors.marked;
      r.log("抓猫 · 识别到" + rooms[room] + "门牌猫爪");
      FastCapture feed = FastCapture.live;
      if (feed != null && !r.svc.game.equals(feed.game)) feed = null;
      long epoch = r.svc.focusEpoch;
      if (feed != null && (feed != verified || verifiedEpoch != epoch)) {
        FastCapture.Frame overview = feed.next(-1, 0);
        if (overview != null) {
          if (FastCapture.sameView(v.image, overview.bitmap)) {
            verified = feed;
            verifiedEpoch = epoch;
          }
          overview.bitmap.recycle();
        }
      }
      boolean fast = feed != null && verified == feed && epoch == verifiedEpoch;
      long beforeEntry = SystemClock.uptimeMillis();
      Point entry = doors.entry[room];
      r.navigate(entry);
      CatFinder finder = finders[room];
      finder.resetView();
      boolean inRoom = false;
      long nextEntry = SystemClock.elapsedRealtime() + 1800;
      while (!inRoom) {
        r.svc.check(r.token);
        if (epoch != r.svc.focusEpoch) throw new DailyService.ScreenChanged();
        if (!fast || !sharedCatFrame(feed, Math.max(beforeEntry, r.svc.frameUptime), 65)) r.shot();
        inRoom = inCatRoom(room, rooms[room]);
        if (!inRoom && SystemClock.elapsedRealtime() >= nextEntry) {
          if (!r.connection.handle(r) && r.companyOverview()) {
            CompanyDoors current = CompanyDoors.read(v);
            if (current.marked != room) continue search;
            r.navigate(current.entry[room]);
          }
          else if (!r.companyOverview()) {
            for (int other=0; other<rooms.length; other++)
              if (other!=room && inCatRoom(other,rooms[other])) { r.company(); continue search; }
          }
          nextEntry = SystemClock.elapsedRealtime() + 1800;
        }
      }
      boolean workshop = room == 1;
      // Inspect the very frame that confirmed entry, before HUD updates or stream validation.
      boolean entryTap = workshop && r.tapCat(finder, finder.shelfCat(v.pixels));
      r.log("抓猫 · 已进入" + rooms[room] + (entryTap ? "，已点到左柜猫" : "，定位猫身"));
      CatPan pan = room <= 2 ? new CatPan(workshop, workshop ? workshopVisits++ : 0) : null;
      boolean quickSweep = workshop && emptySweeps[room] == 0;
      boolean hit = false;
      int preferredWait = emptySweeps[room] == 0 ? 60 : 90;
      for (int side = 0; !hit; side++) {
        CatLookout lookout = CatLookout.applies(room) ? new CatLookout(room) : null;
        int dwellSeconds = lookout != null && side > 0 ? 3 : preferredWait;
        if (quickSweep) dwellSeconds = side == 0 ? 8 : 3;
        if (side > 0) {
          r.watch();
          if (catReward()) { hit = true; break; }
          if (!inCatRoom(room, rooms[room])) {
            if (!r.companyOverview()) r.company();
            continue search;
          }
          if (pan != null) {
            pan.observe(v.pixels);
            String result = pan.finishStep();
            if (!result.isEmpty()) r.log("抓猫 · " + rooms[room] + " · " + result);
          }
          if (pan != null ? pan.complete() : side >= 1) {
            emptySweeps[room] = 1;
            r.progress("重新核对" + rooms[room] + "门牌猫爪");
            r.company();
            continue search;
          }
          if (pan != null) pan.drag(r, rooms[room]);
        }
        if (side > 0) {
          finder.resetView();
          r.shot();
        }
        if (!fast && feed != null) {
          FastCapture.Frame shared = feed.next(-1, 0);
          if (shared != null) {
            fast = FastCapture.sameView(v.image, shared.bitmap);
            shared.bitmap.recycle();
            if (fast) {
              verified = feed;
              verifiedEpoch = epoch;
            }
          }
        }
        String view = pan == null ? "" : side == 0 ? (lookout == null ? " · 当前视野" : " · 指定守候视角") : " · " + pan.directionLabel();
        boolean office = finder.cover != null;
        Point fixture = office ? finder.cover.anchor(v) : null;
        if (fixture != null) pan.noteCover(fixture.x);
        long anchorRetry = SystemClock.uptimeMillis() + 1000;
        boolean monitors = office && finder.deskJump.anchor(v.pixels);
        String watching = monitors ? " · 守候模拟仪跳猫" : " · 等猫";
        String label = rooms[room] + view + (fixture == null ? watching
            : monitors ? " · 守候模拟仪和共振场域" : " · 守候共振场域两侧");
        r.progress(lookout != null && side == 0 ? rooms[room] + " · 清理视野并定位"
            : label + " 0/" + dwellSeconds + " 秒");
        CatWatch observation = new CatWatch(dwellSeconds);
        int nextUpdate = 10;
        long nextRoomCheck = SystemClock.uptimeMillis() + 4000;
        boolean roomReady = true;
        boolean awaitingLetter = side == 0 && entryTap;
        if (awaitingLetter) r.progress(rooms[room] + " · 已点到左柜猫，等待感谢信");
        long nextLetterCheck = 0;
        boolean firstFrame = true;
        do {
          r.svc.check(r.token);
          if (epoch != r.svc.focusEpoch) throw new DailyService.ScreenChanged();
          boolean reuse = firstFrame && !awaitingLetter && SystemClock.uptimeMillis() - r.svc.frameUptime < 110;
          firstFrame = false;
          if (!reuse && (!fast || !sharedCatFrame(feed, r.svc.frameUptime, 65))) r.shot();
          if (!roomReady || SystemClock.uptimeMillis() >= nextRoomCheck) {
            nextRoomCheck = SystemClock.uptimeMillis() + 4000;
            if (r.connection.handle(r)) { roomReady = false; observation.interrupted(); continue; }
            roomReady = inCatRoom(room, rooms[room]);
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
            nextUpdate = observation.seconds() + 10;
          }
          // While a tap is pending the next frame may already be the letter or a moving cat.
          if (awaitingLetter && r.has("catLetter") && catReward()) { hit = true; break; }
          Point cat = finder.locate(v.pixels, r.svc.frameUptime);
          if (cat == null) {
            if (!awaitingLetter && lookout != null && !r.has("catLetter")) {
              if (lookout.prepare(r, finder, side == 0)) {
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
            if (awaitingLetter ? now >= nextLetterCheck : r.has("catLetter")) {
              nextLetterCheck = now + 1800;
              if (catReward()) { hit = true; break; }
            }
            continue;
          }
          observation.frame(r.svc.frameUptime);
          if (!r.tapCat(finder, cat)) continue;
          if (!awaitingLetter) {
            awaitingLetter = true;
            r.progress(rooms[room] + " · 等待结算，重新定位猫身");
            observation.waitForNextAppearance(dwellSeconds);
          }
        } while (!hit && (!observation.complete()
            || (!quickSweep && (lookout == null || side == 0) && !finder.coveredSites())));
      }
      emptySweeps[room] = 0;
      if (workshop) workshopVisits = 0;
      r.log("抓猫 · " + rooms[room] + "第 " + (++count) + " 次结算");
      r.openPage("公司总览", () -> inCatRoom(room, rooms[room]) ? new Point(60, 32) : null,
          () -> r.companyOverview() ? new Point() : null);
    }
    return "已看到 3 次抓猫结算";
  }

  private boolean catReward() throws Exception {
    Runner.ScreenButton letter = () -> r.first(MODAL, "@catLetter", "帮我找到了", "感谢信", "谢谢你找到");
    if (letter.read() == null) return false;
    // The same thank-you letter remains claimable if the first tap is lost during animation.
    r.openPage("抓猫奖励", () -> letter.read() == null ? null
            : r.first(MODAL, "@catLetterOk", "=领取", "=确认", "=确定", "=收下"),
        () -> r.rewardVisible() && letter.read() == null ? new Point() : null);
    r.dismissReward();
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
    JSONObject answers = GameData.answers(person, tea);
    if (tea.isEmpty() || !GameData.offers(person, tea) || !GameData.hasAnswers(answers))
      throw new Exception("请核对 " + name + " 的适配茶叶和对话资料");
    r.progress("邀约" + name + " · " + tea);
    TeaShelf shelf = new TeaShelf(r, tea);
    Runner.ScreenButton table = () -> r.first(ALL, "@teaGreen1", "@teaGreen2", "@teaGreen0", "@teaGreen3", "@tea_chaqipao", "@tea_0", "@teaGame", "=茶");
    Runner.ScreenButton teaRoom = () -> r.first(new Rect(62,5,220,68),"@teaRoomMark","=茶室");
    Runner.ScreenButton teaReady = () -> teaRoom.read() != null
        ? v.match("teaRoomOther", new Rect(995,94,1181,259)) : null;
    Runner.ScreenButton teaEmpty = () -> TeaConversation.fullTable(r) ? new Point() : r.first(ALL, "今日品茗次数已用尽", "今日饮茶次数已用尽",
        "今日已品茗", "今日已饮茶", "茶叶不足");
    r.watch();
    if (!shelf.visible() && teaRoom.read() == null) {
      r.company();
      r.openPage("茶室", () -> r.companyOverview() ? r.first(ALL, "@chashi_rukou", "=茶室") : null,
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
      if (!shelf.visible()) return "跳过 · 品茗不可用";
    }
    Point confirm = shelf.choose();
    if (confirm == null) return "跳过 · 茶叶或今日次数不足";
    r.progress("已选" + tea + "，核对份数");
    int cx = confirm.x;
    int requested = p.optInt("cups",1);
    int quantity = requested == 0 ? shelf.selectMaximum()
        : r.selectQuantity(requested, bound(cx-23,596,cx+24,648), 99,
            new Point(cx+58,626),new Point(cx-58,626),shelf::selected);
    Point submit = shelf.selected();
    if (submit == null || r.number(bound(submit.x-23,596,submit.x+24,648)) != quantity)
      throw new Exception("茶叶或已选份数发生变化");
    r.log("喝茶 · " + tea + "已核对" + (requested == 0 ? "最大份数 " : "份数 ") + quantity + " 份");
    r.submit(submit);
    if (!inviteGuest(name, tea)) return "茶叶或今日次数不足";
    List<String> options = new ArrayList<>();
    Map<String, List<String>> replies = new HashMap<>();
    JSONArray branches = answers.getJSONArray("branches"), topics = answers.getJSONArray("topics");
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
    return name + " · " + tea + "，" + TeaConversation.finish(r, name, options, replies);
  }

  private boolean inviteGuest(String name, String tea) throws Exception {
    Rect inviteArea = new Rect(960, 524, 1280, 720);
    Rect floor = new Rect(30,145,1250,620);
    JSONArray outfits = RoomPictures.all(r.svc, r.store.asset("looks.json"), name);
    TeaGuests looks = new TeaGuests(r, name);
    long started = SystemClock.elapsedRealtime(), previewAt = 0;
    int checked = 0, page = 0;
    r.progress("寻找" + name);
    while (true) {
      r.watch();
      Point preview = r.tpl("teaConfirmPreview");
      if (preview != null) {
        if (SystemClock.elapsedRealtime() >= previewAt) {
          r.submit(preview);
          previewAt = SystemClock.elapsedRealtime() + 1500;
        }
        continue;
      }
      Point invite = v.match("tea_yaoqing", inviteArea);
      if (invite == null) invite = r.exact("邀请", inviteArea);
      if (invite != null && invitedName(v, name)) {
        confirmGuest(invite, name, tea, started, checked);
        return true;
      }
      List<Point> guests = v.find("tea_qipao", floor, 14);
      if (guests.isEmpty()) {
        if (r.first(MODAL, "今日邀约次数已用尽", "今日品茗次数已用尽", "茶叶不足") != null)
          return false;
        continue;
      }
      Map<Point,Double> scores = new HashMap<>();
      for (Point guest : guests) scores.put(guest,
          appearance(guest, outfits) + 2 * looks.score(TeaGuests.sample(v.pixels, guest)));
      guests.sort((a,b) -> Double.compare(scores.get(b),scores.get(a)));
      for (int i = 0; i < guests.size(); i++) {
        Point guest = guests.get(i);
        if (i > 0) {
          // Other guests may walk while the invitation card is open.
          guest = v.match("tea_qipao", bound(guest.x-58,guest.y-42,guest.x+58,guest.y+42));
          if (guest == null) continue;
        }
        int[] sample = TeaGuests.sample(v.pixels, guest);
        r.touch(guest); checked++;
        for (int frame = 0; frame < 2; frame++) {
          r.shot();
          invite = v.match("tea_yaoqing", inviteArea);
          if (invite == null) invite = r.exact("邀请", inviteArea);
          if (invite != null && invitedName(v, name)) {
            looks.remember(sample);
            confirmGuest(invite, name, tea, started, checked);
            return true;
          }
          if (invite != null) break;
        }
      }
      boolean right = page++ % 2 == 0;
      r.swipe(right ? 1020 : 216, 500, right ? 210 : 1040, 500);
    }
  }

  private void confirmGuest(Point invite, String name, String tea, long started, int checked)
      throws Exception {
    r.progress("已确认" + name + " · " + tea);
    r.log("喝茶 · 已核对邀约姓名 " + name + " · 点选 " + checked + " 位 · "
        + (SystemClock.elapsedRealtime()-started) + " ms");
    r.submit(invite);
  }

  // Multiple costumes can share colors. This score only changes the order in which nameplates are
  // read.
  double appearance(Point bubble, JSONArray outfits) {
    if (outfits == null) return 0;
    int[] histogram = new int[20];
    float[] hsv = new float[3];
    int samples = 0;
    for (int y = Math.max(0, bubble.y + 30); y < Math.min(720, bubble.y + 147); y += 4) {
      for (int x = Math.max(0, bubble.x - 66); x < Math.min(1280, bubble.x - 12); x += 4) {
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
    double best = 0;
    for (int i = 0; i < outfits.length(); i++) {
      JSONArray colors = outfits.optJSONObject(i).optJSONArray("colors");
      if (colors == null) continue;
      double overlap = 0;
      for (int j = 0; j < histogram.length; j++)
        overlap += Math.min(histogram[j] / (double) samples, colors.optInt(j) / 1000.0);
      best = Math.max(best, overlap);
    }
    return best;
  }

  static boolean invitedName(Vision v, String name) throws Exception {
    Rect target = new Rect(1030, 503, 1278, 652);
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
