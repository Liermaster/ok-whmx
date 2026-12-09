package cn.wuhua.daybook;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Match OCR from a known navigation area against its possible game labels. */
final class MenuText {
  private static final Pattern PART = Pattern.compile("[0-9]+|[A-Za-z]+|[Ⅰ-Ⅻ]+");
  private static final Pattern SEPARATORS = Pattern.compile("[\\s·•.：:（）()，,。…｜|_—/-]");
  private static final int NO = 99;

  static String clean(String s) {
    return SEPARATORS
        .matcher(Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT))
        .replaceAll("");
  }

  private static List<String> identifiers(String raw) {
    Matcher m = PART.matcher(Normalizer.normalize(raw, Normalizer.Form.NFKC));
    ArrayList<String> out = new ArrayList<>();
    while (m.find()) out.add(m.group().toLowerCase(Locale.ROOT));
    return out;
  }

  static int cost(String seen, String label) {
    if (!identifiers(seen).equals(identifiers(label))) return NO;
    String a = clean(seen), b = clean(label);
    if (b.isEmpty()) return NO;
    if (a.equals(b)) return 0;
    if (a.isEmpty() || Math.abs(a.length() - b.length()) > 1) return NO;
    if (a.length() == b.length()) {
      int at = 0;
      while (a.charAt(at) == b.charAt(at)) at++;
      if (!a.regionMatches(at + 1, b, at + 1, a.length() - at - 1)) return NO;
      if (!han(a.charAt(at)) || !han(b.charAt(at))) return NO;
      if (b.length() >= 4 && hanCount(b) >= 3) return 1;
      if (hanCount(b) >= 2)
        for (String group :
            new String[] {
              "灵霊靈", "波玻坡", "兴興", "训訓川", "勤勒", "室宝", "遣遺遗", "芷芝", "周週", "征徵", "厅廳", "务務", "茶荼", "亭亨"
            }) if (group.indexOf(a.charAt(at)) >= 0 && group.indexOf(b.charAt(at)) >= 0) return 1;
      return NO;
    }
    if (hanCount(b) < 4) return NO;
    String longer = a.length() > b.length() ? a : b, shorter = a.length() > b.length() ? b : a;
    int i = 0;
    while (i < shorter.length() && longer.charAt(i) == shorter.charAt(i)) i++;
    return han(longer.charAt(i)) && longer.regionMatches(i + 1, shorter, i, shorter.length() - i)
        ? 1
        : NO;
  }

  private static boolean han(char c) {
    return Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN;
  }

  private static int hanCount(String s) {
    int n = 0;
    for (int i = 0; i < s.length(); i++) if (han(s.charAt(i))) n++;
    return n;
  }

  static String resolve(String seen, Collection<String> labels) {
    int best = NO;
    String found = "";
    for (String label : labels) {
      int score = cost(seen, label);
      if (score == NO) continue;
      if (score < best) {
        best = score;
        found = label;
      } else if (score == best && !label.equals(found)) found = "";
    }
    return found;
  }

  static Ocr.Word word(List<Ocr.Word> words, String target, Collection<String> labels) {
    int best = NO;
    Ocr.Word result = null;
    for (Ocr.Word w : words) {
      int score = cost(w.text, target);
      if (score == NO || score > best || !target.equals(resolve(w.text, labels))) continue;
      if (score == best) {
        result = null;
        continue;
      }
      best = score;
      result = w;
    }
    return result;
  }
}
