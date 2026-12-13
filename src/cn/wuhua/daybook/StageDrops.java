package cn.wuhua.daybook;

import android.view.Gravity;
import android.widget.*;
import java.util.regex.*;

final class StageDrops {
  static final int[] ACCENT = {0xff146148, 0xff835118, 0xff564983};
  static final int[] TINT = {0xffe6f1e9, 0xfffbf0d9, 0xffeeebf6};

  static void render(DashboardUi u, LinearLayout parent, StageCatalog.Stage s, String material) {
    for (int kind = 0; kind < 3; kind++) {
      LinearLayout box = null;
      int items = 0;
      boolean knownAmount = false;
      for (StageCatalog.Drop d : s.drops)
        if (d.kind == kind && !d.amount.isEmpty()) knownAmount = true;
      for (StageCatalog.Drop d : s.drops) {
        if (d.kind != kind) continue;
        if (box == null) {
          box = u.card(parent);
          LinearLayout head = u.row(box);
          u.pad(head, 13, 9);
          head.setBackground(u.shape(TINT[kind], 10, false));
          TextView title = u.text(StageCatalog.LABELS[kind], 15, true);
          title.setTextColor(ACCENT[kind]);
          u.stretch(head, title);
          String caption = kind == 0 ? "每次数量" : kind == 1 ? "命中时数量" : "";
          if (!knownAmount && kind != 2) caption = "数量待核对";
          if (kind == 2) {
            Matcher m = Pattern.compile("累计\\s*(\\d+)\\s*次").matcher(s.note);
            if (m.find()) caption = "累计 " + m.group(1) + " 次";
          }
          if (!caption.isEmpty()) head.addView(u.secondary(caption, 13));
        }
        if (items++ > 0) u.divider(box);
        LinearLayout row = u.row(box);
        u.pad(row, 13, 9);
        row.setMinimumHeight(u.dp(44));
        u.picture(row,d.name,32);
        if (d.name.equals(material)) row.setBackgroundColor(0xfffff5d8);
        LinearLayout labels = new LinearLayout(u);
        boolean stack = u.getResources().getConfiguration().fontScale > 1.25f;
        labels.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = u.text(d.label, 17, d.name.equals(material));
        labels.addView(title);
        if (!d.family.isEmpty()) {
          u.space(labels, stack ? 2 : 8);
          labels.addView(u.secondary(d.family, 13));
        }
        u.stretch(row, labels);
        u.space(row, 8);
        if (!knownAmount) continue;
        TextView count = u.text(d.quantity(), d.amount.isEmpty() ? 13 : 16, !d.amount.isEmpty());
        count.setTextColor(d.amount.isEmpty() ? DashboardUi.muted : DashboardUi.ink);
        count.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.addView(count);
      }
      if (box != null) u.space(parent, 10);
    }
  }
}
