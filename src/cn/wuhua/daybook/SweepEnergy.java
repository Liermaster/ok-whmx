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
    String name = home ? "homeEnergyIcon" : "prepEnergyIcon";
    Point icon = r.tpl(name);
    if (icon == null) return -1;
    Rect digits =
        home
            ? area(name, icon, 14, -23, 84, 10)
            : area(name, icon, 16, -12, 80, 14);
    return readDigits(digits, false);
  }

  private Rect area(String name, Point icon, int l, int t, int rr, int b) {
    boolean fitted = r.v.fittedMatches.contains(name) || r.v.matches.get(name) == null;
    float sx = fitted ? r.v.unitX() : 1f, sy = fitted ? r.v.unitY() : 1f;
    return new Rect(icon.x + Math.round(l*sx), icon.y + Math.round(t*sy),
        icon.x + Math.round(rr*sx), icon.y + Math.round(b*sy));
  }

  Point costIcon() throws Exception {
    Point chip = r.tpl("stageCostIcon");
    if (chip != null) return chip;
    // Some stages tint the energy icon. The adjacent Start label shares its button.
    Point start = r.exact("开始", new Rect(977, 537, 1278, 719));
    return start == null ? null : new Point(start.x - Math.round(108*r.v.unitX()),
        start.y + Math.round(5*r.v.unitY()));
  }

  int stageCost(Point chip) throws Exception {
    if (chip == null) return -1;
    Rect digits = area("stageCostIcon", chip, 12, -11, 51, 11);
    if (!Vision.ALL.contains(digits)) return -1;
    int parsed = readDigits(digits, true);
    // Low-contrast red 25 can lose its last digit in OCR. Verify both printed
    // digits in the actual cost chip, independently of the configured price.
    if ((parsed < 0 || parsed == 2) && r.v.match("sweepCost25", digits) != null) return 25;
    if (parsed >= 0) return parsed;
    Bitmap line = Bitmap.createBitmap(r.v.image, digits.left, digits.top, digits.width(), digits.height());
    try {
      String text = r.v.ocr.line(line).trim().replaceFirst("^[-−－]\\s*", "");
      return text.matches("[0-9]{1,3}") ? Integer.parseInt(text) : -1;
    } finally {
      line.recycle();
    }
  }

  private int readDigits(Rect area, boolean cost) throws Exception {
    // Isolate the number from its icon, refill button and (at home) the capacity below it.
    // Unaffordable costs use dark red type on black. Restore contrast before OCR.
    if (area.isEmpty() || !Vision.ALL.contains(area)) return -1;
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

  private boolean grayButton(Point chip) {
    if (chip == null) return false;
    Rect corners = area("stageCostIcon", chip, -110, -17, -29, 7);
    if (!Vision.ALL.contains(corners.left, corners.top) || !Vision.ALL.contains(corners.right, corners.bottom))
      return false;
    for (int x : new int[] {corners.left, corners.right}) {
      for (int y : new int[] {corners.top, corners.bottom}) {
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
    Point chip = costIcon();
    int cost = stageCost(chip);
    boolean disabled = grayButton(chip);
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
      if (++attempts >= 6) {
        String missing = current < 0 && cost < 0 ? "体力余额和单次消耗"
            : current < 0 ? "右上角体力余额" : cost < 0 ? "开始按钮旁的单次消耗" : "连续两次体力读数";
        throw new Exception(missing + "未能确认，未提交速通");
      }
      return false;
    }
    attempts = 0;
    if (current < cost) throw insufficient(current, cost);
    if (cost != selectedCost) throw new Exception("战前单次消耗 " + cost + " 与所选关卡资料不一致");
    if (disabled) throw new Skip("当前关卡的速通按钮不可用");
    return true;
  }

  // The navigation loop may observe a dimmed preparation behind the
  // preview. Keep the stable pre-tap values separate from that scratch state.
  SweepEnergy verifiedCopy(){
    if(lastBalance<0||lastCost!=selectedCost||lastDisabled)throw new IllegalStateException("未确认战前体力");
    SweepEnergy result=new SweepEnergy(r,selectedCost);
    result.lastBalance=lastBalance;
    result.lastCost=lastCost;
    return result;
  }

  int cost(){return lastCost;}
  int balance(){return lastBalance;}

  boolean agrees(int before,int after,int count){
    return before>=0 && after>=0 && count>0 && lastCost>=0 && before==lastBalance
        && before-after==(long)lastCost*count;
  }

  int runLimit(int requested) {
    int affordable = lastCost == 0 ? Integer.MAX_VALUE : lastBalance / lastCost;
    return requested == 0 ? affordable : Math.min(requested, affordable);
  }
}
