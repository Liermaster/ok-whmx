package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class SweepNotice {
  final Point cancel, proceed;
  final boolean affinityFull, purchase;

  private SweepNotice(Point cancel, Point proceed, String message) {
    this.cancel = cancel;
    this.proceed = proceed;
    affinityFull = affinityMessage(message);
    purchase = message.contains("购买") || message.contains("补充活力") || message.contains("活力不足")
        || message.contains("体力不足") || message.contains("补充体力");
  }

  static boolean affinityMessage(String raw) {
    String text =
        MenuText.clean(raw)
            .replace("?", "")
            .replace('滿', '满')
            .replace("繼續", "继续")
            .replace("好感度", "好感");
    String ending = "好感已满是否继续";
    if (!text.endsWith(ending)) return false;
    String who = text.substring(0, text.length() - ending.length());
    return MenuText.cost(who, "部分器者") <= 1;
  }

  static SweepNotice read(Runner r) throws Exception {
    Point yes = r.tpl("sweepNoticeYes");
    if (yes == null) return null;
    Point no = r.tpl("sweepNoticeNo");
    if (no == null || Math.abs(no.y - yes.y) > 10 || yes.x - no.x < 238 || yes.x - no.x > 287)
      return null;
    Rect message = new Rect(no.x - 83, yes.y - 158, yes.x + 83, yes.y - 72);
    List<Ocr.Word> words = new ArrayList<>(r.v.words(message));
    words.sort(Comparator.comparingInt(w -> w.box.left));
    StringBuilder line = new StringBuilder();
    for (Ocr.Word word : words) line.append(word.text);
    return new SweepNotice(no, yes, line.toString());
  }

  static Point cancelForHome(Runner r) throws Exception {
    SweepNotice top = read(r);
    if (top != null) return top.affinityFull || top.purchase ? top.cancel : null;
    if (!r.has("sweepDialog")) return null;
    Point cancel = r.tpl("sweepPreviewNo");
    return cancel != null && r.number(new Rect(700, 308, 784, 365)) > 0 ? cancel : null;
  }
}
