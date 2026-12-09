package cn.wuhua.daybook;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import org.json.*;

final class RoomPictures {
  static android.content.SharedPreferences db(Context c) {
    return c.getSharedPreferences("roomPictures", 0);
  }

  static JSONArray rows(Context c, String name) throws JSONException {
    return new JSONArray(db(c).getString(name, "[]"));
  }

  static JSONArray all(Context c, JSONObject original, String who) throws JSONException {
    JSONArray out = new JSONArray(), base = original.optJSONArray(who);
    if (base != null) for (int i = 0; i < base.length(); i++) out.put(base.get(i));
    JSONArray added = rows(c, who);
    for (int i = 0; i < added.length(); i++) out.put(added.get(i));
    return out;
  }

  static int colorBin(float[] hsv) {
    return hsv[1] > .28f && hsv[2] > .18f
        ? (int) (hsv[0] * 16 / 360) % 16
        : 16 + Math.min(3, (int) (hsv[2] * 4));
  }

  static JSONArray colors(Bitmap img) throws IOException {
    int[] hist = new int[20];
    float[] hsv = new float[3];
    int count = 0;
    for (int y = 0; y < img.getHeight(); y++)
      for (int x = 0; x < img.getWidth(); x++) {
        int p = img.getPixel(x, y);
        if (Color.alpha(p) < 100) continue;
        Color.colorToHSV(p, hsv);
        hist[colorBin(hsv)]++;
        count++;
      }
    if (count < 16) throw new IOException("图片没有足够的可见人物像素");
    JSONArray result = new JSONArray();
    for (int v : hist) result.put((int) Math.round(1000.0 * v / count));
    return result;
  }

  static File file(Context c, String id) {
    return new File(new File(c.getFilesDir(), "room-pictures"), UUID.fromString(id) + ".png");
  }

  static synchronized void add(Store store, String who, String skin, Uri uri) throws Exception {
    if (!PublicUpdates.name(who) || skin.trim().isEmpty() || skin.length() > 50)
      throw new IOException("请填写器者名和衣装名");
    Context c = store.context;
    Bitmap img =
        ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(c.getContentResolver(), uri),
            (d, i, s) -> {
              int w = i.getSize().getWidth(), h = i.getSize().getHeight();
              double scale = Math.min(1, 512.0 / Math.max(w, h));
              d.setTargetSize(Math.max(1, (int) (w * scale)), Math.max(1, (int) (h * scale)));
              d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
    String id = UUID.randomUUID().toString();
    File dest = file(c, id);
    boolean saved = false;
    try {
      JSONObject entry =
          new JSONObject()
              .put("skin", skin.trim())
              .put("local", id)
              .put("note", "本机导入的小人图")
              .put("colors", colors(img));
      if (!dest.getParentFile().isDirectory() && !dest.getParentFile().mkdirs())
        throw new IOException("创建图片目录失败");
      try (OutputStream out = new FileOutputStream(dest)) {
        if (!img.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("保存图片失败");
      }
      JSONArray list = rows(c, who);
      list.put(entry);
      Discovery.recordRole(store, who, "本机导入的小人图");
      if (!db(c).edit().putString(who, list.toString()).commit()) throw new IOException("保存衣装资料失败");
      saved = true;
    } finally {
      img.recycle();
      if (!saved) dest.delete();
    }
  }

  static synchronized void remove(Context c, String who, String id) throws Exception {
    JSONArray before = rows(c, who), after = new JSONArray();
    for (int i = 0; i < before.length(); i++)
      if (!id.equals(before.getJSONObject(i).getString("local"))) after.put(before.get(i));
    if (db(c).edit().putString(who, after.toString()).commit()) file(c, id).delete();
  }
}
