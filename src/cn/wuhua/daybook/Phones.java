package cn.wuhua.daybook;

import java.text.Normalizer;
import java.util.regex.Pattern;

final class Phones {
  private static final Pattern FULL = Pattern.compile("1[3-9][0-9]{9}");
  private static final Pattern MASK = Pattern.compile("1[3-9][0-9][*]{4}[0-9]{4}");

  private static final Pattern INTERNATIONAL = Pattern.compile("\\+[1-9][0-9]{7,14}");
  private static final Pattern INTERNATIONAL_MASK =
      Pattern.compile("\\+[1-9][0-9]{2,7}\\*{2,8}[0-9]{4}");

  static String token(String raw) {
    String s =
        Normalizer.normalize(raw == null ? "" : raw, Normalizer.Form.NFKC)
            .replaceAll("[\\s\\p{Z}\\-()]", "")
            .replace('•', '*')
            .replace('●', '*')
            .replace('×', '*');
    if (s.startsWith("00")) s = "+" + s.substring(2);
    if (s.startsWith("+86")) s = s.substring(3);
    else if (s.startsWith("86") && s.length() == 13) s = s.substring(2);
    return FULL.matcher(s).matches()
            || MASK.matcher(s).matches()
            || INTERNATIONAL.matcher(s).matches()
            || (s.length() <= 16 && INTERNATIONAL_MASK.matcher(s).matches())
        ? s
        : "";
  }

  static String full(String raw) {
    String s = token(raw);
    return s.contains("*") ? "" : s;
  }

  static String mask(String raw) {
    String s = full(raw);
    if (s.isEmpty()) return "";
    int prefix = s.startsWith("+") ? 4 : 3;
    StringBuilder out = new StringBuilder(s.substring(0, prefix));
    for (int i = prefix; i < s.length() - 4; i++) out.append('*');
    return out.append(s.substring(s.length() - 4)).toString();
  }

  static boolean matches(String full, String displayed) {
    if (full.isEmpty() || full.length() != displayed.length()) return false;
    if (full.equals(displayed)) return true;
    if (token(displayed).isEmpty() || !displayed.contains("*")) return false;
    for (int i = 0; i < full.length(); i++)
      if (displayed.charAt(i) != '*' && displayed.charAt(i) != full.charAt(i)) return false;
    return true;
  }

  static String labelToken(String raw) {
    return token(raw.replaceFirst("^(?:绑定手机(?:号(?:码)?)?|手机号码|手机号|通行证账号|登录账号)[\\s：:]*", ""));
  }
}
