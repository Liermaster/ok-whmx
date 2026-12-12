package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

final class Professions {
  static final String ALL="全部", UNKNOWN="未分类";
  static final List<String> JOBS=Arrays.asList("宿卫","轻锐","远击","构术","战略");

  static final List<String> RANKS=Arrays.asList("特出","优异","新生");
  static Map<String,String> ranks(JSONArray people, JSONObject catalog){
    Map<String,String> ranks=new HashMap<>();
    for(int i=0;i<people.length();i++){
      JSONObject role=people.optJSONObject(i);
      if(role==null)continue;
      String name=role.optString("name");
      String grade=role.optString("rank",role.optString("rarity"));
      if(!RANKS.contains(grade))grade=catalog.optString(name);
      ranks.put(name,RANKS.contains(grade)?grade:UNKNOWN);
    }
    return ranks;
  }

  static String valid(String job){return JOBS.contains(job)?job:UNKNOWN;}

  static Map<String,String> index(JSONArray people){
    Map<String,String> jobs=new HashMap<>();
    for(int i=0;i<people.length();i++){
      JSONObject p=people.optJSONObject(i);
      if(p!=null)jobs.put(p.optString("name"),valid(p.optString("profession")));
    }
    return jobs;
  }

  static boolean matches(Map<String,String> jobs,String name,String filter){
    return ALL.equals(filter)||filter.equals(jobs.getOrDefault(name,UNKNOWN));
  }

  // Keep the selected category and text search independent. The caller maps
  // filtered positions back to the original list (including roster annotations).
  static View tabs(Context ctx,boolean dark,Consumer<String> changed){
    return tabs(ctx,dark,"职业",JOBS,changed);
  }

  static View tabs(Context ctx,boolean dark,String title,List<String> values,Consumer<String> changed){
    float density=ctx.getResources().getDisplayMetrics().density;
    HorizontalScrollView scroll=new HorizontalScrollView(ctx);
    scroll.setFillViewport(true);
    LinearLayout row=new LinearLayout(ctx);
    scroll.addView(row);
    List<String> choices=new ArrayList<>(values);
    choices.add(0,ALL);choices.add(UNKNOWN);
    for(String choice:choices){
      TextView item=new TextView(ctx);
      item.setText(ALL.equals(choice)?"全"+title:choice);item.setTextSize(13);item.setSingleLine();
      item.setGravity(Gravity.CENTER);
      int pad=Math.round((dark?8:6)*density);
      item.setPadding(pad,0,pad,0);
      item.setContentDescription(title+" · "+choice);
      row.addView(item,new LinearLayout.LayoutParams(-2,Math.round(38*density),1));
      item.setOnClickListener(v->{
        for(int i=0;i<row.getChildCount();i++){
          TextView t=(TextView)row.getChildAt(i);
          boolean on=t==item;
          t.setSelected(on);
          t.setTextColor(on?0xffffffff:dark?0xffdcf5eb:0xff405b58);
          GradientDrawable bg=new GradientDrawable();
          bg.setCornerRadius(8*density);
          bg.setColor(on?(dark?0xff327d6c:0xff196151):0);
          t.setBackground(bg);
        }
        changed.accept(choice);
      });
    }
    row.getChildAt(0).performClick();
    return scroll;
  }
}
