package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;

final class GuildAttendance {
  private static final Rect TITLE = new Rect(0, 0, 167, 75);
  private static final Rect PANEL_TITLE = new Rect(967, 586, 1170, 652);
  private static final Rect STATUS = new Rect(700, 454, 1268, 713);
  private static final Rect FIRST_MARK = new Rect(998, 630, 1076, 695);
  private static final Rect SECOND_MARK = new Rect(1065, 630, 1140, 695);

  private static Point guildTitle(Runner r) throws Exception {
    return r.first(TITLE, "@guildScreen", "@hanghui_fanhui", "=行会");
  }

  private static Point panel(Runner r) throws Exception {
    return r.first(PANEL_TITLE, "@guildStamp", "行会点卯", "=点卯");
  }

  // Test the outlined check itself in each slot. Both reward icons remain on screen after collection.
  private static int checkedSlots(Runner r) throws Exception {
    int checked = r.v.matchLayout("guildRewardTick", FIRST_MARK) != null ? 1 : 0;
    if (r.v.matchLayout("guildRewardTick", SECOND_MARK) != null) checked++;
    return checked;
  }

  // A title drawn above an empty panel is common during loading. Require both tiles to
  // stand out against the plain panel before interpreting the absence of check marks.
  private static boolean tileVisible(Runner r, int x) {
    int[] pixels = r.v.pixels;
    int foreground = 0;
    for (int y = 650; y <= 678; y += 7) {
      int background = pixels[y * 1280 + 1164];
      for (int dx = -14; dx <= 14; dx += 7) {
        int c = pixels[y * 1280 + x + dx];
        int difference = Math.abs(Color.red(c) - Color.red(background))
            + Math.abs(Color.green(c) - Color.green(background))
            + Math.abs(Color.blue(c) - Color.blue(background));
        if (difference >= 115) foreground++;
      }
    }
    return foreground >= 13;
  }

  static String collect(Runner r) throws Exception {
    r.openPage("行会点卯",
        () -> r.homeScreen() ? r.first(Runner.BOTTOM, "@homeGuild", "@hanghui_main", "=行会") : null,
        () -> guildTitle(r) != null || r.has("guildPointLoot") ? new Point() : null);
    r.progress("核对行会点卯的两份奖励");
    boolean submitted = false;
    long readySince = -1;
    String claim = "点卯奖励已领取";
    while (true) {
      if (r.rewardVisible() && (submitted || r.has("guildPointLoot") || guildTitle(r) != null)) {
        r.dismissReward();
        return claim;
      }
      if (guildTitle(r) != null) {
        Point button = panel(r);
        int checked = button == null ? 0 : checkedSlots(r);
        if (checked == 2 || r.first(STATUS, "已点卯", "已签到") != null)
          return submitted ? claim : "跳过 · 今日已点卯";
        if (!submitted && button != null && checked == 0 && tileVisible(r, 1040) && tileVisible(r, 1103)) {
          long now = r.elapsed();
          if (readySince < 0) readySince = now;
          else if (now - readySince >= 900) {
            r.submit(button);
            submitted = true;
            r.progress("等待点卯双勾或奖励弹窗");
          }
        } else readySince = -1;
      } else readySince = -1;
      r.watch();
    }
  }

  static void leave(Runner r) throws Exception {
    r.openPage("退出行会并返回主页", () -> {
      if (r.rewardVisible()) { r.dismissReward(); return null; }
      Point title = guildTitle(r);
      if (title == null) return null;
      // Tap the arrow rather than the text in the title strip.
      return new Point(54, 32);
    }, () -> r.homeScreen() && guildTitle(r) == null ? new Point() : null);
  }
}
