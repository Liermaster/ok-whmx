package cn.wuhua.daybook;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

abstract class DashboardUi extends Activity {
  static final int ink = 0xff172e30,
      muted = 0xff516969,
      green = 0xff176650,
      brand = 0xff104d40,
      soft = 0xffe4f2eb,
      canvas = 0xfff4f6f3,
      white = 0xffffffff,
      line = 0xffd6dfda,
      amber = 0xff8d5822;

  int dp(int v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  int dimension(int n) {
    return n < 0 ? n : dp(n);
  }

  LinearLayout.LayoutParams lp(int w, int h) {
    return new LinearLayout.LayoutParams(dimension(w), dimension(h));
  }

  void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  void space(LinearLayout l, int amount) {
    Space s = new Space(this);
    l.addView(s, lp(l.getOrientation() == 1 ? 1 : amount, l.getOrientation() == 1 ? amount : 1));
  }

  LinearLayout column() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(1);
    return l;
  }

  LinearLayout row(LinearLayout parent) {
    LinearLayout r = new LinearLayout(this);
    r.setGravity(Gravity.CENTER_VERTICAL);
    parent.addView(r, lp(-1, -2));
    return r;
  }

  void stretch(LinearLayout l, View v) {
    l.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
  }

  TextView text(String s, int size, boolean strong) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(ink);
    t.setIncludeFontPadding(false);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setTypeface(Typeface.create(strong ? "sans-serif-medium" : "sans-serif", 0));
    return t;
  }

  TextView secondary(String s, int size) {
    TextView t = text(s, size, false);
    t.setTextColor(muted);
    return t;
  }

  GradientDrawable shape(int color, int radius, boolean border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    if (border) d.setStroke(dp(1), line);
    return d;
  }

  void touchable(View v, int bg, int radius, boolean border, Runnable on) {
    v.setBackground(
        new RippleDrawable(ColorStateList.valueOf(0x22116550), shape(bg, radius, border), null));
    v.setOnClickListener(w -> on.run());
    v.setFocusable(true);
  }

  ImageView icon(int drawable, int color) {
    ImageView im = new ImageView(this);
    im.setImageResource(drawable);
    im.setColorFilter(color);
    im.setScaleType(ImageView.ScaleType.FIT_CENTER);
    im.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    return im;
  }

  LinearLayout action(String label, int glyph, boolean filled, Runnable fn) {
    LinearLayout b = new LinearLayout(this);
    b.setGravity(Gravity.CENTER);
    pad(b, 12, 0);
    b.setMinimumHeight(dp(44));
    touchable(b, filled ? green : white, 10, !filled, fn);
    b.setContentDescription(label);
    if (glyph != 0) {
      b.addView(icon(glyph, filled ? white : green), lp(18, 18));
      space(b, 6);
    }
    TextView t = text(label, 14, true);
    t.setTextColor(filled ? white : green);
    b.addView(t);
    return b;
  }

  LinearLayout card(LinearLayout parent) {
    LinearLayout c = column();
    c.setBackground(shape(white, 14, true));
    parent.addView(c, lp(-1, -2));
    return c;
  }

  void divider(LinearLayout parent) {
    View v = new View(this);
    v.setBackgroundColor(line);
    parent.addView(v, new LinearLayout.LayoutParams(-1, 1));
  }

  ScrollView scrolling(LinearLayout inner) {
    ScrollView s = new ScrollView(this);
    s.setFillViewport(false);
    s.setVerticalScrollBarEnabled(false);
    s.addView(inner);
    return s;
  }

  void heading(LinearLayout parent, String label) {
    space(parent, 18);
    parent.addView(text(label, 16, true));
    space(parent, 9);
  }

  Switch toggle(String label, boolean checked, java.util.function.Consumer<Boolean> on) {
    Switch sw = new Switch(this);
    sw.setShowText(false);
    sw.setContentDescription(label);
    sw.setGravity(Gravity.CENTER);
    sw.setMinHeight(dp(48));
    sw.setChecked(checked);
    int[][] states = {{android.R.attr.state_checked}, {}};
    sw.setThumbTintList(new ColorStateList(states, new int[] {green, 0xffebeeeb}));
    sw.setTrackTintList(new ColorStateList(states, new int[] {0xffa6cdb9, 0xff899995}));
    sw.setOnCheckedChangeListener((b, v) -> on.accept(v));
    return sw;
  }

  void option(LinearLayout parent, String key, String value, Runnable click) {
    LinearLayout r = row(parent);
    pad(r, 14, 11);
    r.setMinimumHeight(dp(58));
    LinearLayout labels = column();
    labels.addView(text(key, 15, true));
    if (!value.isEmpty()) {
      space(labels, 4);
      labels.addView(secondary(value, 13));
    }
    stretch(r, labels);
    r.addView(icon(R.drawable.ui_chevron, muted), lp(16, 16));
    touchable(r, 0, 8, false, click);
  }
}
