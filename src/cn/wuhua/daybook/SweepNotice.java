package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class SweepNotice {
  final Point cancel, proceed;
  final boolean affinityFull, purchase, shortage,awakening;

  private SweepNotice(Point cancel, Point proceed, String message) {
    this.cancel = cancel;
    this.proceed = proceed;
    affinityFull = affinityMessage(message);
    awakening=awakeningMessage(message);
    shortage = message.contains("活力不足") || message.contains("体力不足");
    purchase = shortage || message.contains("购买") || message.contains("补充活力") || message.contains("补充体力");
  }

  static boolean awakeningMessage(String raw){
    return raw.replace('煥','焕').replaceAll("[\\s。？?！!，,.、]","")
        .equals("是否进行焕彰焕彰后将解锁器者心念共鸣");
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
    float sx = r.v.fittedMatches.contains("sweepNoticeYes") ? r.v.unitX() : 1f;
    float sy = r.v.fittedMatches.contains("sweepNoticeYes") ? r.v.unitY() : 1f;
    if (no == null || Math.abs(no.y - yes.y) > 10 || yes.x - no.x < 238*sx || yes.x - no.x > 287*sx)
      return null;
    Rect message = new Rect(no.x - Math.round(83*sx), yes.y - Math.round(158*sy),
        yes.x + Math.round(83*sx), yes.y - Math.round(72*sy));
    List<Ocr.Word> words = new ArrayList<>(r.v.words(message));
    words.sort(Comparator.comparingInt(w -> w.box.left));
    StringBuilder line = new StringBuilder();
    for (Ocr.Word word : words) line.append(word.text);
    return new SweepNotice(no, yes, line.toString());
  }

  static Point cancelForHome(Runner r) throws Exception {
    SweepNotice top = read(r);
    if (top != null) return top.affinityFull || top.purchase || top.awakening ? top.cancel : null;
    if (!r.has("sweepDialog")) return null;
    Point cancel = r.tpl("sweepPreviewNo");
    SweepPreview preview = cancel == null ? null : SweepPreview.locate(r);
    return preview != null && r.number(preview.counter) > 0 ? cancel : null;
  }
}
