package cn.wuhua.daybook;

import android.graphics.Rect;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

final class CoinDetail {
  static final Rect PANEL = new Rect(12, 18, 1268, 695);
  private static final Pattern OWNED =
      Pattern.compile("^(?:当前持有|已持有|持有|已拥有|拥有|现有|已有|库存)(?:数量|数目|总量|数|量)?[:：]?\\s*(.*)$");

  static boolean currency(String name) {
    return "冬谷币".equals(name) || "冬菇奖章".equals(name);
  }

  static String clean(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFKC).replaceAll("\\s+", "");
  }

  static String integer(String raw) {
    String q = Stock.quantity(raw);
    return q.matches("[0-9]+") ? q : "";
  }

  // Abbreviated game balances can be rounded or truncated. They are only a cross-check.
  static boolean compatible(String grid, String exact) {
    if (exact.isEmpty()) return false;
    if (grid.isEmpty()) return true;
    if (!grid.endsWith("万") && !grid.endsWith("亿")) return grid.equals(exact);
    BigDecimal compact = new BigDecimal(grid.substring(0, grid.length() - 1));
    int factor = grid.endsWith("万") ? 4 : 8;
    BigDecimal scaled = new BigDecimal(exact).movePointLeft(factor);
    return scaled.setScale(compact.scale(), RoundingMode.DOWN).compareTo(compact) == 0
        || scaled.setScale(compact.scale(), RoundingMode.HALF_UP).compareTo(compact) == 0;
  }

  static boolean beside(Ocr.Word label, Ocr.Word number) {
    int dy = Math.abs(label.box.centerY() - number.box.centerY());
    int dx = number.box.left - label.box.right;
    return dy <= Math.max(8, (label.box.height() + number.box.height()) / 4)
        && number.box.centerX() > label.box.centerX()
        && dx >= -32
        && dx <= 180;
  }

  static boolean titled(List<Ocr.Word> words, String name) {
    for (Ocr.Word w : words) {
      String s = clean(w.text);
      if (s.equals(name)
          || s.matches(Pattern.quote(name) + "[×xX].+")
          || (s.startsWith(name) && OWNED.matcher(s.substring(name.length())).matches()))
        return true;
    }
    return false;
  }

  static String read(List<Ocr.Word> words, String name, String grid) {
    if (!titled(words, name)) return "";
    Set<String> choices = new HashSet<>();
    for (Ocr.Word w : words) {
      String s = clean(w.text);
      Matcher m = OWNED.matcher(s.startsWith(name) ? s.substring(name.length()) : s);
      if (m.matches()) {
        if (!m.group(1).isEmpty()) add(choices, m.group(1));
        else for (Ocr.Word value : words) if (beside(w, value)) add(choices, clean(value.text));
      } else if (s.matches(Pattern.quote(name) + "[×xX].+")) {
        add(choices, s.substring(name.length()));
      } else if (s.equals(name)) {
        for (Ocr.Word value : words)
          if (beside(w, value) && clean(value.text).matches("[×xX].+"))
            add(choices, clean(value.text));
      }
    }
    if (choices.size() != 1) return "";
    String value = choices.iterator().next();
    return compatible(grid, value) ? value : "";
  }

  private static void add(Set<String> choices, String s) {
    String n = integer(s);
    if (!n.isEmpty()) choices.add(n);
  }
}
