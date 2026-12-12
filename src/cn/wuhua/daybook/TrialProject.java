package cn.wuhua.daybook;

import android.widget.*;
import java.util.*;
import org.json.*;

/** One ordered roster for both sides. The game sorts the bench independently. */
final class TrialProject {
  static final String[] DEFAULT = {
    "刻本山海经","青瓷莲花尊","错金博山炉","太阳神鸟","天王石刻","凯尔特之书",
    "曾侯乙编钟","银摩竭","李小孩项链","汉谟拉比法典","兔形陶埙","洛神赋图"
  };
  static final String[] FIELDS = {"杏林春满","金戈铁马","滔滔不绝","共逐天禄"};

  static void setRole(Main m,String name){
    if(!editable(m))return;
    new android.app.AlertDialog.Builder(m)
        .setTitle(name+" · 试炼补位定位")
        .setSingleChoiceItems(TrialRole.LABELS,TrialRole.get(m.p,name).ordinal(),(dialog,i)->{
          dialog.dismiss();
          if(!editable(m))return;
          TrialRole.values()[i].save(m.p,name);
          m.persist();m.redraw();
        })
        .setNegativeButton("取消",null).show();
  }

  // Migrate only the exact, unedited previous preset. Later manual choices must stick.
  static void upgradeRoster(JSONObject p) {
    if (p.optInt("trialRosterVersion",0)>=1) return;
    JSONArray old=p.optJSONArray("trialTeam");
    if(old!=null && old.length()==12){
      String[] previous=DEFAULT.clone();
      previous[9]="幻戏图";
      if(Arrays.equals(team(p),previous))p.remove("trialTeam");
    }
    Store.put(p,"trialRosterVersion",1);
  }

  static String[] team(JSONObject p) {
    JSONArray a = p.optJSONArray("trialTeam");
    if (a == null) return DEFAULT.clone();
    String[] names = new String[12];
    for (int i=0;i<12;i++) names[i]=a.optString(i,"").trim();
    return names;
  }

  static int field(JSONObject p, int side) {
    return p.optInt(side == 0 ? "trialLeft" : "trialRight", 2);
  }

  static void validate(JSONObject p) throws Exception {
    if (!TrialSchedule.valid(TrialSchedule.read(p)) || !TrialSchedule.allowed(TrialSchedule.sidePlan(p,0)) || !TrialSchedule.allowed(TrialSchedule.sidePlan(p,1)))
      throw new Exception("请检查左右关卡分配，每队应打 1 至 3 关");
    Set<String> used = new HashSet<>();
    for (String name : team(p))
      if (name.isEmpty() || !used.add(name)) throw new Exception("请在自动试炼中选好 12 位不同的器者");
    for (int i=0;i<2;i++)
      if (field(p,i)<0 || field(p,i)>=FIELDS.length) throw new Exception("请重新选择试炼场域");
  }

  // Resolve moves as swaps so other positions and user-added characters survive.
  static String[] defaultsFor(JSONObject p,int group){
    String[] next=team(p);
    for(int i=group*6;i<group*6+6;i++){
      int previous=Arrays.asList(next).indexOf(DEFAULT[i]);
      if(previous>=0)next[previous]=next[i];
      next[i]=DEFAULT[i];
    }
    return next;
  }

  static void applyDefaults(JSONObject p,int group){
    Store.put(p,"trialTeam",new JSONArray(Arrays.asList(defaultsFor(p,group))));
    for(int i=group*6;i<group*6+6;i++)TrialRole.clear(p,DEFAULT[i]);
  }

  private static void restore(Main m,int group){
    if(!editable(m))return;
    String[] current=team(m.p),next=defaultsFor(m.p,group);
    List<String> moves=new ArrayList<>();
    for(int i=0;i<12;i++)if(i/6!=group&&!current[i].equals(next[i]))
      moves.add("第 "+(i%6+1)+" 位　"+current[i]+" → "+next[i]);
    Runnable save=()->{
      if(!editable(m))return;
      applyDefaults(m.p,group);
      m.persist();m.redraw();
      m.toast((group==0?"一队":"二队")+"已使用默认编队");
    };
    if(moves.isEmpty()){save.run();return;}
    new android.app.AlertDialog.Builder(m)
        .setTitle("需要与"+(group==0?"二队":"一队")+"互换器者")
        .setMessage(String.join("\n",moves))
        .setNegativeButton("取消",null)
        .setPositiveButton("互换并恢复",(d,w)->save.run()).show();
  }

  private static void teamHeading(Main m,int group){
    String team=group==0?"一队":"二队";
    m.space(m.content,12);
    LinearLayout header=m.row(m.content);
    TextView title=m.text(TrialSchedule.TEAMS[group],16,true);
    header.addView(title,m.lp(-2,-2));
    TextView button=m.text("使用默认编队",13,true);
    button.setContentDescription(team+"使用默认编队");
    button.setGravity(android.view.Gravity.CENTER);
    button.setTextColor(m.green);
    m.pad(button,10,0);
    m.touchable(button,m.soft,8,false,()->restore(m,group));
    LinearLayout.LayoutParams params=m.lp(-2,36);
    params.leftMargin=m.dp(10);
    header.addView(button,params);
    m.space(m.content,7);
  }

  static void draw(Main m) {
    m.heading(m.content, "试炼 · 左侧 → 右侧");
    m.space(m.content,12);
    LinearLayout fields=m.card(m.content);
    for (int side=0;side<2;side++) {
      final int k=side;
      int f=field(m.p,k);
      String label=side==0?"左侧场域":"右侧场域";
      if (side>0) m.divider(fields);
      m.option(fields,label,f>=0 && f<FIELDS.length ? FIELDS[f]:"请选择",()-> {
        if (!editable(m)) return;
        m.select(label, Arrays.asList(FIELDS), n -> {
          Store.put(m.p, k==0 ? "trialLeft":"trialRight", n);
          m.persist(); m.redraw();
        });
      });
      String which=k==0?"左侧":"右侧";
      m.divider(fields);
      m.option(fields,which+"打到",TrialSchedule.limit(m.p,k)==4?"第 4 关后退出":"第 5 关",()->
        m.select(which+"结束关卡",Arrays.asList("第 4 关后退出","第 5 关"),n->WeeklyProject.save(m,"trialFour"+k,n==0)));
      m.divider(fields);
      m.option(fields,which+"关卡分配",TrialSchedule.stages(m.p,k),()->TrialSchedule.edit(m,k));
    }
    String[] names=team(m.p);
    for(int group=0;group<2;group++){
      teamHeading(m,group);
      LinearLayout list=m.card(m.content);
      for(int i=0;i<6;i++){
        int slot=group*6+i;
        if(i!=0)m.divider(list);
        LinearLayout row=m.row(list);
        m.pad(row,14,5);
        TextView title=m.text((i+1)+"　"+names[slot],15,true);
        title.setMinimumHeight(m.dp(40));
        m.stretch(row,title);
        m.touchable(row,0,8,false,()->choose(m,slot));
        TrialRole role=TrialRole.get(m.p,names[slot]);
        TextView badge=m.text(role.label,13,true);
        badge.setTextColor(role.color);
        badge.setGravity(android.view.Gravity.CENTER);
        badge.setContentDescription(names[slot]+" · "+badge.getText()+"，修改补位定位");
        m.touchable(badge,role.background,8,false,()->setRole(m,names[slot]));
        row.addView(badge,m.lp(58,34));
      }
    }
    m.space(m.content,12);
    m.content.addView(m.action("恢复默认两队",0,false,()->{
      if (!editable(m)) return;
      m.p.remove("trialTeam"); TrialRole.clear(m.p,null); m.persist(); m.redraw();
    }));
  }

  private static boolean editable(Main m) {
    if (!m.active()) return true;
    m.toast("请先停止执行再修改试炼方案");
    return false;
  }

  private static void choose(Main m,int slot) {
    if (!editable(m)) return;
    String[] names=team(m.p);
    Set<String> all=new LinkedHashSet<>(Arrays.asList(names));
    all.addAll(Arrays.asList(DEFAULT));
    for(int i=0;i<m.people.length();i++){
      JSONObject row=m.people.optJSONObject(i);
      if(row!=null && !row.optString("name").isEmpty()) all.add(row.optString("name"));
    }
    List<String> values=new ArrayList<>(all), labels=new ArrayList<>();
    for(String name:values) {
      int i=Arrays.asList(names).indexOf(name);
      labels.add(i<0?name:name+"  ·  "+(i<6?"一队":"二队")+(i%6+1));
    }
    m.selectPerson("选择第 "+(slot%6+1)+" 位器者",labels,values,n->{
      if(!editable(m))return;
      int from=Arrays.asList(names).indexOf(values.get(n));
      if(from>=0)names[from]=names[slot];
      names[slot]=values.get(n);
      Store.put(m.p,"trialTeam",new JSONArray(Arrays.asList(names)));
      m.persist();m.redraw();
    });
  }
}
