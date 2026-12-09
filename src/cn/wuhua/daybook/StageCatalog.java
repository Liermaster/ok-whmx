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

    String preview(String query) {
      LinkedHashSet<String> names = new LinkedHashSet<>();
      for (Drop d : drops) if (!query.isEmpty() && key(d.name).contains(query)) names.add(d.label);
      for (Drop d : drops) if (!d.family.isEmpty()) names.add(d.label);
      for (Drop d : drops) names.add(d.label);
      Iterator<String> it = names.iterator();
      if (!it.hasNext()) return "";
      String first = it.next();
      return it.hasNext() ? first + " · " + it.next() : first;
    }

    String place() {
      return path.replace("／", "  ›  ");
    }
  }

  final List<Stage> stages = new ArrayList<>();

  StageCatalog(JSONArray rows) {
    for (int i = 0; i < rows.length(); i++) stages.add(new Stage(i, rows.optJSONArray(i)));
  }

  List<Stage> find(int filter, String raw, String material) {
    List<Stage> list = new ArrayList<>();
    String q = key(raw);
    for (Stage s : stages)
      if (s.inScope(filter) && (material == null ? s.matches(q) : !s.with(material).isEmpty()))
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
    Map<String, Material> counts = new LinkedHashMap<>();
    String q = key(raw);
    for (Stage s : stages)
      if (s.inScope(filter)) {
        Set<String> seen = new HashSet<>();
        for (Drop d : s.drops)
          if (key(d.name).contains(q) && seen.add(d.name)) {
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
