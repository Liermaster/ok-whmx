package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RecruitPicker {
  private static final Rect TITLE = new Rect(540, 228, 740, 273);
  private static final Rect COUNT = new Rect(622, 334, 661, 363);
  private static final Rect QUEUE = new Rect(548, 273, 729, 309);
  private static final Pattern USED = Pattern.compile("([0-4])[/／]4");
  private final Runner r;

  RecruitPicker(Runner runner) { r = runner; }

  static boolean open(Runner r) throws Exception {
    return r.has("recruitCount") || r.txt("请选择征集次数", TITLE) != null;
  }

  static boolean cancelIfOpen(Runner r) throws Exception {
    Point cancel = r.tpl("recruitCountCancel");
    if (cancel == null || !open(r)) return false;
    for (int attempt = 0; attempt < 3; attempt++) {
      if (cancel != null) r.navigate(cancel);
      r.sleep(450);
      r.watch();
      if (!open(r)) return true;
      cancel = r.tpl("recruitCountCancel");
    }
    throw new Exception("征集次数弹窗未关闭");
  }

  int tickets() throws Exception {
    Point icon = r.tpl("recruitTicketLit");
    if (icon == null) icon = r.tpl("recruitTicket");
    if (icon == null) return -1;
    if (r.has("recruitNoTickets")) return 0;
    return r.number(r.v.anchored(new Rect(icon.x+22,icon.y-16,icon.x+100,icon.y+17),icon.x,icon.y));
  }

  int freeSlots() throws Exception {
    StringBuilder text = new StringBuilder();
    for (Ocr.Word word : r.v.words(r.v.anchored(QUEUE,640,360))) text.append(word.text);
    Matcher m = USED.matcher(text.toString().replaceAll("\\s", ""));
    return m.find() ? 4 - Integer.parseInt(m.group(1)) : -1;
  }

  String finish(int free, int balance) throws Exception {
    int requested = r.p.optInt("summons", 1);
    int previous = -1, stable = 0, adjusted = -1, tries = 0;
    long began = r.elapsed(), nextTap = 0;
    r.progress("核对可用队列和征集次数");
    for (int frame = 0; frame < 60 && r.elapsed() - began < 25000; frame++) {
      r.watch();
      if (!open(r)) {
        stable = 0;
        if (r.first(Runner.MODAL, "征集信不足", "队列已满") != null) return "跳过 · 队列已满或征集信不足";
        continue;
      }
      if (free < 0) free = freeSlots();
      if (free < 0) continue;
      if (balance < 0) balance = tickets();
      int target = Math.min(free, requested <= 0 ? 4 : requested);
      if (balance >= 0) target = Math.min(target, balance);
      if (target == 0) {
        cancelIfOpen(r);
        return "跳过 · 没有可用队列或征集信不足";
      }
      int count = r.number(r.v.anchored(COUNT,640,360));
      if (count < 1 || count > 4) { stable = 0; continue; }
      stable = count == previous ? stable + 1 : 1;
      previous = count;
      long now = r.elapsed();
      if (stable < 2 || now < nextTap) continue;
      // The game also caps the selector when the ticket balance is hidden by an overlay.
      boolean capped = balance < 0 && count < target && adjusted == count && tries >= 2;
      if (count == target || capped) {
        Point ok = SweepResult.enabledRed(r, r.v.match("countOk", null));
        if (ok == null) ok = SweepResult.enabledRed(r, r.v.matchLayout("duigou", new Rect(699,413,844,469)));
        if (ok == null) continue;
        r.verifiedSubmit(ok,null,r.v.middle.at(641,349),r.v.middle.at(640,291));
        r.progress("已提交 " + count + " 次征集，等候队列更新");
        r.readQueue(free - count);
        return "新增 " + count + " 个征集队列已核对";
      }
      if (adjusted != count) { adjusted = count; tries = 0; }
      if (++tries > 3) break;
      r.checkedNavigate(r.v.middle.at(count < target ? 770 : 514,349));
      nextTap = now + 1000;
      stable = 0;
    }
    throw new Exception("未能核实征集次数或确认按钮，保留本次征集");
  }
}
