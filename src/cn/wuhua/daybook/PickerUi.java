package cn.wuhua.daybook;

import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

import static cn.wuhua.daybook.DashboardUi.*;

/** Shared sizing and controls for reports and local pickers. */
final class PickerUi extends Dialog {
  final DashboardUi u;
  final LinearLayout root, header;
  final int width, height;

  PickerUi(DashboardUi u, String title, int width, int height) {
    super(u, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
    this.u = u;
    this.width = width;
    this.height = height;
    setTitle(title);
    getWindow().setBackgroundDrawable(new ColorDrawable(0));
    getWindow().setDimAmount(.38f);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    setCanceledOnTouchOutside(true);
    root = new LinearLayout(u) {
      @Override protected void onConfigurationChanged(Configuration cfg) {
        super.onConfigurationChanged(cfg);
        post(() -> { if (isShowing()) resize(); });
      }
    };
    root.setOrientation(LinearLayout.VERTICAL);
    root.setFocusableInTouchMode(true);
    root.setBackground(u.shape(white, 18, false));
    root.setClipToOutline(true);
    setContentView(root);
    header = u.row(root);
    header.setPadding(u.dp(18), u.dp(6), u.dp(8), u.dp(4));
    TextView heading = u.text(title, 19, true);
    heading.setAccessibilityHeading(true);
    u.stretch(header, heading);
    header.addView(link(u, "关闭", this::dismiss));
  }

  void resize() {
    Configuration cfg = u.getResources().getConfiguration();
    int w = Math.min(width, cfg.screenWidthDp - (cfg.screenWidthDp < 500 ? 16 : 40));
    int h = Math.min(height, cfg.screenHeightDp - (cfg.screenHeightDp < 420 ? 12 : 38));
    getWindow().setLayout(u.dp(w), height == 0 ? -2 : u.dp(h));
  }

  @Override public void show() {
    super.show();
    resize();
  }

  static TextView link(DashboardUi u, String title, Runnable action) {
    TextView v = u.text(title, 14, true);
    v.setTextColor(green);
    v.setGravity(Gravity.CENTER);
    u.pad(v, 11, 0);
    v.setMinimumHeight(u.dp(44));
    u.touchable(v, 0, 8, false, action);
    return v;
  }

  static TextView tag(DashboardUi u, String label, int color, int bg) {
    TextView t = u.text(label, 12, true);
    t.setTextColor(color);
    t.setBackground(u.shape(bg, 7, false));
    u.pad(t, 7, 4);
    return t;
  }

  static void watch(EditText input, Consumer<String> changed) {
    input.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int c, int f) {}
      public void onTextChanged(CharSequence s, int a, int b, int c) {}
      public void afterTextChanged(Editable s) { changed.accept(s.toString()); }
    });
  }

  static void hideKeyboard(View v) {
    v.getContext().getSystemService(InputMethodManager.class)
        .hideSoftInputFromWindow(v.getWindowToken(), 0);
    v.clearFocus();
  }

  static EditText search(DashboardUi u, LinearLayout parent, String hint,
      String value, Consumer<String> changed) {
    LinearLayout bar = u.row(parent);
    bar.setBackground(u.shape(0xfff6f9f7, 10, true));
    u.pad(bar, 10, 0);
    bar.addView(u.icon(R.drawable.ui_search, muted), u.lp(18, 18));
    u.space(bar, 7);
    EditText input = new EditText(u);
    input.setBackgroundColor(0);
    input.setSingleLine();
    input.setTextSize(15);
    input.setTextColor(ink);
    input.setHintTextColor(muted);
    input.setHint(hint);
    input.setContentDescription("搜索框");
    input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    input.setText(value);
    input.setSelection(value.length());
    input.setMinimumHeight(u.dp(42));
    u.pad(input, 0, 0);
    u.stretch(bar, input);
    TextView clear = link(u, "清除", () -> input.setText(""));
    clear.setContentDescription("清除搜索");
    clear.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE);
    bar.addView(clear);
    watch(input, s -> {
      clear.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
      changed.accept(s);
    });
    input.setOnEditorActionListener((v, id, e) -> {
      if (id != EditorInfo.IME_ACTION_SEARCH) return false;
      hideKeyboard(v);
      return true;
    });
    return input;
  }

  // Empty value means unrestricted.
  static void facet(DashboardUi u, LinearLayout parent, String title, String value,
      Map<String,String> options, Consumer<String> choose) {
    boolean selected = !value.isEmpty();
    LinearLayout button = new LinearLayout(u);
    button.setGravity(Gravity.CENTER_VERTICAL);
    u.pad(button, 9, 4);
    button.setMinimumHeight(u.dp(42));
    LinearLayout labels = u.column();
    TextView caption = u.secondary(title, 11);
    labels.addView(caption);
    TextView picked = u.text(options.getOrDefault(value, selected ? value : "全部"), 14, true);
    picked.setTextColor(selected ? brand : ink);
    picked.setMaxLines(2);
    picked.setEllipsize(TextUtils.TruncateAt.END);
    labels.addView(picked);
    u.stretch(button, labels);
    ImageView arrow = u.icon(R.drawable.ui_chevron, selected ? green : muted);
    arrow.setRotation(90);
    button.addView(arrow, u.lp(14, 14));
    button.setContentDescription(title + " · " + picked.getText());
    button.setSelected(selected);
    u.touchable(button, selected ? soft : 0xfff6f8f7, 9, !selected, () -> {
      hideKeyboard(button);
      PopupMenu menu = new PopupMenu(u, button);
      Map<String,String> choices = new LinkedHashMap<>();
      choices.put("", "全部" + title);
      choices.putAll(options);
      for (Map.Entry<String,String> item : choices.entrySet()) {
        String key = item.getKey();
        menu.getMenu().add(item.getValue()).setCheckable(true).setChecked(key.equals(value))
            .setOnMenuItemClickListener(i -> { choose.accept(key); return true; });
      }
      menu.show();
    });
    if (parent.getChildCount() > 0) u.space(parent, 6);
    parent.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
  }
}
