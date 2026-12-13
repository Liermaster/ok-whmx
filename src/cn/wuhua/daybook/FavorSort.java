package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.*;
import java.util.regex.*;
import org.json.JSONObject;

/** Local sort only. Equal values retain their order in the character catalog. */
final class FavorSort implements Comparator<String> {
  static final int LOW=0,HIGH=1,ORIGINAL=2;
  private static final String[] OPTIONS={"低到高","高到低","原顺序"};
  private static final Pattern LEVEL=Pattern.compile("^(?:lv\\.?\\s*)?(10|[1-9])(?:\\s*级|$)",Pattern.CASE_INSENSITIVE);
  private static final Pattern PROGRESS=Pattern.compile("(\\d{1,7})\\s*[/／]\\s*(\\d{1,7})");
  private final Store store;
  private final String key;
  private final Map<String,Long> scores=new HashMap<>();
  int order;

  FavorSort(Store store,JSONObject profile,List<String> names){
    this.store=store;
    key="favorSort."+Store.accountKey(profile);
    order=store.prefs.getInt(key,LOW);
    for(String name:names)scores.put(name,score(store.favor(profile,name)));
  }

  static long score(String value){
    String s=value.trim();
    if(FavorBook.maxed(s))return 100_000_000L;
    Matcher lv=LEVEL.matcher(s),xp=PROGRESS.matcher(s);
    // Unchecked new characters are displayed at level 1. A full experience
    // bar below level 10 is still a progress value within its current level.
    long level=lv.find()?Long.parseLong(lv.group(1)):1;
    long current=xp.find()?Long.parseLong(xp.group(1)):0;
    return level*10_000_000L+current;
  }

  @Override public int compare(String a,String b){
    if(order==ORIGINAL)return 0;
    int cmp=Long.compare(scores.get(a),scores.get(b));
    return order==HIGH?-cmp:cmp;
  }

  void choose(int which){
    order=which;
    store.prefs.edit().putInt(key,order).apply();
  }

  LinearLayout bar(Context ctx,boolean dark,Runnable changed){
    float d=ctx.getResources().getDisplayMetrics().density;
    int h=Math.round(38*d);
    LinearLayout row=new LinearLayout(ctx);
    row.setGravity(Gravity.CENTER_VERTICAL);
    TextView label=new TextView(ctx);
    label.setText("好感度");
    label.setTextSize(dark?12:13);
    label.setTextColor(dark?0xffc8e7dc:0xff496562);
    label.setGravity(Gravity.CENTER);
    row.addView(label,new LinearLayout.LayoutParams(Math.round((dark?48:64)*d),h));
    TextView[] choices=new TextView[OPTIONS.length];
    Runnable paint=()->{
      for(int j=0;j<choices.length;j++){
        boolean on=j==order;
        TextView item=choices[j];
        item.setSelected(on);
        item.setTextColor(on?0xffffffff:dark?0xffdcf5eb:0xff405b58);
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(8*d);
        bg.setColor(on?(dark?0xff327d6c:0xff196151):0);
        item.setBackground(bg);
      }
    };
    for(int i=0;i<choices.length;i++){
      int index=i;
      TextView item=choices[i]=new TextView(ctx);
      item.setGravity(Gravity.CENTER);
      item.setTextSize(dark?12:13);
      item.setSingleLine();
      item.setText(OPTIONS[i]);
      item.setContentDescription("好感度 · "+OPTIONS[i]);
      item.setOnClickListener(v->{choose(index);paint.run();changed.run();});
      row.addView(item,new LinearLayout.LayoutParams(0,h,1));
    }
    paint.run();
    return row;
  }
}
