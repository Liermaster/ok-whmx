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
    closeMenu();
    covered = compact = detailsOpen = false;
    reviewUntil=0;
    cleanFrames=0;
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
    controls = new EdgeControls(ctx);
    controls.setOrientation(LinearLayout.VERTICAL);
    controls.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
      if(view==controls&&(b-t!=ob-ot||r-l!=or-ol))place(expanded||svc.confirming);
    });
    wm.addView(controls, params("游戏内控制", Gravity.LEFT | Gravity.CENTER_VERTICAL, false));
  }

  void show(
      int id, JSONObject profile, boolean active, String heading, String line, boolean confirm) {
    try {
      attach(id);
      if (wm == null) return;
      if (!TextUtils.equals(title.getText(), heading)) title.setText(heading);
      if (!TextUtils.equals(detail.getText(), line)) detail.setText(line);
      if (!active || confirm) { compact = false; detailsOpen = false; reviewUntil=0; cleanFrames=0; }
      else closeMenu();
      if (expanded) {
        android.content.res.Configuration c = ctx.getResources().getConfiguration();
        menuWidth = dp(Math.max(170,Math.min(254,c.screenWidthDp-34)));
        menuHeight = dp(Math.max(100,Math.min(382,c.screenHeightDp-72)));
      }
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
              + section + "|" + picker + "|" + compact + "|" + menuWidth + "|" + menuHeight;
      if (key.equals(layoutKey)) return;
      layoutKey = key;
      controls.removeAllViews();
      controls.setBackground(null);
      controls.setPadding(0, 0, 0, 0);
      if (confirm || (!active && expanded)) {
        controls.setPadding(dp(8), dp(7), dp(8), dp(7));
        controls.setBackground(bg(0xfa1a3531, 0xff78b59d));
        if (confirm) {
          TextView hint = text(13, 0xffffffff, true);
          hint.setText("确认当前游戏账号\n"+phone+(nickname.isEmpty()?"":" · "+nickname));
          hint.setMaxWidth(dp(228));
          hint.setPadding(dp(4),0,dp(4),dp(5));
          controls.addView(hint);
          controls.addView(button("是此账号，继续", () -> svc.confirmCurrent()));
          controls.addView(button("停止执行", () -> svc.stopWork()));
        } else menu(profile,phone,nickname);
      } else if (active) {
        controls.addView(handle("停止", () -> svc.stopWork()));
        if (compact) controls.addView(handle("进度", this::toggleProgress));
      }
      else
        controls.addView(
            handle(
                ctx.getString(R.string.app_name),
                () -> navigate("","")));
      place(expanded||confirm);
    } catch (RuntimeException e) {
      remove();
      android.util.Log.w("DAYBOOK_HUD", "无法显示游戏悬浮栏", e);
    }
  }

  private String section = "";
  private int menuWidth, menuHeight;

  private void closeMenu() {
    expanded = false;
    picker = section = "";
  }

  private void navigate(String group, String which) {
    if (svc.active) return;
    section = group;
    picker = which;
    expanded = true;
    svc.finishedUntil = 0;
    layoutKey = "";
    svc.refreshHud();
  }

  private void openPicker(String which) {
    navigate(section, which);
  }

  private void alert(String msg) {
    Toast.makeText(svc, msg == null ? "未能打开，请检查助手设置" : msg, Toast.LENGTH_SHORT).show();
  }

  private void settings(int page, int tab, String task) {
    if (svc.active) return;
    Intent it = new Intent(svc, Main.class)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            | Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("overlayPage",page).putExtra("weeklyTab",tab).putExtra("selectedTask",task);
    try {
      svc.startActivity(it);
      closeMenu();
      svc.refreshHud();
    } catch (RuntimeException error) {
      alert("请从桌面打开助手");
    }
  }

  private void settings(int page) { settings(page,0,""); }

  private void start(JSONObject p, String mode) {
    if (svc.active) return;
    try {
      Store store = new Store(svc);
      boolean ok = mode.equals("batch") ? svc.startBatch() : svc.startWork(OverlayActions.plan(store,p,mode));
      if (!ok) {
        alert(mode.equals("batch") ? "请先在账号管理选择批量账号" : "有队列正在执行");
        return;
      }
      closeMenu();
      svc.refreshHud();
    } catch (Exception e) {
      alert(e.getMessage());
    }
  }

  private TextView tile(String label, Runnable on, boolean primary) {
    TextView t = button(label,on);
    t.setTextSize(13);
    t.setMinHeight(dp(40));
    t.setPadding(dp(4),dp(6),dp(4),dp(6));
    t.setBackground(bg(primary ? 0xff217962 : 0xff264942, primary ? 0xff60bda0 : 0xff396158));
    t.setTextColor(primary ? 0xffffffff : 0xffe4f6ef);
    return t;
  }

  private void row(LinearLayout parent, View... items) {
    LinearLayout line = new LinearLayout(ctx);
    for (int i=0; i<items.length; i++) {
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,-1,1);
      if (i>0) lp.leftMargin=dp(6);
      line.addView(items[i],lp);
    }
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
    lp.topMargin=dp(5);
    parent.addView(line,lp);
  }

  private void note(LinearLayout body, String value) {
    TextView note=text(12,0xffb8dbcF,false);
    note.setPadding(dp(4),dp(8),dp(4),dp(3));
    note.setText(value);
    body.addView(note);
  }

  private TextView group(int page) {
    String label=Main.NAV[page];
    TextView item=tile(label,()->navigate(label,""),false);
    android.graphics.drawable.Drawable icon=ctx.getDrawable(Main.ICON[page]).mutate();
    icon.setTint(0xffa8dfcd);
    icon.setBounds(0,0,dp(17),dp(17));
    item.setCompoundDrawables(icon,null,null,null);
    item.setCompoundDrawablePadding(dp(5));
    item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
    item.setPadding(dp(10),dp(6),dp(3),dp(6));
    return item;
  }

  private String pickerTitle() {
    switch(picker) {
      case "account":return "选择账号";
      case "tea":return "喝茶器者";
      case "weekGuest":return "同享器者";
      case "weekExtra":return "备用器者";
      case "weekHero":return "升级器者";
      case "favor":return "查看好感度";
      case "queue":return "勾选日常";
      case "week":return "勾选周常";
      default:return section;
    }
  }

  private void menu(JSONObject p,String phone,String nickname) {
    boolean root=section.isEmpty()&&picker.isEmpty();
    LinearLayout top=new LinearLayout(ctx);
    top.setGravity(Gravity.CENTER_VERTICAL);
    if(!root) {
      TextView back=text(13,0xffa9e6d3,true);
      back.setGravity(Gravity.CENTER);
      back.setText("‹ 返回");
      back.setOnClickListener(v->navigate(picker.isEmpty()?"":section,""));
      top.addView(back,dp(50),dp(38));
    }
    TextView head=text(14,0xffffffff,true);
    head.setGravity((root?Gravity.START:Gravity.CENTER_HORIZONTAL)|Gravity.CENTER_VERTICAL);
    head.setText(root?(phone.isEmpty()?"选择账号":phone+(nickname.isEmpty()?"":" · "+nickname)):pickerTitle());
    head.setSingleLine();
    head.setEllipsize(TextUtils.TruncateAt.END);
    if(root) {
      head.setPadding(dp(6),0,dp(3),0);
      head.setContentDescription("选择账号 · "+head.getText());
      head.setOnClickListener(v->openPicker("account"));
    }
    top.addView(head,new LinearLayout.LayoutParams(0,dp(38),1));
    TextView fold=text(13,0xffa9e6d3,true);
    fold.setText("收起");
    fold.setGravity(Gravity.CENTER);
    fold.setOnClickListener(v->{closeMenu();svc.refreshHud();});
    top.addView(fold,dp(48),dp(38));
    controls.addView(top,menuWidth,-2);
    if(!picker.isEmpty()&&!picker.equals("queue")&&!picker.equals("week")) {
      showPicker(p);
      return;
    }
    ScrollView scroll=new ScrollView(ctx) {
      @Override protected void onMeasure(int w,int h) {
        super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(menuHeight,View.MeasureSpec.AT_MOST));
      }
    };
    LinearLayout body=new LinearLayout(ctx);
    body.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(body);
    controls.addView(scroll,menuWidth,-2);
    if (!picker.isEmpty()) { toggles(body,p,picker.equals("week")); return; }
    if(root) {
      row(body,tile("查看好感度",()->openPicker("favor"),true),tile("识别好感度",()->start(p,"favor"),true));
      row(body,group(Main.DAILY),group(Main.RESEARCH));
      row(body,group(Main.TRIAL),group(Main.TRADE));
      row(body,group(Main.GROW),group(Main.LIBRARY));
      row(body,group(Main.ACCOUNTS),tile("执行记录",()->settings(Main.JOURNAL),false));
    } else if(section.equals(Main.NAV[Main.DAILY])) {
      int count=new Store(svc).batchProfiles(true).size();
      row(body,tile("执行日常",()->start(p,"daily"),true),tile("多账号 · "+count,()->start(p,"batch"),false));
      row(body,tile("勾选日常",()->openPicker("queue"),false),tile("队列设置",()->settings(Main.DAILY),false));
      row(body,tile("喝茶选人",()->openPicker("tea"),false),tile("清体力设置",()->settings(Main.DAILY,0,"stamina"),false));
      note(body,"仅执行单项 · 喝茶首选 "+p.optString("char")+"，请不到改邀在场器者");
      JSONArray order=Store.flatten(Store.order(p,false),Store.order(p,true));
      for (int i=-1;i<order.length();i+=2) {
        String first=i<0?"sign":order.optString(i), second=order.optString(i+1);
        TextView left=single(p,first);
        if(second.isEmpty())row(body,left);
        else row(body,left,single(p,second));
      }
    } else if(section.equals(Main.NAV[Main.RESEARCH])) {
      note(body,WeeklyProject.summary(new Store(svc),p));
      row(body,tile("执行周常",()->start(p,"weekly"),true),tile("检查进度",()->start(p,"scan"),false));
      row(body,tile("勾选周常",()->openPicker("week"),false),tile("周常设置",()->settings(Main.RESEARCH),false));
      if(WeeklyProject.enabled(p,0))note(body,"同享达标后先突破再续送 · 突破上限 "+FavorPromotion.limit(p)+" 级");
      row(body,tile("同享器者",()->openPicker("weekGuest"),false),tile("备用器者",()->openPicker("weekExtra"),false));
      row(body,tile("自动研学",()->start(p,"research"),true),tile("研学设置",()->settings(Main.RESEARCH,1,""),false));
      note(body,"冬谷总览 · 连打会消耗出场次数，可能尝试未验证搭配");
      row(body,tile("冬谷连打",()->start(p,"winterAuto"),true),tile("冬谷检查",()->start(p,"winterPreview"),false));
      row(body,tile("只打当前关",()->start(p,"winterCurrent"),false),tile("冬谷阵容",()->settings(Main.RESEARCH,2,""),false));
    } else if(section.equals(Main.NAV[Main.TRIAL])) {
      note(body,"当前游戏 · "+TrialSchedule.summary(p));
      for(int i=0;i<2;i++)note(body,(i==0?"左  ":"右  ")+TrialSchedule.stages(p,i));
      row(body,tile("开始试炼",()->start(p,"trial"),true),tile("编队与关卡",()->settings(Main.TRIAL),false));
      note(body,"自动活动");
      note(body,"当前游戏 · "+EventProject.summary(p));
      row(body,tile("开始活动",()->start(p,"eventBattle"),true),tile("活动设置",()->settings(Main.EVENT),false));
      row(body,tile("检查活动更新",()->start(p,"events"),false),tile("活动剧情",()->settings(Main.STORY),false));
      for(int i=0;i<2;i++){
        final int k=i;
        note(body,DemoProject.summary(p,k));
        row(body,tile("开始试用",()->start(p,DemoProject.mode(k,false)),true),
            tile("检查进度",()->start(p,DemoProject.mode(k,true)),false),
            tile("设置",()->settings(k==0?Main.SHOWCASE:Main.AWAKEN_TRIAL),false));
      }
    } else if(section.equals(Main.NAV[Main.TRADE])) {
      row(body,tile("物资兑换清单",()->settings(Main.TRADE),false),tile("读取兑换库存",()->start(p,"marketRead"),false));
      row(body,tile("活动商店",()->settings(Main.TRADE,2,""),false),tile("刷新活动商店",()->start(p,"seasonRead"),false));
      row(body,tile("领取活动签到",()->start(p,"journey"),true),
          tile("当前游戏签到",()->start(p,"journeyHere"),false));
      note(body,"当前游戏签到只查免费活动，不切号。请从游戏主页或运营活动页开始。");
    } else if(section.equals(Main.NAV[Main.GROW])) {
      int mode=GrowthProject.mode(p);
      note(body,GrowthProject.MODES[mode]+" · "+GrowthProject.summary(p));
      boolean favor=mode==GrowthProject.FAVOR;
      if(mode!=2)row(body,tile(favor?"开始突破":"开始培养",()->start(p,"growth"),true),tile(favor?"同步好感":"先查缺口",()->start(p,"preview"),false));
      row(body,tile(mode==2?"前往助手设置并确认洗练":favor?"好感度突破设置":"培养目标与材料设置",()->settings(Main.GROW),false));
    } else if(section.equals(Main.NAV[Main.LIBRARY])) {
      row(body,tile("查看好感度",()->openPicker("favor"),false),tile("识别好感度",()->start(p,"favor"),false));
      row(body,tile("识别库存",()->start(p,"inventory"),false),tile("检查新增焕彰",()->start(p,"awaken"),false));
      row(body,tile("器者与衣装",()->start(p,"dress"),false),tile("检查活动更新",()->start(p,"events"),false));
      row(body,tile("只读查更新",()->start(p,"readGame"),false),tile("随我浏览识别",()->start(p,"browseGame"),false));
      row(body,tile("读取兑换库存",()->start(p,"marketRead"),false));
      row(body,tile("识别适配茶叶",()->start(p,"teaScan"),false),tile("打开资料工具",()->settings(Main.LIBRARY),false));
    } else if(section.equals(Main.NAV[Main.ACCOUNTS])) {
      note(body,phone.isEmpty()?"请先在助手中添加账号":phone+"  "+nickname);
      row(body,tile("选择账号",()->openPicker("account"),false),tile("切换或核对",()->start(p,"account"),true));
      row(body,tile("账号与多账号设置",()->settings(Main.ACCOUNTS),false));
    }
  }

  private TextView single(JSONObject p,String id) {
    String label=id.equals("sign")?"每日签到":Store.label(id).replace("领取每日任务奖励","每日任务奖励").replace("领取周常任务奖励","周常任务奖励");
    return tile(label,()->start(p,"one:"+id),false);
  }

  private void toggles(LinearLayout body,JSONObject profile,boolean week) {
    Store store=new Store(svc);
    JSONArray order=Store.flatten(Store.order(profile,false),Store.order(profile,true));
    int n=week?WeeklyProject.TASKS.length:order.length();
    note(body,week?"按勾选项目执行，目标在周常设置中选择":"勾选即保存，每日签到自动执行");
    for(int i=0;i<n;i++) {
      String key=week?"weekOn"+i:order.optString(i);
      CheckBox item=new CheckBox(ctx);
      item.setText(week?WeeklyProject.TASKS[i]:Store.label(key));
      item.setTextSize(13);
      item.setTextColor(0xffe5f8f0);
      item.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff95e0c3));
      item.setMinHeight(dp(40));
      item.setChecked(week?WeeklyProject.enabled(profile,i):Store.enabled(profile,key));
      item.setOnClickListener(v->{
        if(svc.active)return;
        JSONArray all=store.profiles();
        int pos=store.selected(all);
        JSONObject current=all.optJSONObject(pos);
        if(!Store.accountKey(current).equals(Store.accountKey(profile))){openPicker("");return;}
        Store.put(week?current:current.optJSONObject("enabled"),key,item.isChecked());
        if(!store.saveChecked(all,pos))alert("账号资料已变化，本次修改未保存");
      });
      body.addView(item);
    }
    if(week)row(body,tile("选择升级器者",()->openPicker("weekHero"),false));
  }

  private void showPicker(JSONObject profile) {
    Store store = new Store(svc);
    JSONArray profiles = store.profiles();
    java.util.List<String> labels = new java.util.ArrayList<>();
    java.util.List<Integer> indices = new java.util.ArrayList<>();
    boolean tea = !picker.equals("account");
    String field = picker.equals("tea") ? "char" : picker;
    String chosen = profile.optString(field);
    int selected = 0;
    JSONArray people=null;
    if (tea) {
      try {
        people = new GameData(store).people;
        for (int i = 0; i < people.length(); i++) {
          String n = people.getJSONObject(i).getString("name");
          if (n.isEmpty() || labels.contains(n)) continue;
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
              boolean picked = name.equals(chosen);
              v.setTextColor(picked ? 0xff99f1cc : 0xffffffff);
              v.setText((picked?"✓  ":"")+name+"\n"+WeeklyProject.favorText(store.favor(profile,name)));
            }
            v.setMinHeight(dp(tea ? 48 : 39));
            return v;
          }
        };
    list.setAdapter(adapter);
    if(tea){
      java.util.Map<String,String> jobs=Professions.index(people);
      java.util.List<String> all=new java.util.ArrayList<>(labels);
      FavorSort favor=new FavorSort(store,profile,all);
      String[] job={Professions.ALL};
      Runnable refresh=()->{
        labels.clear();
        for(String name:all)if(Professions.matches(jobs,name,job[0]))labels.add(name);
        labels.sort(favor);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
      };
      controls.addView(Professions.tabs(ctx,true,choice->{job[0]=choice;refresh.run();}),
          new LinearLayout.LayoutParams(menuWidth,dp(42)));
      controls.addView(favor.bar(ctx,true,refresh),new LinearLayout.LayoutParams(menuWidth,dp(38)));
      selected=0;
    }
    TextView empty=text(13,0xffd4eee3,false);
    empty.setText(tea?"没有匹配的器者":"请先在助手中添加账号");
    empty.setGravity(Gravity.CENTER);
    controls.addView(empty,new LinearLayout.LayoutParams(menuWidth,dp(44)));
    list.setEmptyView(empty);
    list.setSelection(selected);
    list.setDivider(new android.graphics.drawable.ColorDrawable(0xff31554f));
    list.setDividerHeight(dp(1));
    int available=Math.max(dp(48), menuHeight-(tea?dp(80):0));
    controls.addView(list,new LinearLayout.LayoutParams(menuWidth,
        Math.min(available,dp(tea?240:Math.min(200,Math.max(48,labels.size()*48))))));
    if(picker.equals("favor"))return;
    list.setOnItemClickListener((v,row,i,id)->{
      if(svc.active||i<0||i>=labels.size())return;
      JSONArray fresh=store.profiles();
      int k=tea?store.selected(fresh):indices.get(i);
      JSONObject current=fresh.optJSONObject(k);
      JSONObject expected=tea?profile:profiles.optJSONObject(k);
      if(current==null||!Store.accountKey(current).equals(Store.accountKey(expected))){
        openPicker("");return;
      }
      if(tea){
        String name=labels.get(i);
        if(field.equals("weekExtra")&&name.equals(current.optString("weekGuest"))){
          alert("请选择另一位器者");return;
        }
        if(field.equals("weekGuest")&&name.equals(current.optString("weekExtra")))current.remove("weekExtra");
        if(field.equals("char")&&!name.equals(current.optString("char")))Store.put(current,"tea","");
        Store.put(current,field,name);
      }
      if(!store.saveChecked(fresh,k)){alert("账号资料已变化，本次修改未保存");return;}
      openPicker("");
    });
  }

  private boolean ownWindow(View view,int id){
    if(view==null||id<0||!view.isAttachedToWindow())return false;
    android.view.accessibility.AccessibilityNodeInfo node=view.createAccessibilityNodeInfo();
    if(node==null)return false;
    try{return id==node.getWindowId();}finally{node.recycle();}
  }
  boolean ownWindow(int id){return ownWindow(controls,id)||ownWindow(banner,id);}

  boolean overlaps(float x, float y, float endX, float endY) {
    if (controls == null || !controls.isShown()) return false;
    int[] loc = new int[2];
    controls.getLocationOnScreen(loc);
    int pad=dp(3);
    return Math.max(x,endX)>=loc[0]-pad && Math.min(x,endX)<loc[0]+controls.getWidth()+pad
        && Math.max(y,endY)>=loc[1]-pad && Math.min(y,endY)<loc[1]+controls.getHeight()+pad;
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

  private float dockY=.32f;
  private boolean rightEdge;
  private int cleanFrames;
  private volatile long reviewUntil;

  // Keep full-size hit targets but confine their ink to the outer edge during
  // display capture. The game window itself never contains these controls.
  final class EdgeControls extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    EdgeControls(Context context){super(context);}
    @Override protected void dispatchDraw(Canvas c){
      if(!compact||detailsOpen||getChildCount()!=2){super.dispatchDraw(c);return;}
      int width=getWidth(),h=getHeight(),edge=Math.min(width,dp(14));
      int l=rightEdge?width-edge:0;
      paint.setColor(0xed16483e);
      c.drawRoundRect(l,0,l+edge,h,dp(5),dp(5),paint);
      float x=l+edge*.5f,y=h*.25f,r=dp(3);
      paint.setColor(0xfff9fffc);
      c.drawRoundRect(x-r,y-r,x+r,y+r,dp(1),dp(1),paint);
      for(int j=-1;j<=1;j++)c.drawCircle(x,h*.75f+j*dp(5),dp(1),paint);
    }
  }

  boolean reviewing(){return SystemClock.uptimeMillis()<reviewUntil;}

  private void toggleProgress(){
    if(!compact)return;
    detailsOpen=!detailsOpen;
    reviewUntil=detailsOpen?SystemClock.uptimeMillis()+3000:0;
    updateVisibility();
    if(detailsOpen)svc.main.postDelayed(this::closeProgress,3000);
  }

  private void closeProgress(){
    if(!detailsOpen||reviewing())return;
    detailsOpen=false;
    updateVisibility();
  }

  void prepareDisplay(Runnable take){
    cleanFrames=0;
    if(!svc.active){take.run();return;}
    if(reviewing()){
      svc.main.postDelayed(()->prepareDisplay(take),Math.max(1,reviewUntil-SystemClock.uptimeMillis()));
      return;
    }
    if(!compact||detailsOpen){
      compact=true;
      detailsOpen=false;
      svc.refreshHud();
      afterLayout(take);
    }else take.run();
  }

  // Require two clean window frames before expanding, so alternating capture
  // sources and intermittent timeouts never toggle the UI every other frame.
  void windowFrame(){
    if(!compact||++cleanFrames<2||reviewing())return;
    compact=false;
    detailsOpen=false;
    svc.refreshHud();
  }

  // The first animation callback is before traversal. The second runs after
  // the compositor has had a frame to remove the old overlay pixels.
  static void afterLayout(Runnable task) {
    Choreographer ch=Choreographer.getInstance();
    ch.postFrameCallback(first->ch.postFrameCallback(second->task.run()));
  }

  private void place(boolean panel) {
    if(controls==null||!(controls.getLayoutParams() instanceof WindowManager.LayoutParams))return;
    WindowManager.LayoutParams lp=(WindowManager.LayoutParams)controls.getLayoutParams();
    int height=wm.getCurrentWindowMetrics().getBounds().height();
    int inset=dp(8)+controls.getHeight()/2;
    int range=Math.max(0,height/2-inset);
    int offset=panel?0:Math.max(-range,Math.min(range,Math.round((dockY-.5f)*height)));
    int gravity=(rightEdge?Gravity.RIGHT:Gravity.LEFT)|Gravity.CENTER_VERTICAL;
    int insetX=compact?0:dp(6);
    if(lp.gravity==gravity&&lp.y==offset&&lp.x==insetX)return;
    lp.x=insetX;
    lp.gravity=gravity;
    lp.y=offset;
    wm.updateViewLayout(controls,lp);
  }

  private TextView handle(String title,Runnable tap) {
    TextView view=button(title,tap);
    int slop=ViewConfiguration.get(ctx).getScaledTouchSlop();
    view.setOnTouchListener(new View.OnTouchListener() {
      float x,y;
      boolean drag;
      @Override public boolean onTouch(View v,MotionEvent event) {
        float nx=event.getRawX(),ny=event.getRawY();
        switch(event.getActionMasked()){
          case MotionEvent.ACTION_DOWN:
            x=nx;y=ny;drag=false;break;
          case MotionEvent.ACTION_MOVE:
            if(!drag&&Math.hypot(nx-x,ny-y)<=slop)break;
            drag=true;
            if(wm!=null&&controls!=null){
              Rect screen=wm.getCurrentWindowMetrics().getBounds();
              rightEdge=nx>screen.centerX();
              controls.invalidate();
              dockY=Math.max(0,Math.min(1,(ny-screen.top)/Math.max(1,screen.height())));
              place(false);
            }
            break;
          case MotionEvent.ACTION_UP:
            if(!drag)v.performClick();
            break;
          case MotionEvent.ACTION_CANCEL:drag=false;break;
        }
        return true;
      }
    });
    return view;
  }

  void cover(boolean hidden) {
    if(covered==hidden)return;
    covered=hidden;
    if(controls!=null&&controls.getLayoutParams() instanceof WindowManager.LayoutParams){
      WindowManager.LayoutParams lp=(WindowManager.LayoutParams)controls.getLayoutParams();
      if(hidden)lp.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
      else lp.flags&=~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
      wm.updateViewLayout(controls,lp);
    }
  }

  void updateVisibility() {
    if(controls!=null)controls.invalidate();
    if(banner!=null)banner.setVisibility((compact&&!detailsOpen)||title.length()==0?View.GONE:View.VISIBLE);
  }
}
