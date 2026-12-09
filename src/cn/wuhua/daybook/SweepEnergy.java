package cn.wuhua.daybook;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;

final class SweepEnergy {
  static final class Skip extends Exception {
    Skip(String reason) {
      super(reason);
    }
  }

  private static final Rect COST = new Rect(1114, 648, 1153, 669);
  private final Runner r;
  private final int selectedCost;
  private int lastBalance = -1, lastCost = -1, attempts;
  private boolean lastDisabled;

  SweepEnergy(Runner r, int selectedCost) {
    this.r = r;
    this.selectedCost = selectedCost;
  }

  private static Skip insufficient(int balance, int cost) {
    return new Skip("当前体力 " + balance + "，单次需要 " + cost);
  }

  static Point shortagePrompt(Runner r) throws Exception {
    return r.first(Runner.MODAL, "购买活力", "活力不足", "补充活力", "体力不足", "补充体力", "购买体力");
  }

  int balance(boolean home) throws Exception {
    Point icon = r.tpl(home ? "homeEnergyIcon" : "prepEnergyIcon");
    if (icon == null) return -1;
    Rect digits =
        home
            ? new Rect(icon.x + 14, icon.y - 23, icon.x + 84, icon.y + 10)
            : new Rect(icon.x + 16, icon.y - 12, icon.x + 80, icon.y + 14);
    return readDigits(digits, false);
  }

  private int readDigits(Rect area, boolean cost) throws Exception {
    // Isolate the number from its icon, refill button and (at home) the capacity below it.
    // Unaffordable costs use dark red type on black. Restore contrast before OCR.
    int w = area.width(), h = area.height();
    int[] text = new int[w * h];
    Rect ink = new Rect();
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        int p = r.v.pixels[(area.top + y) * 1280 + area.left + x];
        int red = Color.red(p), green = Color.green(p), blue = Color.blue(p);
        int bright = Math.min(red, Math.min(green, blue));
        boolean redInk = cost && red - green > 66 && blue > green + 4 && red - blue > 53;
        boolean whiteInk = bright > 133 && Math.max(red, Math.max(green, blue)) - bright < 43;
        text[y * w + x] = whiteInk || redInk ? Color.BLACK : Color.WHITE;
        if (whiteInk || redInk) ink.union(x, y, x + 1, y + 1);
      }
    }
    if (ink.height() < 6 || ink.width() < 2) return -1;
    Bitmap line = Bitmap.createBitmap(ink.width() + 8, ink.height() + 8, Bitmap.Config.ARGB_8888);
    line.eraseColor(Color.WHITE);
    line.setPixels(text, ink.top * w + ink.left, w, 4, 4, ink.width(), ink.height());
    try {
      String s = r.v.ocr.line(line, .65f).trim().replace('−', '-').replace('－', '-');
      if (cost && s.startsWith("-")) s = s.substring(1);
      return s.matches("[0-9]{1,5}") ? Integer.parseInt(s) : -1;
    } finally {
      line.recycle();
    }
  }

  void checkHome() throws Exception {
    if (selectedCost <= 0 || !r.homeScreen()) return;
    int before = balance(true);
    if (before < 0 || before >= selectedCost) return;
    r.watch();
    if (r.homeScreen() && balance(true) == before) throw insufficient(before, selectedCost);
  }

  private boolean grayButton() {
    for (int x : new int[] {992, 1073}) {
      for (int y : new int[] {642, 666}) {
        int pixel = r.v.pixels[y * 1280 + x];
        int red = Color.red(pixel), green = Color.green(pixel);
        if (red < 56
            || red > 102
            || green - red < 5
            || green - red > 28
            || Math.abs(green - Color.blue(pixel)) > 8) return false;
      }
    }
    return true;
  }

  void interrupted() {
    lastBalance = lastCost = -1;
    attempts = 0;
  }

  boolean ready() throws Exception {
    int current = balance(false);
    int cost = readDigits(COST, true);
    // Thin white digits on enabled buttons can lose strokes during contrast conversion.
    if (cost < 0 && r.number(COST) == selectedCost) cost = selectedCost;
    boolean disabled = grayButton();
    boolean stable =
        current >= 0
            && cost >= 0
            && current == lastBalance
            && cost == lastCost
            && disabled == lastDisabled;
    lastBalance = current;
    lastCost = cost;
    lastDisabled = disabled;
    if (!stable) {
      if (++attempts >= 5) throw new Exception("战前体力余额或单次消耗未读清，已停止刷取");
      return false;
    }
    attempts = 0;
    if (current < cost) throw insufficient(current, cost);
    if (cost != selectedCost) throw new Exception("战前单次消耗 " + cost + " 与所选关卡资料不一致");
    if (disabled) throw new Skip("当前关卡的速通按钮不可用");
    return true;
  }

  int runLimit(int requested) {
    int affordable = lastCost == 0 ? Integer.MAX_VALUE : lastBalance / lastCost;
    return requested == 0 ? affordable : Math.min(requested, affordable);
  }
}
