package cn.wuhua.daybook;

import android.graphics.*;
import java.io.InputStream;
import org.json.*;

final class ResearchCards {
  final ResearchScreen s;
  final JSONArray catalog;

  ResearchCards(ResearchScreen screen) throws Exception {
    s = screen;
    try (InputStream in = s.v.ctx.getAssets().open("research/cards.json")) {
      catalog = new JSONArray(Store.read(in));
    }
  }

  int value(String title, String effect) throws Exception {
    String name = Vision.norm(title);
    if (name.contains("破军")) return 300;
    int value = 0;
    for (int j = 0; j < catalog.length(); j++) {
      JSONArray item = catalog.getJSONArray(j);
      String group = item.getString(0), card = item.getString(1);
      if (!name.endsWith(card)) continue;
      if (name.contains(group)) return item.getInt(2);
      // Both 蓄锐 and 破军 have a card named 奇谋成册.
      if (card.equals("奇谋成册")) value = 200;
      else value = item.getInt(2);
    }
    if (value > 0) return value;
    if (effect.matches(".*(造成的?伤害提高|攻击力提高|暴击率增加|暴击伤害提高|额外造成|目标受到的伤害提高).*")) return 200;
    return 100;
  }

  int read(int x, int nameY, int halfWidth, boolean draft) throws Exception {
    if (draft && s.score("pojunBadge", x - 946, 0, 6) >= .77) return 300;
    Rect strip =
        new Rect(Math.max(0, x - halfWidth), nameY - 19, Math.min(1280, x + halfWidth), nameY + 20);
    String title = s.line(strip);
    int rank = value(title, "");
    if (rank > 100) return rank;
    StringBuilder read = new StringBuilder();
    for (Ocr.Word w : s.v.words(strip)) read.append(w.text);
    rank = value(read.toString(), "");
    if (rank > 100) return rank;
    Rect body = new Rect(strip.left, nameY + 20, strip.right, Math.min(650, nameY + 155));
    StringBuilder effect = new StringBuilder();
    for (Ocr.Word w : s.v.words(body)) effect.append(w.text);
    return value(title + read, effect.toString());
  }

  int draft() throws Exception {
    int[] centers = {335, 640, 945};
    for (int x : centers) if (s.score("pojunBadge", x - 946, 0, 5) >= .77) return x;
    int best = -1, selected = centers[0];
    for (int x : centers) {
      int rank = read(x, 350, 117, true);
      if (rank > best) {
        best = rank;
        selected = x;
      }
      if (rank == 300) break;
    }
    return selected;
  }
}
