package cn.wuhua.daybook;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import org.json.*;

final class RunOverlay {
  private final DailyService svc;
  private Context ctx;
  private WindowManager wm;
  private LinearLayout banner, controls;
  private TextView title, detail;
  private int display = -1;
  private boolean expanded, covered, compact, detailsOpen;
  private String picker = "";
  private String layoutKey = "";

  RunOverlay(DailyService s) {
    svc = s;
  }

  private int dp(int n) {
    return Math.round(n * ctx.getResources().getDisplayMetrics().density);
  }

  private GradientDrawable bg(int color, int border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(12));
    d.setStroke(dp(1), border);
    return d;
  }

  private TextView text(int size, int color, boolean bold) {
    TextView t = new TextView(ctx);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
    t.setIncludeFontPadding(false);
    return t;
  }

  private TextView button(String s, Runnable on) {
    TextView t = text(13, 0xffffffff, true);
    t.setText(s);
    t.setGravity(Gravity.CENTER);
    t.setPadding(dp(9), dp(6), dp(9), dp(6));
    t.setMinHeight(dp(36));
    t.setBackground(bg(0xf2245147, 0xff77b29c));
    t.setOnClickListener(v -> on.run());
    return t;
  }

  private WindowManager.LayoutParams params(String name, int gravity, boolean pass) {
    WindowManager.LayoutParams lp =
        new WindowManager.LayoutParams(
            -2,
            -2,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | (pass ? WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : 0),
            PixelFormat.TRANSLUCENT);
    lp.gravity = gravity;
    lp.x = dp(6);
    lp.y = gravity == (Gravity.TOP | Gravity.CENTER_HORIZONTAL) ? dp(5) : 0;
    lp.setTitle(ctx.getString(R.string.app_name) + " · " + name);
    return lp;
  }

  void remove() {
    if (wm != null) {
      for (View v : new View[] {banner, controls})
        if (v != null && v.isAttachedToWindow()) wm.removeViewImmediate(v);
    }
    banner = null;
    controls = null;
    title = null;
    detail = null;
    wm = null;
    display = -1;
    layoutKey = "";
    expanded = false;
    picker = "";
    covered = false;
  }

  private void attach(int id) {
    if (display == id && controls != null) return;
    remove();
    Display d = svc.getSystemService(DisplayManager.class).getDisplay(id);
    if (d == null) return;
    display = id;
    ctx =
        Build.VERSION.SDK_INT >= 31
            ? svc.createWindowContext(
                d, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
            : svc.createDisplayContext(d)
                .createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null);
    wm = ctx.getSystemService(WindowManager.class);
    banner = new LinearLayout(ctx);
    banner.setOrientation(LinearLayout.VERTICAL);
    banner.setPadding(dp(12), dp(6), dp(12), dp(6));
    banner.setBackground(bg(0xf01a3531, 0xff78b59d));
    title = text(15, 0xffffffff, true);
    detail = text(12, 0xffd4eee3, false);
    detail.setMaxLines(3);
    detail.setMaxWidth(dp(290));
    detail.setEllipsize(TextUtils.TruncateAt.END);
    banner.addView(title);
    banner.addView(detail);
    banner.setVisibility(View.GONE);
    wm.addView(banner, params("执行状态", Gravity.TOP | Gravity.CENTER_HORIZONTAL, true));
    controls = new LinearLayout(ctx);
    controls.setOrientation(LinearLayout.VERTICAL);
    wm.addView(controls, params("游戏内控制", Gravity.LEFT | Gravity.CENTER_VERTICAL, false));
  }

  void show(
      int id, JSONObject profile, boolean active, String heading, String line, boolean confirm) {
    try {
      attach(id);
      if (wm == null) return;
      if (!TextUtils.equals(title.getText(), heading)) title.setText(heading);
      if (!TextUtils.equals(detail.getText(), line)) detail.setText(line);
      if (!active) { compact = false; detailsOpen = false; }
      updateVisibility();
      String phone = Phones.mask(profile.optString("phone"));
      String nickname = new Store(svc).homeNickname(profile);
      String key =
          active
              + "|"
              + confirm
              + "|"
              + expanded
              + "|"
              + phone
              + "|"
              + nickname
              + "|"
              + profile.optString("pkg")
              + "|"
              + profile.optString("char")
              + "|"
              + picker + "|" + compact;
      if (key.equals(layoutKey)) return;
      layoutKey = key;
      controls.removeAllViews();
      controls.setBackground(null);
      controls.setPadding(0, 0, 0, 0);
      if (confirm || (!active && expanded)) {
        controls.setPadding(dp(8), dp(7), dp(8), dp(7));
        controls.setBackground(bg(0xfa1a3531, 0xff78b59d));
        TextView hint = text(13, 0xffffffff, true);
        hint.setText(
            phone.isEmpty()
                ? "请在助手中填写手机号"
                : (confirm ? "确认当前游戏账号" : "执行账号")
                    + "\n"
                    + phone
                    + (nickname.isEmpty() ? "" : " · " + nickname));
        hint.setPadding(dp(4), 0, dp(4), dp(5));
        controls.addView(hint);
        if (confirm) {
          controls.addView(button("是此账号，继续", () -> svc.confirmCurrent()));
        } else {
          if (!picker.isEmpty()) showPicker(profile);
          else {
            controls.addView(button("选择执行账号", () -> openPicker("account")));
            controls.addView(
                button("喝茶器者 · " + profile.optString("char"), () -> openPicker("tea")));
            if (!phone.isEmpty()) {
              controls.addView(button("执行日常", () -> start(profile, "daily")));
              controls.addView(button("只查库存", () -> start(profile, "inventory")));
              controls.addView(button("只切换或核对账号", () -> start(profile, "account")));
            }
            int batchCount = new Store(svc).batchProfiles(true).size();
            if (batchCount > 0)
              controls.addView(button("一键多账号日常（" + batchCount + "）", () -> {
                expanded = false;
                svc.startBatch();
              }));
            controls.addView(button("自动研学", () -> start(profile, "research")));
            controls.addView(button("自动试炼", () -> start(profile, "trial")));
            controls.addView(button("自动活动", () -> start(profile, "eventBattle")));
            controls.addView(button("检查活动更新", () -> start(profile, "events")));
            controls.addView(button("只读查更新", () -> start(profile, "readGame")));
            controls.addView(button("随我浏览识别", () -> start(profile, "browseGame")));
          }
        }
        controls.addView(
            button(
                confirm ? "停止执行" : "收起",
                () -> {
                  expanded = false;
                  picker = "";
                  if (confirm) svc.stopWork();
                  else svc.refreshHud();
                }));
      } else if (active) {
        controls.addView(button("停止", () -> svc.stopWork()));
        if (compact) controls.addView(button("进度", () -> { detailsOpen = !detailsOpen; updateVisibility(); }));
      }
      else
        controls.addView(
            button(
                ctx.getString(R.string.app_name),
                () -> {
                  expanded = true;
                  svc.refreshHud();
                }));
    } catch (RuntimeException e) {
      remove();
      android.util.Log.w("DAYBOOK_HUD", "无法显示游戏悬浮栏", e);
    }
  }

  private void openPicker(String which) {
    picker = which;
    svc.refreshHud();
  }

  private void showPicker(JSONObject profile) {
    Store store = new Store(svc);
    JSONArray profiles = store.profiles();
    java.util.List<String> labels = new java.util.ArrayList<>();
    java.util.List<Integer> indices = new java.util.ArrayList<>();
    boolean tea = picker.equals("tea");
    int selected = 0;
    JSONArray people=null;
    if (tea) {
      try {
        people = new GameData(store).people;
        for (int i = 0; i < people.length(); i++) {
          String n = people.getJSONObject(i).getString("name");
          if (n.equals(profile.optString("char"))) selected = i;
          labels.add(n);
        }
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    } else
      for (int i = 0; i < profiles.length(); i++) {
        JSONObject p = profiles.optJSONObject(i);
        if (p.optString("pkg").equals(profile.optString("pkg"))
            && !Phones.full(p.optString("phone")).isEmpty()) {
          if (p.optString("phone").equals(profile.optString("phone"))) selected = labels.size();
          String nickname = store.homeNickname(p);
          labels.add(
              Phones.mask(p.optString("phone"))
                  + "  "
                  + (nickname.isEmpty() ? p.optString("name") : nickname));
          indices.add(i);
        }
      }
    ListView list = new ListView(ctx);
    ArrayAdapter<String> adapter =
        new ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, labels) {
          public View getView(int i, View old, ViewGroup parent) {
            TextView v = (TextView) super.getView(i, old, parent);
            v.setTextColor(0xffffffff);
            v.setTextSize(tea ? 13 : 15);
            if (tea) {
              String name=labels.get(i);
              v.setSingleLine(false);
              v.setMaxLines(2);
              v.setText(name+"\n"+WeeklyProject.favorText(store.favor(profile,name)));
            }
            v.setMinHeight(dp(tea ? 48 : 39));
            return v;
          }
        };
    list.setAdapter(adapter);
    if(tea){
      java.util.Map<String,String> jobs=Professions.index(people);
      java.util.List<String> all=new java.util.ArrayList<>(labels);
      controls.addView(Professions.tabs(ctx,true,job->{
        labels.clear();
        for(String name:all)if(Professions.matches(jobs,name,job))labels.add(name);
        adapter.notifyDataSetChanged();
        list.setSelection(Math.max(0,labels.indexOf(profile.optString("char"))));
      }),new LinearLayout.LayoutParams(dp(218),dp(42)));
      TextView empty=text(13,0xffd4eee3,false);
      empty.setText("没有匹配的器者");
      empty.setGravity(Gravity.CENTER);
      controls.addView(empty,new LinearLayout.LayoutParams(dp(218),dp(44)));
      list.setEmptyView(empty);
    }
    list.setSelection(selected);
    controls.addView(
        list,
        new LinearLayout.LayoutParams(
            dp(tea?218:195), dp(Math.min(tea?132:170, Math.max(48, labels.size() * 48)))));
    list.setOnItemClickListener(
        (v, row, i, id) -> {
          if (tea) {
            for (int k = 0; k < profiles.length(); k++) {
              JSONObject p = profiles.optJSONObject(k);
              if (p.optString("pkg").equals(profile.optString("pkg"))
                  && p.optString("phone").equals(profile.optString("phone"))) {
                if (!labels.get(i).equals(p.optString("char"))) {
                  Store.put(p, "char", labels.get(i));
                  Store.put(p, "tea", "");
                }
                store.save(profiles, k);
                break;
              }
            }
          } else store.save(profiles, indices.get(i));
          picker = "";
          svc.finishedUntil = 0;
          svc.refreshHud();
        });
    controls.addView(button("返回", () -> openPicker("")));
  }

  private void start(JSONObject p, String mode) {
    expanded = false;
    try {
      JSONObject run = new JSONObject(p.toString());
      run.put("researchOnly", mode.equals("research"));
      run.put("trialOnly", mode.equals("trial"));
      run.put("eventBattle",mode.equals("eventBattle"));
      run.put("inventoryOnly", mode.equals("inventory"));
      run.put("accountOnly", mode.equals("account"));
      run.put("eventOnly", mode.equals("events"));
      run.put("readGame", mode.equals("readGame") || mode.equals("events"));
      run.put("browseGame", mode.equals("browseGame"));
      svc.startWork(run);
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
  }

  boolean overlaps(float x, float y, float endX, float endY) {
    if (controls == null || !controls.isShown()) return false;
    int[] loc = new int[2];
    controls.getLocationOnScreen(loc);
    return Math.max(x, endX) >= loc[0]
        && Math.min(x, endX) < loc[0] + controls.getWidth()
        && Math.max(y, endY) >= loc[1]
        && Math.min(y, endY) < loc[1] + controls.getHeight();
  }

  // Place a separate, touchable window over an already verified navigation control.
  // Keep Stop available and leave the status window non-touchable.
  View touchTestPad(int id, float x, float y) {
    if (wm == null || display != id || controls == null || !controls.isShown()) return null;
    TextView pad = text(12, 0xffffffff, true);
    pad.setText("检测触摸");
    pad.setGravity(Gravity.CENTER);
    pad.setBackground(bg(0xff1a3531, 0xff78b59d));
    WindowManager.LayoutParams lp = params("触摸检测", Gravity.TOP | Gravity.LEFT, false);
    lp.width = dp(76);
    lp.height = dp(40);
    lp.x = Math.max(0, Math.round(x) - lp.width / 2);
    lp.y = Math.max(0, Math.round(y) - lp.height / 2);
    wm.addView(pad, lp);
    return pad;
  }

  // Whole-display capture includes our windows. Keep their surfaces stable and omit their pixels
  // from recognition. The status text stays available under the progress button.
  void displayCapture() {
    if (!compact && svc.active) {
      compact = true;
      svc.refreshHud();
    }
  }

  void mask(Bitmap image, int id) {
    if (display != id) return;
    Canvas canvas = new Canvas(image);
    Paint fill = new Paint();
    fill.setColor(Color.DKGRAY);
    for (View view : new View[]{controls, banner}) {
      if (view == null || !view.isShown()) continue;
      int[] loc = new int[2];
      view.getLocationOnScreen(loc);
      canvas.drawRect(loc[0], loc[1], loc[0] + view.getWidth(), loc[1] + view.getHeight(), fill);
    }
  }

  void cover(boolean hidden) {
    if (covered == hidden) return;
    covered = hidden;
    updateVisibility();
  }

  void updateVisibility() {
    boolean hidden = covered;
    if (controls != null) controls.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
    if (banner != null)
      banner.setVisibility(hidden || (compact && !detailsOpen) || title.length() == 0 ? View.GONE : View.VISIBLE);
  }
}
