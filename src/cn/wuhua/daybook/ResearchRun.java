package cn.wuhua.daybook;

import static cn.wuhua.daybook.ResearchScreen.Page;

import android.graphics.*;
import android.os.SystemClock;
import java.util.*;

final class ResearchRun {
  final Runner r;
  final ResearchScreen s;
  final ResearchCards cards;
  final ResearchRoster roster;
  final ResearchExchange exchange;
  final String[] team;
  boolean normalChecked, directionChecked, initialReady, rosterSubmitted, ending, lineupChecked;
  int lastShortage, importedMembers = 4;
  boolean roundUnderway, enteredDirection, finalNode, finalBattleSettled;
  boolean firstNodePending;
  boolean joinSubmitted;
  int importSlot = -1, step, passes, attempts;
  long lastPageAt, battleSeen, lastAutoTap, loadingUntil, nextEntryTap;
  int lastMove, moveTries, lineupRetries, centeredStep;
  Page last;

  ResearchRun(Runner runner) throws Exception {
    r = runner;
    s = new ResearchScreen(r.v);
    cards = new ResearchCards(s);
    exchange = new ResearchExchange(this);
    team = ResearchProject.team(r.p);
    roster = new ResearchRoster(r, s, team);
  }

  String run() throws Exception {
    r.stage("自动研学", "识别当前游戏位置");
    r.log("自动研学 · 金银纪行 · 普通 · 破军");
    while (true) {
      r.watch();
      Page page = s.page();
      // Settlement can disappear between two captures, before the usual stabilization delay.
      if (page == Page.SUCCESS) ending = true;
      else if (ending && page != Page.UNKNOWN) return roundFinished();
      if (ending && page == Page.UNKNOWN) {
        if (now() - lastPageAt > 3500) return roundFinished();
        r.sleep(300);
        continue;
      }
      if (enteredDirection && (page == Page.HUB || page == Page.THEME)) return roundFinished();
      if (page == Page.FINAL || step == ResearchScreen.ROUTE.length) finalNode = true;
      if (finalNode && page == Page.STATS) finalBattleSettled = true;
      switch (page) {
        case MAP:
        case REST:
        case REPAIR:
        case REPAIR_RESULT:
        case IMPORT:
        case JOIN:
        case EXCHANGE:
        case SWAP:
        case SWAP_PICK:
        case FINAL:
        case ELITE:
        case ENEMY:
        case PREP:
        case SHORT_TEAM:
        case DEPLOY:
        case BATTLE:
        case STATS:
        case DRAFT:
        case AWARD:
        case SUCCESS:
          roundUnderway = true;
          break;
        case HUB:
        case THEME:
        case BOSSES:
        case BOSS:
        case DIRECTION:
        case WEEKLY:
          if (roundUnderway) return roundFinished();
          break;
        default:
          break;
      }
      if (page != last) {
        last = page;
        attempts = 0;
        passes = 0;
        lastPageAt = now();
        android.util.Log.d("WHMX_RESEARCH", "page=" + page + " step=" + step);
        if (page != Page.ROSTER) rosterSubmitted = false;

        if (page == Page.MAP) {
          exchange.reset();
          if (joinSubmitted && importSlot >= 4) {
            importedMembers = Math.max(importedMembers, importSlot + 1);
            joinSubmitted = false;
          }
          lastMove = 0;
          centeredStep = 0;
          moveTries = 0;
        }
        // Read the destination again once the game has finished replacing its controls.
        if (page != Page.UNKNOWN && page != Page.BATTLE) {
          r.sleep(380);
          continue;
        }
      }
      if (page == Page.THEME || page == Page.HUB) {
        researchEntry(page);
        r.sleep(330);
        continue;
      }
      if (page != Page.BATTLE && page != Page.UNKNOWN && page != Page.MAP && page != Page.SWAP && attempts++ >= 9)
        throw new Exception("页面未响应 · " + r.svc.detail);
      switch (page) {
        case GUIDE:
          action("从研学见闻返回", 54, 32);
          break;
        case WEEKLY:
          action("收起周常奖励", 640, 638);
          break;
        case BOSSES:
          initialReady = false;
          normalChecked = false;
          directionChecked = false;
          step = 0;
          importSlot = -1;
          tapRef("选择中间首领猼訑", "bossList");
          break;
        case BOSS:
          if (!s.has("bossName")) action("返回首领选择", 1245, 113);
          else if (!normalChecked
              && !s.has("normal")
              && !s.line(new Rect(835, 181, 1064, 228)).contains("普通")) {
            action("选择普通难度", 326, 289);
          } else {
            normalChecked = true;
            boolean empty = s.emptyBossSlot();
            if (!initialReady || empty) {
              if (initialReady && ++lineupRetries > 2) throw new Exception("游戏未保存初始四人编队");
              initialReady = false;
              action("设置初始四位器者", 886, 456);
            } else {
              directionChecked = true;
              action("打开辅助效果方向", 1010, 566);
            }
          }
          break;
        case ROSTER:
          if (rosterSubmitted) {
            r.xy(1188, 688);
            break;
          }
          if (s.has("battleTraining") || r.txt("培训", new Rect(100, 631, 400, 707)) != null) {
            roster.combat();
            lineupChecked = true;
          } else if (s.has("counter")) {
            roster.initial();
            initialReady = true;
          } else if (importSlot >= 4) roster.join(importSlot);
          else {
            // The full-screen picker hides party size. Return to its preview to identify the slot.
            action("返回预览核对导入位置", 1035, 688);
            break;
          }
          rosterSubmitted = true;
          break;
        case DIRECTION:
          if (!directionChecked) action("核对首领和难度", 1245, 113);
          else if (!s.has("pojunDir")) action("选择破军方向", 404, 470);
          else {
            enteredDirection = true;
            firstNodePending = true;
            loadingUntil = now() + 9500;
            action("以破军方向进入地图", 1014, 569);
          }
          break;
        case MAP:
          map();
          break;
        case REPAIR:
          action("修复节点 · 检查可复活器者", 1042, 517);
          break;
        case REPAIR_RESULT:
          {
            Point ready = r.first(new Rect(870, 515, 1150, 610), "确认", "确定");
            if (ready != null || s.has("swapDone")) action("确认修复结果", 1035, 558);
            else {
              Point candidate = r.first(new Rect(640, 233, 1035, 542), team);
              if (candidate != null) r.touch(candidate);
            }
            break;
          }
        case REST:
          firstNodePending = false;
          action("驻足小憩 · 休息", 1042, 517);
          break;
        case ENEMY:
        case ELITE:
        case FINAL:
          lineupChecked = false;
          lastShortage = 0;
          action("进入战前准备", 1042, 517);
          break;
        case IMPORT:
          joinSubmitted = false;
          importSlot = slot();
          action("导入" + team[importSlot], 1042, 517);
          break;
        case JOIN:
          join();
          break;
        case EXCHANGE:
          action("打开等价交换", 1042, 517);
          break;
        case SWAP:
          exchange.comparison();
          break;
        case SWAP_PICK:
          exchange.pick();
          break;
        case PREP:
          prepareBattle();
          break;
        case SHORT_TEAM:
          // There can be six positions with only four or five imported members.
          if (!lineupChecked) {
            action("返回核对上阵器者", 528, 430);
          } else action("确认使用已导入的队伍", 778, 430);
          break;
        case DEPLOY:
          battleSeen = now();
          tapRef("布阵完成，开始战斗", "deploy");
          break;
        case BATTLE:
          battle();
          break;
        case STATS:
          battleSeen = now();
          tapRef("战斗结算完成", "statsOK");
          break;
        case DRAFT:
          int chosen = cards.draft();
          action("挑选奇策", chosen, 250);
          r.sleep(240);
          r.shot();
          if (s.page() == Page.DRAFT && cards.draft() == chosen) tapRef("确认本轮奇策", "cardOK");
          break;
        case AWARD:
          if (s.has("cardOK") || s.has("awardConfirm")) tapRef("确认新获得的奇策", "cardOK");
          break;
        case SUCCESS:
          tapRef("研学成功，结束本轮", "rollEnd");
          break;
        case UNKNOWN:
          recover();
          break;
      }
      r.sleep(page == Page.BATTLE ? 1250 : 440);
    }
  }

  void prepareBattle() throws Exception {
    if (!s.has("prepareStart")) throw new Exception("未认出战前准备的开始键");
    if (!lineupChecked) {
      // Between import nodes a fifth or sixth open position can legitimately stay empty.
      // On a mid-run start only use the route position or recruits we have actually seen.
      int expected = Math.max(importedMembers, step >= 8 ? 6 : step >= 6 ? 5 : 4);
      int missing = s.missingCombatSlots(expected);
      if (missing > 0) {
        // The game briefly paints all six pluses before restoring the portraits.
        if (missing != lastShortage || (missing >= 4 && now() - lastPageAt < 1800)) {
          lastShortage = missing;
          r.progress("等待战前器者载入");
          return;
        }
        if (!s.has("quick")) throw new Exception("上阵器者不足，未认出快速编队入口");
        tapRef("补上缺少的已导入器者", "quick");
        return;
      }
    }
    lineupChecked = true;
    loadingUntil = now() + 20000;
    tapRef("开始本场战斗", "prepareStart");
  }

  String roundFinished() throws Exception {
    if (ending) return "已确认研学成功，本轮结束";
    if (finalBattleSettled) return "末站战斗已结算并离开本轮，已停止";
    throw new Exception("已离开本轮研学，未能核实通关结果，已停止");
  }

  void researchEntry(Page page) throws Exception {
    Point entry = s.entryButton(page);
    if (now() - lastPageAt > 25000)
      throw new Exception(page == Page.HUB ? "金银纪行入口未就绪，已停留在当前页" : "主题入口未就绪，已停留在当前页");
    if (entry == null) {
      r.progress(page == Page.HUB ? "等待研学启程或继续研学按钮" : "等待进入主题按钮");
      return;
    }
    if (now() < nextEntryTap) return;
    boolean selecting = page == Page.THEME && !s.goldSelected();
    if (selecting) action("选择金银纪行", 144, 310);
    else action(page == Page.HUB ? "从金银纪行进入研学" : "进入金银纪行", entry.x, entry.y);
    // The previous screen remains visible while the destination slides into place.
    nextEntryTap = now() + (selecting ? 1300 : 3200);
    loadingUntil = now() + 9500;
  }

  long now() {
    return SystemClock.elapsedRealtime();
  }

  void action(String label, int x, int y) throws Exception {
    android.util.Log.d("WHMX_RESEARCH", label + " (" + x + "," + y + ")");
    r.progress(label);
    r.xy(x, y);
  }

  void tapRef(String label, String key) throws Exception {
    Point p = s.center(key);
    action(label, p.x, p.y);
  }

  int slot() throws Exception {
    if (s.has("party4")) return 4;
    if (s.has("party5")) return 5;
    if (step == 5 || step == 7) return step == 5 ? 4 : 5;
    throw new Exception("未能核对当前已有四人还是五人");
  }

  void join() throws Exception {
    importSlot = slot();
    if (s.has("joinPlus")) {
      tapRef("选择导入器者 · " + team[importSlot], "joinPlus");
      return;
    }
    if (s.has("joinOK")) {
      String name = team[importSlot];
      String read = s.line(new Rect(752, 433, 899, 467));
      Point label = r.exact(name, new Rect(720, 430, 935, 505));
      if (label == null
          && !Vision.norm(name).equals(read)
          && !roster.previewMatches(name)
          && !(name.equals(ResearchProject.DEFAULT[importSlot]) && s.has("preview" + importSlot))) {
        // A manually preselected or mismatched card can be reopened and corrected.
        action("重选并核对「" + name + "」", 830, 321);
        return;
      }
      tapRef("确认加入 · " + name, "joinOK");
      joinSubmitted = true;
    }
  }

  void map() throws Exception {
    ResearchScreen.Move move = firstNodePending ? s.openingMove() : s.move();
    if (!firstNodePending && step == 0 && move == null) move = s.openingMove();
    if (move != null) {
      if (move.step == 1) firstNodePending = true;
      if (!firstNodePending && (move.point.x > 1140 || move.point.x < 140) && centeredStep != move.step) {
        centeredStep = move.step;
        pan(move.point.x > 1140);
        return;
      }
      r.sleep(230);
      r.shot();
      if (s.page() != Page.MAP) return;
      ResearchScreen.Move still = firstNodePending ? s.openingMove() : s.move();
      if (still == null || still.step != move.step || Math.abs(still.point.x - move.point.x) > 4
          || Math.abs(still.point.y - move.point.y) > 4)
        return;
      move = still;
      if (lastMove != move.step) {
        lastMove = move.step;
        moveTries = 0;
      }
      if (++moveTries > 7) throw new Exception("点击地图节点后未进入事件，请检查游戏触摸状态");
      if (step != move.step)
        r.log("自动研学 · 第 " + move.step + "/12 站 " + ResearchScreen.ROUTE[move.step - 1]);
      step = move.step;
      passes = 0;
      action("第 " + step + "/12 站 · " + ResearchScreen.ROUTE[step - 1], move.point.x, move.point.y);
      r.sleep(450);
      return;
    }
    if (firstNodePending) {
      r.progress("等待开场地图停稳，核对第一列驻足小憩");
      if (now() - lastPageAt > 25000) throw new Exception("开场第一列的驻足小憩持续未能确认");
      return;
    }
    if (now() - lastPageAt < (step == 0 ? 4000 : 1900) || ending) {
      r.progress("等待地图展开或整轮结算");
      return;
    }
    if (passes >= 34) throw new Exception("地图往返检查后仍未找到录像路线上的当前位置");
    r.progress("移动地图，寻找当前头像和下一节点");
    // Reach both ends even when the starting viewport was manually moved.
    boolean forward = passes++ < 12;
    pan(forward);
  }

  void pan(boolean forward) throws Exception {
    // A long fast fling can carry both pins past the viewport before the next screenshot.
    int start = forward ? 910 : 565, end = forward ? 565 : 910;
    r.drag(start, 431, end, 431, 840);
    r.sleep(680);
  }

  void battle() throws Exception {
    battleSeen = now();
    if (s.has("onDuty")) {
      r.progress("战斗托管中，等待游戏结算");
      return;
    }
    if (s.manualBattle() && now() - lastAutoTap >= 1800) {
      action("开启自动战斗", 1237, 159);
      lastAutoTap = now();
    } else r.progress("战斗进行中，等待游戏结算");
  }

  void recover() throws Exception {
    if (now() - lastPageAt < 1500 || now() < loadingUntil) return;
    if (r.loginNotice.handle(r)) return;
    Rect middle = new Rect(300, 171, 1000, 540);
    Point confirm = r.first(middle, "=确认", "=确定");
    if (confirm != null && r.first(middle, "自动战斗", "自动作战", "开启托管") != null) {
      r.touch(confirm);
      return;
    }
    if (r.first(middle, "战斗失败", "作战失败", "研学失败") != null) throw new Exception("游戏显示本场失败，研学已停止");
    if (r.homeScreen()) {
      if (roundUnderway) throw new Exception("本轮已离开研学并返回主页，已停止");
      Point themed = HomeMenu.button(r.v, "homeResearch");
      if (themed != null) {
        r.progress("从主页进入博物研学");
        r.navigate(themed);
      } else if (s.has("homeEntry")) tapRef("从主页进入博物研学", "homeEntry");
      else {
        Point entry = r.first(new Rect(1020, 260, 1278, 453), "博物研学", "研学", "博物");
        if (entry == null) throw new Exception("主页上未找到博物研学入口");
        r.touch(entry);
      }
      return;
    }
    if (r.loginBox() || r.loginTitle()) {
      if (roundUnderway) throw new Exception("本轮中途返回登录，已停止");
      r.stage("自动研学", "等待登录进入游戏");
      new PhoneGate(r).verify();
      return;
    }
    // Give a battle cutscene or a loading screen time to resolve. Never dismiss a result on a
    // timer.
    if (battleSeen > 0 && now() - battleSeen < 12000) return;
    if (r.first(Runner.TOP, "研学见闻", "研学易市", "图鉴", "主题选择") != null) {
      action("返回研学入口", 54, 32);
      return;
    }
    r.progress("识别页面并返回研学入口");
    long began = now();
    r.home(
        false,
        false,
        () ->
            s.page() != Page.UNKNOWN || r.loginBox() || r.loginTitle() || now() - began > 7000 ? new Point() : null);
    if (s.page() == Page.UNKNOWN && !r.homeScreen() && !r.loginBox() && !r.loginTitle() && now() - began > 6900) {
      Point cancel = r.first(middle, "取消退出", "取消离开", "取消");
      if (cancel != null) r.touch(cancel);
      else {
        Point back = r.first(new Rect(0, 0, 122, 88), "@readEventBack", "返回");
        if (back != null) r.touch(back);
        else if (now() - lastPageAt > 18000 && battleSeen == 0) r.back();
      }
      if (now() - lastPageAt > 65000) throw new Exception("当前页面持续没有可确认的研学入口或返回操作");
    }
  }
}
