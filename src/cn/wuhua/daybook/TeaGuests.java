package cn.wuhua.daybook;

import android.content.SharedPreferences;
import android.graphics.Point;
import java.util.Arrays;
import org.json.*;

/** Rank guests by the chibi below the bubble. The invitation card remains the identity check. */
final class TeaGuests {
  private final SharedPreferences prefs;
  private final String key;
  private final JSONArray recorded, learned;

  TeaGuests(Runner r, String name) throws Exception {
    prefs = r.svc.getSharedPreferences("teaGuestLooks", 0);
    key = r.p.optString("pkg") + "/" + r.p.optString("phone") + "/" + name;
    recorded = r.store.asset("tea-guest-samples.json").optJSONArray(name);
    learned = new JSONArray(prefs.getString(key, "[]"));
  }

  static int[] sample(int[] pixels, Point bubble) {
    return sample(pixels,bubble,1f,1f);
  }

  static int[] sample(int[] pixels,Point bubble,float sx,float sy) {
    int[] out = new int[12];
    int i = 0;
    for (int dy : new int[]{23,39,55,72}) for (int dx : new int[]{-59,-44,-29}) {
      int x = Math.max(4, Math.min(1275, bubble.x + Math.round(dx*sx)));
      int y = Math.max(4, Math.min(715, bubble.y + Math.round(dy*sy)));
      int red = 0, green = 0, blue = 0;
      for (int a = -4; a <= 4; a += 4) for (int b = -4; b <= 4; b += 4) {
        int c = pixels[(y+Math.round(b*sy))*1280+x+Math.round(a*sx)];
        red += c >> 16 & 255; green += c >> 8 & 255; blue += c & 255;
      }
      out[i++] = red / 9 << 16 | green / 9 << 8 | blue / 9;
    }
    return out;
  }

  private static int distance(int[] sample, JSONArray rows) {
    int best = 255;
    for (int i = 0; rows != null && i < rows.length(); i++) {
      JSONArray row = rows.optJSONArray(i);
      if (row == null || row.length() != sample.length) continue;
      int[] errors = new int[sample.length];
      for (int k = 0; k < errors.length; k++) {
        int other = row.optInt(k), c = sample[k];
        errors[k] = Math.abs((c >> 16) - (other >> 16))
            + Math.abs((c >> 8 & 255) - (other >> 8 & 255))
            + Math.abs((c & 255) - (other & 255));
      }
      Arrays.sort(errors);
      int sum = 0; // The edge of a moving chibi sometimes includes another guest or furniture.
      for (int k = 0; k < 10; k++) sum += errors[k];
      best = Math.min(best, sum / 30);
    }
    return best;
  }

  boolean known(){return learned.length()>0||recorded!=null&&recorded.length()>0;}

  double score(int[] sample) {
    return Math.max(0, 1 - Math.min(distance(sample, recorded), distance(sample, learned)) / 57.0);
  }

  void remember(int[] sample) throws JSONException {
    if (distance(sample, learned) < 8) return;
    if (learned.length() >= 4) learned.remove(0);
    JSONArray row = new JSONArray();
    for (int color : sample) row.put(color);
    learned.put(row);
    prefs.edit().putString(key, learned.toString()).apply();
  }
}
