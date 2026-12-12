package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;
import java.util.List;

/** Resolve a training card from its printed name, then tap inside its artwork. */
final class SweepTarget {
  static String clean(String text) {
    return MenuText.clean(text).replace('粵','粤');
  }

  static Point training(List<Ocr.Word> words, String type, String number, String suffix,
                        boolean prep, float scaleY, int attempt) {
    boolean exam = type.endsWith("的进阶");
    String title = clean(type), shortTitle = title.replace("的进阶","").replace("共振场域","场域");
    String expected = Integer.toString(Integer.parseInt(number));
    Ocr.Word clipped = null, badge = null;
    java.util.Set<String> neighbors = new java.util.HashSet<>();
    for (Ocr.Word word : words) {
      String label = clean(word.text);
      int start = 0;
      while (start < label.length() && Character.isDigit(label.charAt(start))) start++;
      String digits = label.substring(0,start).replaceFirst("^0+(?!$)", "");
      String body = label.substring(start);
      if (body.startsWith(title) && body.length() == title.length()+1)
        neighbors.add(body);
      if (!digits.isEmpty() && !digits.equals(expected)) continue;
      // Book covers can contribute a few Latin letters to the end of the nameplate.
      if (!prep && !body.isEmpty() && body.charAt(body.length()-1)>='a' && body.charAt(body.length()-1)<='z')
        body=body.replaceFirst("[a-z]+$","");
      if (body.equals(title+suffix) || body.equals(shortTitle+suffix)
          || body.equals(title+number) || body.equals(shortTitle+number)
          || (!digits.isEmpty() && (body.equals(title) || body.equals(shortTitle))))
        return cardPoint(word.box, prep, exam, scaleY, attempt);
      if (!prep && exam) {
        // The sidebar can cover the first characters of the leftmost card.
        if (body.length() >= 2 && body.endsWith(suffix) && (title+suffix).endsWith(body))
          clipped = word;
        if (label.equals(number)) badge = word;
      }
    }
    if (neighbors.size() >= 2) {
      if (clipped != null) return cardPoint(clipped.box,false,true,scaleY,attempt);
      if (badge != null) return new Point(badge.box.centerX(),badge.box.centerY());
    }
    return null;
  }

  private static Point cardPoint(Rect label, boolean prep, boolean exam, float sy, int attempt) {
    int x = label.centerX(), y = label.centerY();
    // Cultivation cards print the name at the foot; exam cards print it at the top.
    if (!prep) y += Math.round((exam ? 1 : -1) * (attempt % 2 == 0 ? 48 : 27) * sy);
    return new Point(x,y);
  }
}
