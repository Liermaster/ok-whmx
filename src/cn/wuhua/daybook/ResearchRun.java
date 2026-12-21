package cn.wuhua.daybook;

import static cn.wuhua.daybook.ResearchScreen.Page;

import android.graphics.*;
import java.util.*;

final class ResearchRun {
  final Runner r;
  final ResearchScreen s;
  final ResearchCards cards;
  final ResearchRoster roster;
  final ResearchExchange exchange;
  final String[] team;
  boolean directionChecked, initialReady, rosterSubmitted, ending, lineupChecked;
  int lastShortage, importedMembers = 4;
  private int repairStep=-1,repairTries,smallestGap=7;
  void checkRepair(int gap)throws Exception{
    if(repairStep!=step||gap<smallestGap){
      repairStep=step;repairTries=0;smallestGap=gap;
    }
    if(++repairTries>2)throw new Exception("研学补员两次仍无进展，未再打开编队或开战");
  }
  boolean startSent;
  long startedAt, battleSince;
  int autoTries;
  boolean roundUnderway, enteredDirection, finalNode, finalBattleSettled;
  boolean firstNodePending;
  boolean seenResearch;
  int homeEntryTries;
  String entryStage = "研学入口";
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
    r.researchViewport = new ResearchViewport(s);
    try {
      return runRound();
    } finally {
      r.researchViewport.close();
      r.researchViewport = null;
    }
  }

  private String runRound() throws Exception {
    r.stage("自动研学", "识别当前游戏位置");
    r.log("自动研学 · 金银纪行 · 普通 · 破军");
    long runDeadline=now()+45*60_000L;
    int unsent=0;
    while (true) {
      long epoch=r.svc.focusEpoch;
      try {
      r.watch();
      if(now()>runDeadline)throw new Exception("研学本轮超过等待上限，已停止");
      Page page = s.page();
      if(page==Page.BATTLE){
        if(battleSince==0)battleSince=now();
        if(now()-battleSince>420000)throw new Exception("未核实本场战斗结束，已停止");
      }else if(page!=Page.UNKNOWN){battleSince=0;autoTries=0;}
      if(page==Page.MAP||page==Page.ROSTER||page==Page.STATS||page==Page.BATTLE)startSent=false;
      if(exchange.waitingForMap(page)){
        r.sleep(300);
        continue;
      }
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
        case SWAP_LEAVE:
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
        if (page != Page.UNKNOWN) seenResearch = true;
        attempts = 0;
        passes = 0;
        lastPageAt = now();
        android.util.Log.d("WHMX_RESEARCH", "page=" + page + " step=" + step);
        if (step == 0) {
          String name = entryPageName(page);
          if (name != null && !name.equals(entryStage)) {
            entryStage = name;
            r.log("自动研学 · 已进入" + name);
          }
        }
        if (page != Page.ROSTER && page != Page.UNKNOWN) rosterSubmitted = false;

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
          r.progress("从研学见闻返回");
          r.navigate(r.pageBack());
          break;
        case WEEKLY:
          action("收起周常奖励", 640, 638);
          break;
        case BOSSES:
          initialReady = false;
          directionChecked = false;
          step = 0;
          importSlot = -1;
          tapRef("选择中间首领猼訑", "bossList");
          break;
        case BOSS:
          configureBoss();
          break;
        case ROSTER:
          if (rosterSubmitted) {
            r.progress("等待保存编队");
            break;
          }
          if (s.has("battleTraining") || r.txt("培训", new Rect(100, 631, 400, 707)) != null) {
            roster.combat();
            lineupChecked = false;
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
          else if (s.control("pojunDir")==null) {
            Point wheel=s.control("directionWheel");
            if(wheel!=null)action("选择破军方向",wheel.x-Math.round(136*r.v.unitX()),wheel.y+Math.round(146*r.v.unitY()));
            else r.progress("等待辅助效果方向显示");
          }
          else {
            enteredDirection = true;
            firstNodePending = true;
            loadingUntil = now() + 9500;
            Point entry=s.control("direction");
            if(entry!=null)action("以破军方向进入地图",entry.x,entry.y);
          }
          break;
        case MAP:
          map();
          break;
        case REPAIR:
          eventChoice("修复节点 · 检查可复活器者");
          break;
        case REPAIR_RESULT:
          {
            Point ready = r.first(new Rect(870, 515, 1150, 610), "确认", "确定");
            if(ready!=null)r.touch(ready);else if(s.has("swapDone"))tapRef("确认修复结果","swapDone");
            else {
              Point candidate = r.first(new Rect(640, 233, 1035, 542), team);
              if (candidate != null) r.touch(candidate);
            }
            break;
          }
        case REST:
          firstNodePending = false;
          eventChoice("驻足小憩 · 休息");
          break;
        case ENEMY:
        case ELITE:
        case FINAL:
          lineupChecked = false;
          lastShortage = 0;
          eventChoice("进入战前准备");
          break;
        case IMPORT:
          joinSubmitted = false;
          importSlot = slot();
          eventChoice("导入" + team[importSlot]);
          break;
        case JOIN:
          join();
          break;
        case EXCHANGE:
          eventChoice("打开等价交换");
          break;
        case SWAP_LEAVE:
          exchange.confirmLeave();
          break;
        case SWAP:
          exchange.comparison();
          break;
        case SWAP_PICK:
          exchange.pick();
          break;
        case PREP:
          if(stableBattleControl(Page.PREP,"prepareStart"))prepareBattle();
          break;
        case SHORT_TEAM:
          shortage();
          break;
        case DEPLOY:
          if(!stableBattleControl(Page.DEPLOY,"deploy"))break;
          battleSeen = now();
          Point deploy=s.control("deploy");
          if(deploy!=null){r.progress("布阵完成，开始战斗");r.checkedTouch(deploy);}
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
          action("挑选奇策", chosen, r.v.middleY(250));
          r.sleep(240);
          r.shot();
          if (s.page() == Page.DRAFT && cards.draft() == chosen) tapRef("确认本轮奇策", "cardOK");
          break;
        case AWARD:
          Point ok=s.control("cardOK");
          if(ok==null){
            Point rail=s.control("awardConfirm");
            if(rail!=null)ok=r.first(r.v.anchored(new Rect(795,606,994,691),640,360),"=确认","=确定");
          }
          if(ok!=null)action("确认新获得的奇策",ok.x,ok.y);
          else r.progress("等待奇策确认按钮");
          break;
        case SUCCESS:
          tapRef("研学成功，结束本轮", "rollEnd");
          break;
        case UNKNOWN:
          recover();
          break;
      }
      unsent=0;
      r.sleep(page == Page.BATTLE ? 1250 : 440);
      }catch(FrameGuard.NotSent veto){
        // A transition can complete while an older control is being reviewed.
        // Never replay the old coordinates. Re-enter through a fresh page read.
        r.svc.check(r.token);
        if(r.svc.focusEpoch!=epoch||++unsent>5)throw veto;
        r.progress("等待研学页面停稳，重新识别当前步骤");
        r.log("自动研学 · 原手势未发出，重新核对页面 · "+unsent);
        r.sleep(480);
      }
    }
  }

  private int normalTaps,normalUnclear;
  void configureBoss() throws Exception {
    if (!s.targetBoss()) {
      action("返回首领选择", 1245, 113);
      return;
    }
    ResearchScreen.Difficulty difficulty = s.bossDifficulty();
    if (difficulty == ResearchScreen.Difficulty.UNKNOWN) {
      r.progress("等待首领难度选项显示完整");
      return;
    }
    if (difficulty == ResearchScreen.Difficulty.OTHER) {
      directionChecked = false;
      initialReady = false;
      Point first=s.normalTab();
      if(first==null){
        if(++normalUnclear>8)throw new Exception("未识别普通难度文字，未切换难度");
        r.progress("等待普通难度标签显示");return;
      }
      long epoch=r.svc.focusEpoch,layout=r.v.layoutVersion;
      r.sleep(250);r.watch();
      if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
      Point fresh=s.normalTab();
      if(layout!=r.v.layoutVersion||!ScreenGeometry.close(first,fresh,6))return;
      if(normalTaps>=3)throw new Exception("选择普通后难度没有改变，未开战");
      r.progress("切换普通难度");
      r.navigate(fresh);
      if(!r.navigationDeferred)normalTaps++;
      r.sleep(530);
      r.progress("核对首领及已选难度");
      return;
    }
    normalTaps=normalUnclear=0;
    if(initialReady&&(s.emptyBossSlot()||s.portraitCount()!=4)){
      r.progress("等待首领页显示四位初始器者");
      for(int wait=0;wait<6&&(s.emptyBossSlot()||s.portraitCount()!=4);wait++){
        r.sleep(565);r.watch();
        if(s.page()!=Page.BOSS||!s.targetBoss()||s.bossDifficulty()!=ResearchScreen.Difficulty.NORMAL)return;
      }
      if(s.emptyBossSlot()||s.portraitCount()!=4)r.log("自动研学 · 首领页仅确认 "+s.portraitCount()+"/4，复核整队");
    }
    if (!initialReady || s.emptyBossSlot() || s.portraitCount()!=4) {
      if (initialReady && ++lineupRetries > 1) throw new Exception("提交 4/4 后首领页仍有空位，未进入研学");
      initialReady = false;
      tapRef("设置初始四位器者", "bossSlots");
      return;
    }
    Point choose=s.control("bossAction");
    if(choose==null){r.progress("等待选择辅助效果方向按钮");return;}
    if(!directionChecked)r.log("自动研学 · 首领页已确认四个初始位均有器者");
    directionChecked=true;
    action("打开辅助效果方向",choose.x+Math.round(93*r.v.unitX()),choose.y-Math.round(5*r.v.unitY()));
  }

  private boolean stableBattleControl(Page page,String key)throws Exception{
    Point first=page==Page.PREP?s.startButton():s.control(key);
    if(first==null){r.progress("等待开战控件显示");return false;}
    r.sleep(160);
    r.watch();
    if(s.page()!=page)return false;
    Point next=page==Page.PREP?s.startButton():s.control(key);
    return next!=null&&Math.abs(next.x-first.x)<=5&&Math.abs(next.y-first.y)<=5;
  }

  void shortage()throws Exception{
    Point first=s.teamButton(lineupChecked);
    if(first==null){r.progress("等待确认缺员弹窗");return;}
    r.sleep(190);
    r.watch();
    if(s.page()!=Page.SHORT_TEAM)return;
    Point next=s.teamButton(lineupChecked);
    if(next==null||Math.abs(first.x-next.x)>5||Math.abs(first.y-next.y)>5)return;
    r.progress(lineupChecked?"确认使用已导入的队伍":"返回核对上阵器者");
    r.submit(next);
    // A transition may leave the dialog visible for a few more frames.
    for(int i=0;i<8;i++){
      r.sleep(320);r.watch();
      if(s.page()!=Page.SHORT_TEAM)return;
    }
    throw new Exception("缺员提示仍未关闭，已停止重复点击");
  }

  void prepareBattle() throws Exception {
    Point begin=s.startButton();
    if(begin==null){r.progress("等待战前准备的开始按钮亮起");return;}
    if(startSent){
      if(now()-startedAt>12500)throw new Exception("研学已点开始，未收到结果，不重复提交");
      r.progress("等待战前确认或布阵");return;
    }
    {
      // Between import nodes a fifth or sixth open position can legitimately stay empty.
      // On a mid-run start only use the route position or recruits we have actually seen.
      int expected = Math.max(importedMembers, step >= 8 ? 6 : step >= 6 ? 5 : 4);
      int missing = s.missingCombatSlots(expected);
      if(missing<0){lineupChecked=false;r.progress("有槽位无法确认，等待卡面加载");return;}
      if (missing > 0) {
        // The game briefly paints all six pluses before restoring the portraits.
        if (missing != lastShortage || (missing >= 4 && now() - lastPageAt < 1800)) {
          lastShortage = missing;
          r.progress("等待战前器者载入");
          return;
        }
        lineupChecked=false;
        Point quick=s.control("quick");
        if(quick==null){r.progress("等待快速编队入口");return;}
        checkRepair(missing);
        action("补上缺少的已导入器者",quick.x,quick.y);
        return;
      }
    }
    int required=Math.max(importedMembers,step>=8?6:step>=6?5:4);
    lineupChecked=false;
    long layout=r.v.layoutVersion;
    ResearchSlots board=new ResearchSlots(s);
    List<String> names=board.lineup(required,team);
    r.sleep(220);r.watch();
    if(layout!=r.v.layoutVersion||s.page()!=Page.PREP||s.missingCombatSlots(required)!=0||!ScreenGeometry.close(begin,s.startButton(),5)){
      lineupChecked=false;return;
    }
    List<String> confirmed=board.lineup(required,team);
    if(names==null||confirmed==null||!names.equals(confirmed))
      throw new Exception("研学战前器者姓名与导入名单不符或尚未读清，未开战");
    repairStep=-1;repairTries=0;smallestGap=7;
    r.progress("开始本场战斗");
    r.verifiedSubmit(s.startButton(),null,board.evidence());
    lineupChecked=true;startSent=true;startedAt=now();
    loadingUntil = startedAt + 20000;
  }

  String roundFinished() throws Exception {
    if (ending) return "已确认研学成功，本轮结束";
    if (finalBattleSettled) return "末站战斗已结算并离开本轮，已停止";
    throw new Exception("已离开本轮研学，未能核实通关结果，已停止");
  }

  void researchEntry(Page page) throws Exception {
    if (now() - lastPageAt > 25000)
      throw new Exception(page == Page.HUB ? "金银纪行入口未就绪，已停留在当前页" : "主题入口未就绪，已停留在当前页");
    if (now() < nextEntryTap) return;
    if (page == Page.THEME) {
      Point gold = s.goldTheme();
      if (gold == null) { r.progress("等待金银纪行主题卡片"); return; }
      if (!s.goldSelected(gold)) {
        action("选择金银纪行", gold.x, gold.y);
        nextEntryTap = now() + 1300;
        loadingUntil = now() + 9500;
        return;
      }
    }
    Point entry = s.entryButton(page);
    if (entry == null) {
      r.progress(page == Page.HUB ? "等待研学启程或继续研学按钮" : "等待进入主题按钮");
      return;
    }
    action(page == Page.HUB ? "从金银纪行进入研学" : "进入金银纪行", entry.x, entry.y);
    // The previous screen remains visible while the destination slides into place.
    nextEntryTap = now() + 3200;
    loadingUntil = now() + 9500;
  }

  long now() {
    return r.elapsed();
  }

  private static String entryPageName(Page page) {
    switch (page) {
      case THEME: return "主题选择";
      case HUB: return "金银纪行大厅";
      case BOSSES: return "首领列表";
      case BOSS: return "首领设置";
      case ROSTER: return "器者编队";
      case DIRECTION: return "辅助效果方向";
      case MAP: return "研学地图";
      default: return null;
    }
  }

  void eventChoice(String label)throws Exception{
    Point ribbon=s.control("eventAction");
    if(ribbon==null){r.progress("等待核对节点按钮");return;}
    Point ref=s.center("eventAction");
    action(label,ribbon.x+Math.round((1042-ref.x)*r.v.unitX()),ribbon.y+Math.round((517-ref.y)*r.v.unitY()));
  }

  void action(String label, int x, int y) throws Exception {
    android.util.Log.d("WHMX_RESEARCH", label + " (" + x + "," + y + ")");
    r.progress(label);
    r.xy(x, y);
  }

  void tapRef(String label, String key) throws Exception {
    Point p=s.control(key);
    if(p==null)throw new Exception("控件位置未确认 · "+label);
    action(label,p.x,p.y);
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
    r.listDrag(()->s.page()==Page.MAP,start, 431, end, 431, 840);
    r.sleep(680);
  }

  void battle() throws Exception {
    battleSeen = now();
    if (s.has("onDuty")) {
      r.progress("战斗托管中，等待游戏结算");
      return;
    }
    if (s.manualBattle() && now() - lastAutoTap >= 1800) {
      Point target=s.control("manualAuto");
      if(target==null)target=s.control("auto");
      if(target==null||s.has("autoEnabled")){r.progress("等待核对战斗托管按钮");return;}
      r.sleep(160);r.watch();
      Point again=s.control("manualAuto");
      if(again==null)again=s.control("auto");
      if(!ScreenGeometry.close(target,again,5)||!s.manualBattle()||s.has("onDuty")||s.has("autoEnabled"))return;
      if(++autoTries>3)throw new Exception("未确认托管已开启，不重复点击");
      action("开启自动战斗",again.x,again.y);
      lastAutoTap=now();
    } else r.progress("战斗进行中，等待游戏结算");
  }

  void recover() throws Exception {
    if (now() - lastPageAt < 1500 || now() < loadingUntil) return;
    if (r.loginNotice.handle(r)) return;
    Rect middle = new Rect(300, 171, 1000, 540);
    Point confirm = r.first(middle, "=确认", "=确定");
    if (confirm != null && r.first(middle, "自动战斗", "自动作战", "开启托管") != null) {
      r.checkedTouch(confirm);
      return;
    }
    if (r.first(middle, "战斗失败", "作战失败", "研学失败") != null) throw new Exception("游戏显示本场失败，研学已停止");
    if (r.homeScreen()) {
      if (roundUnderway) throw new Exception("本轮已离开研学并返回主页，已停止");
      if (homeEntryTries >= 3) throw new Exception("已三次从主页进入博物研学，最后确认：" + entryStage);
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
      homeEntryTries++;
      r.log("自动研学 · 从主页打开博物研学，第 " + homeEntryTries + " 次");
      lastPageAt = now();
      loadingUntil = now() + 5000;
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
    Rect title = new Rect(55, 2, 276, 70);
    if (r.first(title, "=研学见闻", "=研学易市", "=图鉴") != null) {
      r.navigate(r.pageBack());
      loadingUntil = now() + 2000;
      return;
    }
    if (now() - lastPageAt > 45000)
      throw new Exception("研学页面持续未能识别，已留在现场。最后确认：" + entryStage);
    // An animated research page can already display the game's home/back controls.
    // Navigate out only on a positively identified, unrelated starting screen.
    if (homeEntryTries == 0 && !seenResearch) {
      if (r.signPanel()) { r.navigate(r.tpl("signX")); return; }
      if (r.successReward()) { r.dismissReward(); return; }
      Point home = TaskRewards.profileExit(r);
      if (home == null && r.first(title, "=任务", "=行会", "=茶室", "=演训", "=商亭", "=征集", "=工作间",
          "=办公室", "=博览厅", "=派遣公司", "=设置", "=执行", "=物资库", "=装备养成", "=运营活动", "=品茗") != null) {
        home = r.first(Runner.TOP,"@zhuye","@zhuye1","@zhuye2","@readEventBack");
      }
      if(home==null)home=FavorBook.returnButton(r);
      if(home==null&&r.exact("物资库",title)!=null){
        WeeklyActions actions=new WeeklyActions(r);
        if(actions.exact("强化",907,574,45,24)!=null&&actions.text("副属性"))
          home=r.v.middle.at(1190,360);
      }
      if(home==null){
        SeasonSight sight=new SeasonSight(r.v);
        String name=sight.title();
        if(!name.isEmpty()&&!sight.dialog()&&sight.wallet()!=null&&
            (sight.cards().size()>=2||sight.until()>0&&EventLayout.overview(r.v.analyze().event()))){
          home=r.pageBack();r.progress("从"+name+"返回，准备进入研学");
        }
      }
      if (home != null) {
        r.navigate(home);
        loadingUntil = now() + 2000;
        return;
      }
    }
    r.progress("等待研学画面就绪 · 最后确认：" + entryStage);
  }
}
