package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;

final class SignCalendar {
  private static final Rect CLAIM = new Rect(780, 290, 1078, 425);

  // Only the selected reward has gold corner brackets. Earlier days retain their checkmarks.
  static int markedSlot(Vision v) throws Exception {
    int selected = 0;
    for (int i = 0; i < 31; i++) {
      int x = 102 + i % 7 * 79, y = 174 + i / 7 * 80;
      Point corner = v.match("signFocusCorner", new Rect(x - 6, y - 6, x + 28, y + 30));
      if (corner == null) continue;
      if (selected != 0) return 0;
      Rect tile = new Rect(corner.x - 8, corner.y - 3, corner.x + 55, corner.y + 59);
      if (v.match("signTick", tile) == null) return 0;
      selected = i + 1;
    }
    return selected;
  }

  static Point claimButton(Runner r) throws Exception {
    Point button = r.first(CLAIM, "@signClaim", "=签到");
    if (button == null || !CLAIM.contains(button.x, button.y)) return null;
    int green = 0;
    for (int y = button.y - 10; y <= button.y + 15; y += 5)
      for (int x = button.x - 55; x <= button.x + 55; x += 5) {
        int rgb = r.v.pixels[y * 1280 + x];
        if (Color.green(rgb) > Color.red(rgb) + 18 && Color.blue(rgb) > Color.red(rgb) + 8) green++;
      }
    return green >= 18 ? button : null;
  }

  static int completedMark(Runner r) throws Exception {
    int mark = markedSlot(r.v);
    return mark == 0 && r.exact("已签到", CLAIM) != null ? -1 : mark;
  }

  static boolean alreadyClaimed(Runner r) throws Exception {
    if (claimButton(r) != null) return false;
    int mark = completedMark(r);
    if (mark == 0) return false;
    r.watch();
    return r.signPanel() && claimButton(r) == null && completedMark(r) == mark;
  }

  static void reopen(Runner r) throws Exception {
    r.home(true);
    if (r.signPanel()) return;
    r.openPage("收藏家履历", () -> r.homeScreen() ? r.profileEntry() : null,
        () -> TaskRewards.profileExit(r));
    r.openPage("月签到", () -> TaskRewards.profileExit(r) == null ? null :
        r.first(new Rect(556, 101, 679, 222), "@profileMonthSign", "月签到"),
        () -> r.successReward() || r.signPanel() ? new Point() : null);
  }

  static String run(Runner r) throws Exception {
    r.home(true);
    boolean sawCalendar = r.signPanel();
    boolean submitted = false, confirmed = false, receipt = false;
    int previousMark = 0, homeFrames = 0;
    int closeAttempts=0, exitAttempts=0;
    long nextClaim=0, nextClose=0, nextExit=0, deadline=r.elapsed()+45000;
    Point previousExit=null;
    long exitEpoch=-1;
    while (true) {
      r.watch();
      long now=r.elapsed();
      if(now>=deadline)throw new Exception(confirmed
          ? "签到已确认，未能返回主页" : "签到页面或领取结果未确认");
      if (r.successReward() || (submitted && r.rewardVisible())) {
        r.dismissReward();
        if (submitted) {
          confirmed = true;
          receipt = true;
        }
        previousExit=null;
        previousMark=homeFrames=0;
        continue;
      }
      if (!r.signPanel()) {
        previousMark=0;
        // A calendar reopened during account verification closes to the
        // collector profile. A startup calendar usually closes to home.
        Point exit=sawCalendar ? TaskRewards.profileExit(r) : null;
        if (exit!=null) {
          homeFrames=0;
          if (!confirmed) {
            r.progress("已回到收藏家履历，等待签到结果");
            continue;
          }
          boolean stable=previousExit!=null && exitEpoch==r.svc.focusEpoch
              && Math.abs(exit.x-previousExit.x)<=6 && Math.abs(exit.y-previousExit.y)<=6;
          previousExit=exit;
          exitEpoch=r.svc.focusEpoch;
          if (!stable || now<nextExit) continue;
          if (exitAttempts>=3)throw new Exception("签到已确认，未能离开收藏家履历");
          r.progress("签到已确认，从收藏家履历返回主页");
          r.navigate(exit);
          r.log("每日签到 · 从收藏家履历返回主页，第 "+(++exitAttempts)+" 次");
          previousExit=null;
          nextExit=r.elapsed()+1800;
          continue;
        }
        previousExit=null;
        homeFrames=r.homeScreen()?homeFrames+1:0;
        if(homeFrames<2)continue;
        if(!sawCalendar)return "待核对 · 主页未出现签到日历";
        if(!confirmed)throw new Exception("签到后已返回主页，未看到领取结果或当日勾选");
        if(receipt)return "已领取签到奖励";
        return submitted?"今日签到已确认":"今日已签到";
      }

      previousExit=null;
      sawCalendar=true;
      homeFrames=0;
      if (!confirmed) {
        Point claim = claimButton(r);
        if (claim != null) {
          previousMark = 0;
          if (!submitted && now >= nextClaim) {
            r.submit(claim);
            submitted = true;
            nextClaim = now + 3500;
            r.progress("等待签到奖励或当日勾选");
          }
          continue;
        }
        int mark = completedMark(r);
        confirmed = mark != 0 && mark == previousMark;
        previousMark = mark;
        if (!confirmed) continue;
        deadline=r.elapsed()+30000;
        r.log(mark > 0 ? "签到日历 · 已确认第 " + mark + " 格勾选" : "签到日历 · 已确认已签到");
      }
      if (now >= nextClose) {
        if(closeAttempts>=4)throw new Exception("签到已确认，日历未关闭");
        r.progress("签到已确认，关闭日历");
        r.navigate(r.tpl("signX"));
        closeAttempts++;
        nextClose=r.elapsed()+1400;
      }
    }
  }
}
