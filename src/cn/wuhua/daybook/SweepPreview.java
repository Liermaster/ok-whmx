package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

/** The count stays between the minus and plus buttons as the dialog changes size. */
final class SweepPreview {
  final Point minus, plus;
  final Rect counter, maximum, confirm;

  private SweepPreview(Point minus, Point plus, float sy) {
    this.minus = minus;
    this.plus = plus;
    int gap = plus.x - minus.x, x = (plus.x + minus.x) / 2, y = (plus.y + minus.y) / 2;
    int h = Math.round(22 * sy);
    counter = new Rect(x - gap/6, y - h, x + gap/6, y + h);
    maximum = new Rect(plus.x + gap/10, y - h - 5, plus.x + gap/3, y + h + 5);
    confirm = new Rect(x, y + Math.round(49*sy), plus.x + gap/3, y + Math.round(115*sy));
  }

  static SweepPreview locate(Runner r) throws Exception {
    Rect row = new Rect(390, 248, 1000, 436);
    Point minus = r.v.match("sutong_minus", row);
    if (minus == null) return null;
    int minGap = Math.round(230*r.v.unitX());
    Rect right = new Rect(minus.x + minGap - 24, minus.y - 36, minus.x + 310, minus.y + 36);
    Point plus = r.v.match("sutong_plus", right);
    if (plus == null || Math.abs(plus.y-minus.y) > 7 || plus.x-minus.x < minGap) return null;
    return new SweepPreview(minus, plus, r.v.unitY());
  }
}
