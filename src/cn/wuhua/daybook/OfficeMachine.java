package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

final class OfficeMachine {
  private static final Rect ROOM = new Rect(65, 4, 176, 64);
  private static final Rect KIOSK = new Rect(0, 235, 1280, 345);
  private static final Rect NOTICE = new Rect(484, 249, 1088, 520);
  private static final Rect COUNT = new Rect(849, 548, 1058, 579);
  private static final Rect BUTTON = new Rect(810, 314, 1063, 465);
  private static final String SPENT = "跳过 · 今日易物机次数已用完";
  private final Runner r;
  private final Vision v;

  OfficeMachine(Runner runner) {
    r = runner;
    v = runner.v;
  }

  private Point office() throws Exception {
    return r.first(ROOM, "@officeRoomTitle", "@officeRoomLight", "=办公室");
  }

  private Point kiosk() throws Exception {
    Point face = v.matchLayout("machineKioskFace", KIOSK);
    return face != null ? face : v.matchLayout("resonanceKiosk", KIOSK);
  }

  private Point purchaseBadge(Point face) throws Exception {
    return v.matchLayout("yiwujigoumai",
        new Rect(face.x - 89, face.y - 242, face.x + 78, face.y - 138));
  }

  // The shelf behind the badge must actually be visible. A visitor or a loading
  // frame can hide the gift without using the daily purchase.
  private boolean bareShelf(Point face) throws Exception {
    Rect area = new Rect(face.x - 46, face.y - 231, face.x + 37, face.y - 159);
    return v.match("machineShelfDefault", area) != null || v.match("machineShelfShift", area) != null;
  }

  private boolean exhaustedNotice() throws Exception {
    return r.first(NOTICE, "次数已用尽", "次数已用完", "明日再来") != null;
  }

  private int remaining() throws Exception {
    int count = r.number(COUNT);
    if (count >= 0) return count;
    return r.has("machineRemainingOne") ? 1 : -1;
  }

  private Point coin() throws Exception {
    Point hit = v.matchLayout("dianjitoubi", BUTTON);
    if (hit == null) hit = r.txt("点击投币", BUTTON);
    if (hit == null) return null;
    int lit = 0;
    for (int y = 354; y < 416; y += 3) for (int x = 875; x < 950; x += 3) {
      int z = v.pixels[y * 1280 + x], red = z >> 16 & 255;
      if ((z >> 8 & 255) > red + 28 && (z & 255) > red + 15) lit++;
    }
    return lit >= 30 ? hit : null;
  }

  String run() throws Exception {
    r.watch();
    if (r.machinePanel() == null && office() == null) {
      r.company();
      r.openPage("办公室",
          () -> r.companyOverview() ? v.matchLayout("doorTitle0", new Rect(389, 102, 585, 275)) : null,
          this::office);
    }
    r.progress("检查易物机可购买标记和今日余次");
    int clear = 0, zeroFrames = 0, badgeTaps = 0, lastTap = -8;
    Point previousFace = null;
    boolean submitted = false;
    for (int frame = 0; frame < 28; frame++) {
      r.watch();
      if (submitted && r.rewardVisible()) {
        r.dismissReward();
        return "已投币并结算";
      }
      if (r.machinePanel() != null) {
        clear = 0;
        if (exhaustedNotice()) return SPENT;
        int count = remaining();
        if (count == 0) {
          if (!submitted) return SPENT;
          // The balance can update before the reward animation is visible.
          if (++zeroFrames >= 6) break;
        } else zeroFrames = 0;
        if (!submitted && count > 0) {
          Point button = coin();
          if (button != null) {
            submitted = true;
            r.submit(button);
            r.progress("等待易物机结算");
          }
        }
      } else if (r.has("machineInfoTitle") && r.has("machineInfoConfirm")) {
        clear = 0;
        if (frame - lastTap >= 6) {
          r.navigate(r.tpl("machineInfoConfirm"));
          lastTap = frame;
        }
      } else {
        zeroFrames = 0;
        Point face = office() == null ? null : kiosk();
        Point badge = face == null ? null : purchaseBadge(face);
        if (face != null && badge == null && bareShelf(face)) {
          if (previousFace == null || Math.abs(previousFace.x - face.x) > 7) clear = 0;
          clear++;
          if (!submitted && clear >= 3) return SPENT;
          if (submitted && clear >= 6) break;
        } else {
          clear = 0;
          if (!submitted && badge != null && badgeTaps < 2 && frame - lastTap >= 6) {
            r.navigate(badge);
            lastTap = frame;
            badgeTaps++;
          }
        }
        previousFace = face;
      }
      r.sleep(350);
    }
    throw new Exception(submitted ? "投币已提交，未确认结算" : "未能确认易物机购买标记或今日剩余次数");
  }
}
