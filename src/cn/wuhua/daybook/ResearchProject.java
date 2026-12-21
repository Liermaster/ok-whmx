package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.widget.*;
import java.util.*;
import org.json.*;

final class ResearchProject {
  static final String[] DEFAULT = {"太阳神鸟", "庞贝", "卷云金喇叭", "汉谟拉比法典", "洛神赋图", "凯尔特之书"};

  private static final String OLD_POMPEII = "虎贝";

  static String[] team(JSONObject profile) {
    String[] names = DEFAULT.clone();
    JSONArray saved = profile.optJSONArray("researchTeam");
    if (saved != null)
      for (int i = 0; i < names.length; i++) names[i] = saved.optString(i, names[i]);
    List<String> lineup = Arrays.asList(names);
    if (lineup.contains(OLD_POMPEII)) {
      for (int i = 0; i < names.length; i++) {
        if (!OLD_POMPEII.equals(names[i])) continue;
        if (!lineup.contains("庞贝")) names[i] = "庞贝";
        else {
          // The player may already have added the correctly spelled name in another slot.
          for (String candidate : DEFAULT)
            if (!lineup.contains(candidate)) {
              names[i] = candidate;
              break;
            }
        }
      }
      Store.put(profile, "researchTeam", new JSONArray(lineup));
    }
    return names;
  }

  static void draw(Main m) {
    m.heading(m.content, "金银纪行");
    m.content.addView(m.secondary("猼訑·噩魇 · 普通　/　初始方向　破军", 15));
    m.space(m.content, 8);
    m.content.addView(m.secondary("小憩 → 小憩 → 天敌 → 小憩 → 导入 → 恶徒 → 导入 → 天敌 → 恶徒 → 小憩 → 交换 → 首领", 14));
    m.space(m.content, 10);
    LinearLayout exchange=m.card(m.content), row=m.row(exchange);
    m.pad(row,14,10);
    boolean compare=m.p.optBoolean("researchCompareCards",false);
    m.stretch(row,m.text("第 11 站 · 自动择优置换奇策",15,true));
    Switch toggle=m.toggle("自动择优置换奇策",compare,on->WeeklyProject.save(m,"researchCompareCards",on));
    toggle.setEnabled(!m.active());row.addView(toggle);
    m.touchable(row,0,8,false,toggle::performClick);
    TextView note=m.secondary(compare?"核对清单后比较新旧奇策，保留受保护的破军奇策。":"直接放弃置换，保留现有奇策。",13);
    m.pad(note,14,8);exchange.addView(note);
    m.heading(m.content, "出战与导入顺序");
    LinearLayout slots = m.card(m.content);
    String[] team = team(m.p);
    for (int i = 0; i < team.length; i++) {
      final int slot = i;
      String label = i < 4 ? "初始器者 " + (i + 1) : i == 4 ? "第 5 节点导入" : "第 7 节点导入";
      m.option(slots, label, team[i], () -> choose(m, slot));
      if (i < 5) m.divider(slots);
    }
    m.space(m.content, 10);
    m.content.addView(m.secondary("使用当前游戏账号。每次启动执行一轮，可从游戏内悬浮菜单随时停止。", 13));
  }

  static void choose(Main m, int slot) {
    if (m.active()) {
      m.toast("请先停止执行再修改编队");
      return;
    }
    Set<String> names = new LinkedHashSet<>(Arrays.asList(DEFAULT));
    names.addAll(Arrays.asList(team(m.p)));
    for (int i = 0; i < m.people.length(); i++) {
      JSONObject row = m.people.optJSONObject(i);
      if (row != null && !row.optString("name").isEmpty()) names.add(row.optString("name"));
    }
    List<String> labels = new ArrayList<>(names);
    Collections.sort(labels);
    labels.add(0, "输入其他器者全名");
    List<String> people=new ArrayList<>(labels);
    people.set(0,"");
    m.selectPerson(
        "选择第 " + (slot + 1) + " 位器者",
        labels,people,
        i -> {
          if (i > 0) {
            save(m, slot, labels.get(i));
            return;
          }
          EditText input = new EditText(m);
          input.setSingleLine();
          input.setHint("游戏中显示的器者全名");
          new AlertDialog.Builder(m)
              .setTitle("器者全名")
              .setView(input)
              .setPositiveButton("保存", (d, b) -> save(m, slot, input.getText().toString().trim()))
              .setNegativeButton("取消", null)
              .show();
        });
  }

  static void save(Main m, int slot, String name) {
    if (OLD_POMPEII.equals(name)) name = "庞贝";
    if (name.isEmpty() || name.length() > 30) {
      m.toast("请填写器者全名");
      return;
    }
    String[] names = team(m.p);
    for (int i = 0; i < names.length; i++)
      if (i != slot && names[i].equals(name)) names[i] = names[slot];
    names[slot] = name;
    Store.put(m.p, "researchTeam", new JSONArray(Arrays.asList(names)));
    m.persist();
    m.redraw();
  }
}
