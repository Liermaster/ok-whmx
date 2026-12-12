package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.Arrays;
import java.util.List;

final class TaskRewards {
  private static final Rect HEADING = new Rect(0, 0, 256, 74);
  private static final Rect DAILY = new Rect(4, 102, 286, 292);
  private static final Rect WEEKLY = new Rect(4, 274, 286, 493);
  private static final Rect HOME_TASK = new Rect(1114, 620, 1278, 716);
  private static final Rect BAR = new Rect(306, 633, 1278, 718);
  private static final Rect COMPLETION_CAPTION = new Rect(575, 350, 1008, 431);
  private static final Rect HOME_ICON = new Rect(201, 3, 308, 66);
  private static final List<String> TITLES = Arrays.asList("任务日常", "任务周常");
  private final Runner r;
  private final boolean weekly;
  private final String tab;

  TaskRewards(Runner runner, boolean weekly) {
    this.r = runner;
    this.weekly = weekly;
    tab = weekly ? "周常" : "日常";
  }

  private static Point tabButton(Runner r, boolean weekly) throws Exception {
    Rect area = weekly ? WEEKLY : DAILY;
    Point point = r.tpl(weekly ? "weekTab" : "tasksDaily");
    if (point == null && weekly) point = r.v.match("zhouchangrenwu", area);
    return point != null ? point : r.txt(weekly ? "周常任务" : "日常任务", area);
  }

  private static Point title(Runner r, String tab) throws Exception {
    Point point = r.menu(HEADING, "任务" + tab, TITLES);
    return point != null ? point : r.exact(tab, HEADING);
  }

  // Both tab buttons can be visible while the title identifies the active list.
  private static int graphicTab(Runner r) throws Exception {
    if (!r.has("taskTitlePrefix")) return -1;
    if (r.has("taskWeekChar")) return 1;
    return r.has("taskDayChar") ? 0 : -1;
  }

  static boolean onPage(Runner r) throws Exception {
    if (graphicTab(r) >= 0) return true;
    Point daily = tabButton(r, false), weekly = tabButton(r, true);
    return (daily != null && weekly != null)
        || ((daily != null || weekly != null) && (title(r, "日常") != null || title(r, "周常") != null));
  }

  static Point profileExit(Runner r) throws Exception {
    Point home = r.tpl("profileHome");
    if (home != null && r.has("profileUserCenter")) return home;
    if (r.exact("设置", HEADING) == null || r.first(new Rect(5, 96, 192, 355),
        "收藏家履历", "器者援助", "系统设置") == null) return null;
    return home != null ? home : r.first(Runner.TOP, "@stockHome", "@zhuye", "@readEventBack");
  }

  private Point entry() throws Exception {
    Point exit = profileExit(r);
    if (exit != null) {
      r.progress("从收藏家履历返回，再打开任务");
      return exit;
    }
    if (!r.homeScreen()) return null;
    Point button = r.first(HOME_TASK, "@homeTaskLabel", "@homeTasks", "=任务");
    return button != null ? button : r.v.matchLayout("renwu", HOME_TASK);
  }

  private Point active() throws Exception {
    int page = graphicTab(r);
    if (page >= 0) return page == (weekly ? 1 : 0) ? new Point() : null;
    return onPage(r) ? title(r, tab) : null;
  }

  static boolean isRewardTask(String id) {
    return "daily".equals(id) || "weekly".equals(id);
  }

  // Match the central completion stamp. Individual milestone cards can say 已领取
  // while other rewards on this same tab are still available.
  private Point completed() throws Exception {
    Point stamp = r.tpl("tasksAllClaimed");
    if (stamp != null) return stamp;
    return r.first(COMPLETION_CAPTION, "所有奖励已领取", "全部奖励已领取", "~所有奖励已领取");
  }

  static void leave(Runner r) throws Exception {
    r.openPage("退出任务页并返回主页", () -> {
      if (r.rewardVisible()) { r.dismissReward(); return null; }
      if (!onPage(r)) return profileExit(r);
      for (String icon : Arrays.asList("profileHome", "stockHome", "zhuye", "zhuye1", "zhuye2")) {
        Point home = r.v.match(icon, HOME_ICON);
        if (home != null) return home;
      }
      return r.tpl("readEventBack");
    }, () -> r.homeScreen() && !onPage(r) ? new Point() : null);
  }

  private static final Rect ROW_BUTTONS = new Rect(1085, 256, 1258, 717);
  private static final Rect ARROWS = new Rect(1180, 258, 1251, 718);

  private static boolean teal(int color) {
    int red=color>>16&255;
    return (color>>8&255)>red+13 && (color&255)>red+6;
  }

  private boolean green(Point p) {
    if (p == null) return false;
    int lit = 0;
    for (int y=Math.max(0,p.y-10); y<=Math.min(719,p.y+10); y+=2)
      for (int x=Math.max(0,p.x-29); x<=Math.min(1279,p.x+29); x+=2) {
        if (teal(r.v.pixels[y*1280+x])) lit++;
      }
    return lit>=55;
  }

  // A partly rendered claim row must not count as empty just because other
  // rows already show their unfinished progress arrows.
  private boolean hasClaimBand() {
    int consecutive=0;
    for (int y=266; y<718; y+=4) {
      int lit=0;
      for (int x=1100; x<1235; x+=4) if (teal(r.v.pixels[y*1280+x])) lit++;
      consecutive=lit>=22 ? consecutive+1 : 0;
      if (consecutive>=3) return true;
    }
    return false;
  }

  // An inactive milestone has either a question mark or a claimed stamp.
  // Inspect each visible card before dismissing a list of unfinished tasks.
  private boolean noRewards() throws Exception {
    if (r.v.matchLayout("taskProgressArrow", ARROWS) == null) return false;
    for (int left : new int[]{326,571,817,1062}) {
      Rect header = new Rect(left,70,Math.min(1260,left+223),166);
      if (r.v.match("taskLockedQuestion",header)==null
          && r.v.match("taskLockedSmall",header)==null
          && r.v.match("taskCardClaimed",header)==null) return false;
    }
    return true;
  }

  private Point otherTab() throws Exception {
    if (graphicTab(r) >= 0) {
      Rect target=weekly ? WEEKLY : DAILY;
      return new Point(target.centerX(),target.centerY());
    }
    return onPage(r) ? tabButton(r,weekly) : entry();
  }

  boolean selected() throws Exception {return active()!=null;}
  void openList() throws Exception {
    r.home(false,true);
    r.openPage("任务",this::entry,()->onPage(r)?new Point():null);
    r.openPage(tab+"任务",this::otherTab,this::active);
  }

  String collect() throws Exception {
    boolean submitted=false, bulk=false, receivedRow=false;
    int clear=0, unclear=0;
    while (true) {
      r.watch();
      if (r.rewardVisible()) {
        r.dismissReward();
        if (submitted && bulk) return "奖励已领取";
        if (submitted) receivedRow=true;
        submitted=false;
        clear=unclear=0;
        continue;
      }
      if (active() == null) {
        clear=0;
        if (submitted) {
          if (++unclear>=12) throw new Exception(tab+"领取已提交，未确认结算");
          r.sleep(200);
        } else if (!onPage(r)) {
          r.openPage("任务", this::entry, () -> onPage(r) ? new Point() : null);
        } else {
          r.openPage(tab+"任务", this::otherTab, this::active);
        }
        continue;
      }
      if (completed() != null) return receivedRow ? "奖励已领取" : "跳过 · 所有奖励已领取";
      if (r.first(BAR,"全部已领取","无可领取","暂无可领","没有可领取")!=null)
        return receivedRow ? "奖励已领取" : "跳过 · 当前没有可领取奖励";

      Point button=r.v.matchLayout("quanbulingqu",BAR);
      if (button==null) button=r.exact("全部领取",BAR);
      boolean all=green(button);
      boolean rowBand=!all && hasClaimBand();
      if (!all) {
        button=r.v.matchLayout("taskRowClaim",ROW_BUTTONS);
        if (button==null && rowBand) button=r.exact("领取",ROW_BUTTONS);
      }
      if (green(button)) {
        clear=0;
        if (!submitted) {
          r.submit(button);
          submitted=true;
          bulk=all;
          unclear=0;
          r.progress("等待"+tab+"奖励结算");
        }
      } else if (!rowBand && noRewards()) {
        if (++clear>=3) return receivedRow ? "奖励已领取" : "跳过 · "+tab+"当前没有可领取奖励";
      } else clear=0;

      if (++unclear>=14) throw new Exception(submitted
          ? tab+"领取已提交，未确认结算" : "未能确认"+tab+"任务的奖励状态");
      r.sleep(250);
    }
  }
}
