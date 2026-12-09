package cn.wuhua.daybook;

import android.graphics.Point;

/** The skins share a layout. Locate it using controls from two separate rows. */
final class HomeMenu {
  private static final String[] SKINS = {"Star", "Default", "GoldCup", "Shu", "Lantern", "Jade"};

  static boolean preview(Vision v) throws Exception {
    return v.match("skinPreviewTitle", null) != null && v.match("skinPreviewSave", null) != null;
  }

  static Point field(Vision v) throws Exception {
    for (String skin : SKINS) {
      Point field = v.match("skin" + skin + "Field", null);
      if (field == null) continue;
      Point task = v.match("skin" + skin + "Task", null);
      if (task != null && Math.abs(task.x - field.x - 193) <= 6
          && Math.abs(task.y - field.y - 382) <= 6 && !preview(v)) return field;
    }
    return null;
  }

  static Point button(Vision v, String name) throws Exception {
    int dx, dy;
    switch (name) {
      case "homeField": dx = 0; dy = 0; break;
      case "homeExec": dx = 179; dy = -128; break;
      case "homeResearch": dx = 179; dy = 77; break;
      case "homeRecruit": dx = 0; dy = 280; break;
      case "homeCompany": dx = 179; dy = 151; break;
      case "homeGift": dx = -62; dy = 382; break;
      case "homeWarehouseLabel": dx = 68; dy = 382; break;
      case "homeTaskLabel":
      case "homeTasks": dx = 198; dy = 382; break;
      default: return null;
    }
    Point anchor = field(v);
    return anchor == null ? null : new Point(anchor.x + dx, anchor.y + dy);
  }
}
