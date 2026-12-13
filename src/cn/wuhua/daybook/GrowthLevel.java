package cn.wuhua.daybook;

import android.content.res.ColorStateList;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import static cn.wuhua.daybook.DashboardUi.*;

final class GrowthLevel {
  static int parse(String text, int max) {
    try {
      int level = Integer.parseInt(text.trim());
      return level >= 1 && level <= max ? level : 0;
    } catch (NumberFormatException ignored) { return 0; }
  }

  static void show(Main m, int mode) {
    if (m.active() || (mode != 0 && mode != 1)) return;
    String key = "growGoal" + mode;
    int max = mode == 0 ? 120 : 60;
    int initial = Math.max(1, Math.min(max, m.p.optInt(key, 1)));
    PickerUi dialog = new PickerUi(m, "目标等级", 440, 0);
    LinearLayout body = m.column();
    m.pad(body, 18, 2);
    dialog.root.addView(m.scrolling(body), new LinearLayout.LayoutParams(-1, -2, 1));
    LinearLayout line = m.row(body);
    TextView minus = m.text("−", 22, true);
    TextView plus = m.text("＋", 22, true);
    minus.setContentDescription("降低一级");
    plus.setContentDescription("提高一级");
    for (TextView t : new TextView[]{minus, plus}) {
      t.setTextColor(green);
      t.setGravity(Gravity.CENTER);
      t.setBackground(m.shape(soft, 12, false));
    }
    line.addView(minus, m.lp(48, 48));
    m.space(line, 12);
    EditText input = new EditText(m);
    input.setInputType(InputType.TYPE_CLASS_NUMBER);
    input.setSingleLine();
    input.setImeOptions(EditorInfo.IME_ACTION_DONE);
    input.setSelectAllOnFocus(true);
    input.setGravity(Gravity.CENTER);
    input.setTextSize(26);
    input.setTextColor(brand);
    input.setBackground(m.shape(canvas, 12, true));
    input.setContentDescription("输入目标等级");
    input.setHint("1–" + max);
    input.setMinimumHeight(m.dp(54));
    m.pad(input, 2, 4);
    m.stretch(line, input);
    m.space(line, 12);
    line.addView(plus, m.lp(48, 48));
    TextView caption = m.secondary("", 13);
    caption.setGravity(Gravity.CENTER);
    m.pad(caption, 2, 6);
    body.addView(caption);
    LinearLayout limits = m.row(body);
    limits.addView(m.secondary("1", 13));
    SeekBar slider = new SeekBar(m);
    slider.setMin(1);
    slider.setMax(max);
    slider.setKeyProgressIncrement(1);
    slider.setContentDescription("拖动设置目标等级");
    slider.setThumbTintList(ColorStateList.valueOf(green));
    slider.setProgressTintList(ColorStateList.valueOf(green));
    limits.addView(slider, new LinearLayout.LayoutParams(0, m.dp(46), 1));
    limits.addView(m.secondary(String.valueOf(max), 13));
    LinearLayout quick = m.row(body);
    for (int n : mode == 0 ? new int[]{30, 60, 90, 100, 120} : new int[]{10, 20, 30, 40, 60}) {
      if (quick.getChildCount() > 0) m.space(quick, 5);
      TextView t = PickerUi.link(m, n + "", () -> set(input, n));
      t.setContentDescription("设为 " + n + " 级");
      m.pad(t, 1, 0);
      quick.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
    }
    m.space(body, 12);
    m.divider(dialog.root);
    LinearLayout foot = m.row(dialog.root);
    m.pad(foot, 16, 10);
    foot.addView(m.action("取消", 0, false, dialog::dismiss), m.lp(90, -2));
    m.space(foot, 10);
    LinearLayout ok = m.action("保存", R.drawable.ui_check, true, () -> {
      int n = parse(input.getText().toString(), max);
      if (n == 0 || mode != GrowthProject.mode(m.p) || m.active()) return;
      dialog.dismiss();
      WeeklyProject.save(m, key, n);
    });
    m.stretch(foot, ok);
    PickerUi.watch(input, text -> {
      int n = parse(text, max);
      if (n > 0 && slider.getProgress() != n) slider.setProgress(n);
      caption.setTextColor(n == 0 ? 0xffa33624 : muted);
      caption.setText((n == 0 ? "请输入 " : (mode == 0 ? "器者等级  " : "武器等级  ")) + "1–" + max + " 级");
      ok.setEnabled(n > 0);
      minus.setEnabled(n > 1);
      plus.setEnabled(n > 0 && n < max);
      for (android.view.View button : new android.view.View[]{ok, minus, plus})
        button.setAlpha(button.isEnabled() ? 1f : .4f);
      for (int i = 0; i < quick.getChildCount(); i += 2) {
        TextView t = (TextView) quick.getChildAt(i);
        t.setSelected(t.getText().toString().equals(String.valueOf(n)));
        t.setBackground(m.shape(t.isSelected() ? green : soft, 9, false));
        t.setTextColor(t.isSelected() ? white : green);
      }
    });
    minus.setOnClickListener(t -> set(input, slider.getProgress() - 1));
    plus.setOnClickListener(t -> set(input, slider.getProgress() + 1));
    slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onStartTrackingTouch(SeekBar b) { PickerUi.hideKeyboard(input); }
      public void onProgressChanged(SeekBar b, int n, boolean user) {
        if (user) set(input, n);
      }
      public void onStopTrackingTouch(SeekBar b) { set(input, b.getProgress()); }
    });
    input.setOnEditorActionListener((t, id, e) -> {
      if (id != EditorInfo.IME_ACTION_DONE) return false;
      PickerUi.hideKeyboard(input);
      return true;
    });
    set(input, initial);
    dialog.show();
  }

  private static void set(EditText input, int n) {
    input.setText(Integer.toString(n));
    input.setSelection(input.length());
  }
}
