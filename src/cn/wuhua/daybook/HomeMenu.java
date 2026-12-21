package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

/** The skins share a layout. Locate it using controls from two separate rows. */
final class HomeMenu {
  private static final String[] SKINS = {"Star", "Default", "GoldCup", "Shu", "Lantern", "Jade"};

  static boolean preview(Vision v) throws Exception {
    return v.match("skinPreviewTitle", null) != null && v.match("skinPreviewSave", null) != null;
  }

  static Point field(Vision v) throws Exception {
    Layout layout = layout(v);
    return layout.field;
  }

  static final class Layout {
    final Point field, task;
    final float x, y;

    Layout(Point field, Point task, float x, float y) {
      this.field = field;
      this.task = task;
      this.x = x;
      this.y = y;
    }
  }

  private static Layout layout(Vision v) throws Exception {
    if (v.homeMenu != null) return v.homeMenu;
    for (String skin : SKINS) {
      String key = "skin" + skin + "Field";
      Point field = v.match(key, null);
      if (field == null && v.unitX() > .70f) continue;
      String footerKey = "skin" + skin + "Task";
      Point task = v.match(footerKey, null);
      if (task == null) continue;
      boolean fit = v.fittedMatches.contains(key);
      if (field == null && v.fittedMatches.contains(footerKey)) {
        // At very wide ratios a one-pixel phase change removes thin strokes.
        // Accept a weaker label only in the small box predicted by its footer.
        int cx = task.x - Math.round(193 * v.unitX()), cy = task.y - 382;
        int half = Math.round(52 * v.unitX()) + 7;
        field = v.pairedLabel(key, new Rect(cx-half,cy-27,cx+half,cy+27));
        fit = true;
      }
      if (field == null) continue;
      float x = fit ? v.unitX() : 1f;
      float y = fit ? v.unitY() : 1f;
      if (Math.abs(task.x - field.x - 193 * x) > 7) continue;
      float gap = task.y - field.y - 382 * y;
      // On taller screens the footer may follow the bottom edge independently.
      if (gap >= -7 && gap <= 7 + 720 * (1 - y) && !preview(v)) {
        if(fit)v.observeInset(1280-field.x-Math.round(284*x));
        return v.homeMenu = new Layout(field, task, x, y);
      }
    }
    return v.homeMenu = new Layout(null, null, 1, 1);
  }

  static Point button(Vision v, String name) throws Exception {
    int dx, dy;
    switch (name) {
      case "homeField": dx = 0; dy = 0; break;
      case "readHomeRoster": dx = 24; dy = -145; break;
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
    Layout layout = layout(v);
    if (layout.field == null) return null;
    if (dy == 382)
      return new Point(layout.task.x + Math.round((dx - 193) * layout.x), layout.task.y);
    return new Point(layout.field.x + Math.round(dx * layout.x),
        layout.field.y + Math.round(dy * layout.y));
  }
}
