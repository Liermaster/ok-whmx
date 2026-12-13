package cn.wuhua.daybook;

import java.text.Normalizer;
import java.util.*;
import org.json.*;

final class StageCatalog {
  static final String[] LABELS = {"固定掉落", "随机掉落", "累计保底"};
  static final String[] SHORT = {"固定", "随机", "保底"};

  static String key(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFKC)
        .toLowerCase(Locale.ROOT)
        .replaceAll("[\\s·／/（）()\\-]+", "");
  }

  static final class Drop {
    final String name, label, family, amount;
    final int kind;

    Drop(String raw, int group) {
      kind = group;
      String[] parts = raw.trim().split("\\s*×\\s*", 2);
      name = parts[0].trim();
      amount = parts.length == 1 ? "" : parts[1].trim();
      int pos = name.indexOf('-');
      family = pos < 0 ? "" : name.substring(0, pos);
      label = pos < 0 ? name : name.substring(pos + 1);
    }

    String category() {
      if (!family.isEmpty()) return family;
      if (name.contains("核定牌")) return "职业核定牌";
      if (name.contains("资质证明")) return "资质证明";
      if (name.endsWith("涂料")) return "装备涂料";
      if (name.endsWith("社会指南") || name.endsWith("社会学")) return "器者经验";
      if (name.endsWith("拟态钢材")) return "拟态钢材";
      if (name.endsWith("制造申请")) return "制造申请";
      if (name.endsWith("模块")) return "模块";
      if (name.endsWith("晶石")) return "晶石";
      if (name.matches(".*·[凌耀炽盈]级")) return "装备";
      if (name.endsWith("币")) return "货币";
      return "其他";
    }

    String quantity() {
      return amount.isEmpty() ? "数量未核" : "×" + amount;
    }
  }

  static final class Stage {
    final int id, cost;
    final String name, scope, path, note;
    final List<Drop> drops = new ArrayList<>();

    Stage(int i, JSONArray row) {
      id = i;
      scope = row.optString(0);
      path = row.optString(1);
      name = row.optString(2);
      cost = row.optInt(3);
      note = row.optString(7);
      for (int kind = 0; kind < 3; kind++)
        for (String raw : row.optString(4 + kind).split("、")) {
          if (!raw.trim().isEmpty() && !raw.equals("—")) drops.add(new Drop(raw, kind));
        }
    }

    boolean inScope(int filter) {
      return filter == 0 || (filter == 1 ? scope.startsWith("常驻") : scope.equals("活动限时"));
    }

    String section() {
      String[] names = path.split("／");
      if (names.length < 2) return path;
      if ("执行".equals(names[0])) return names[1];
      return names[names.length - 1];
    }

    boolean matches(String query) {
      if (query.isEmpty()
          || key(name).contains(query)
          || key(path).contains(query)
          || key(scope).contains(query)) return true;
      for (Drop d : drops) if (key(d.name).contains(query)) return true;
      return false;
    }

    List<Drop> with(String name) {
      List<Drop> hits = new ArrayList<>();
      for (Drop d : drops) if (d.name.equals(name)) hits.add(d);
      return hits;
    }

    String preview(String query) { return preview(query, new Filter()); }

    String preview(String query, Filter extra) {
      LinkedHashSet<String> names = new LinkedHashSet<>();
      for (Drop d : drops) if (extra.accepts(d) && !query.isEmpty() && key(d.name).contains(query)) names.add(d.label);
      for (Drop d : drops) if (extra.accepts(d) && !d.family.isEmpty()) names.add(d.label);
      for (Drop d : drops) if (extra.accepts(d)) names.add(d.label);
      Iterator<String> it = names.iterator();
      if (!it.hasNext()) return "";
      String first = it.next();
      return it.hasNext() ? first + " · " + it.next() : first;
    }

    String place() {
      return path.replace("／", "  ›  ");
    }
  }

  static final class Filter {
    String path = "", cost = "", kind = "", category = "";

    void clear() { path = cost = kind = category = ""; }

    boolean accepts(Stage stage, int scope) {
      return stage.inScope(scope) && (path.isEmpty() || stage.path.equals(path))
          && (cost.isEmpty() || cost.equals(String.valueOf(stage.cost)));
    }

    boolean accepts(Drop drop) {
      return (kind.isEmpty() || kind.equals(SHORT[drop.kind]))
          && (category.isEmpty() || category.equals(drop.category()));
    }

    // A matching name, drop group and material family must refer to the same reward.
    boolean matches(Stage stage, String query, String material) {
      if (material == null && kind.isEmpty() && category.isEmpty()) return stage.matches(query);
      boolean stageHit = material == null && (query.isEmpty() || key(stage.name).contains(query)
          || key(stage.path).contains(query) || key(stage.scope).contains(query));
      for (Drop drop : stage.drops) {
        if (accepts(drop) && (material != null ? material.equals(drop.name)
            : stageHit || key(drop.name).contains(query))) return true;
      }
      return false;
    }
  }

  final List<Stage> stages = new ArrayList<>();

  StageCatalog(JSONArray rows) {
    for (int i = 0; i < rows.length(); i++) stages.add(new Stage(i, rows.optJSONArray(i)));
  }

  List<Stage> find(int filter, String raw, String material) {
    return find(filter, raw, material, new Filter());
  }

  List<Stage> find(int filter, String raw, String material, Filter extra) {
    List<Stage> list = new ArrayList<>();
    String q = key(raw);
    for (Stage s : stages)
      if (extra.accepts(s, filter) && extra.matches(s, q, material))
        list.add(s);
    return list;
  }

  static final class Material {
    final Drop item;
    int count;

    Material(Drop d) {
      item = d;
    }
  }

  List<Material> materials(int filter, String raw) {
    return materials(filter, raw, new Filter());
  }

  List<Material> materials(int filter, String raw, Filter extra) {
    Map<String, Material> counts = new LinkedHashMap<>();
    String q = key(raw);
    for (Stage s : stages)
      if (extra.accepts(s, filter)) {
        Set<String> seen = new HashSet<>();
        for (Drop d : s.drops)
          if (extra.accepts(d) && key(d.name).contains(q) && seen.add(d.name)) {
            Material m = counts.get(d.name);
            if (m == null) {
              m = new Material(d);
              counts.put(d.name, m);
            }
            m.count++;
          }
      }
    List<Material> out = new ArrayList<>(counts.values());
    java.text.Collator zh = java.text.Collator.getInstance(Locale.SIMPLIFIED_CHINESE);
    out.sort(
        (a, b) -> {
          boolean aExact = key(a.item.label).equals(q), bExact = key(b.item.label).equals(q);
          if (aExact != bExact) return aExact ? -1 : 1;
          int byCount = Integer.compare(b.count, a.count);
          return byCount != 0 ? byCount : zh.compare(a.item.label, b.item.label);
        });
    return out;
  }
}
