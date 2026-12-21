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
    JSONObject note = Discovery.layer(new Store(c), "teaNotes").optJSONObject(who);
    if (note != null && note.optJSONObject("sprite") != null) out.put(note.getJSONObject("sprite"));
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
    saveSkin(store,who,skin,uri,null,true);
  }

  static Bitmap decode(Context c, Uri uri, RectF crop, int limit) throws IOException {
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(),uri),(decoder,info,source)-> {
      int w=info.getSize().getWidth(), h=info.getSize().getHeight();
      double scale=Math.min(1.0,limit/(double)Math.max(w,h));
      w=Math.max(1,(int)(w*scale)); h=Math.max(1,(int)(h*scale));
      decoder.setTargetSize(w,h);
      if (crop!=null) decoder.setCrop(new Rect(Math.max(0,(int)(w*crop.left)),Math.max(0,(int)(h*crop.top)),
          Math.min(w,(int)Math.ceil(w*crop.right)),Math.min(h,(int)Math.ceil(h*crop.bottom))));
      decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
    });
  }

  private static JSONObject saveImage(Context c, Uri uri, RectF crop, boolean sprite, String skin) throws Exception {
    return saveBitmap(c,decode(c,uri,crop,1536),sprite,skin);
  }
  static synchronized boolean scanned(Store store,String name,String skin,Bitmap img)throws Exception{
    Context c=store.context;
    JSONArray list=rows(c,name);
    for(int i=0;i<list.length();i++)if(skin.equals(list.optJSONObject(i).optString("skin"))){
      img.recycle();return false;
    }
    JSONObject row=saveBitmap(c,img,true,skin);
    row.put("note","游戏内预览");
    if(!db(c).edit().putString(name,list.put(row).toString()).commit()){
      file(c,row.getString("local")).delete();throw new IOException("保存衣装失败");
    }
    return true;
  }
  private static JSONObject saveBitmap(Context c,Bitmap img,boolean sprite,String skin)throws Exception {
    String id=UUID.randomUUID().toString();
    File dest=file(c,id);
    boolean saved=false;
    try {
      JSONObject row=new JSONObject().put("local",id);
      if (sprite) row.put("skin",skin).put("note","本机导入的小人图").put("colors",colors(img)).putOpt("head",SpriteHint.sample(img)).putOpt("body",SpriteHint.body(img));
      if (!dest.getParentFile().isDirectory() && !dest.getParentFile().mkdirs()) throw new IOException("创建图片目录失败");
      try(OutputStream out=new FileOutputStream(dest)) {
        if (!img.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException("保存图片失败");
      }
      saved=true;
      return row;
    } finally {img.recycle(); if (!saved) dest.delete();}
  }

  static synchronized void addSkin(Store store,String who,String skin,Uri uri,RectF crop) throws Exception {
    saveSkin(store,who,skin,uri,crop,false);
  }

  private static boolean hasRole(Store store,String name) throws Exception {
    JSONArray roles=new GameData(store).people;
    for(int i=0;i<roles.length();i++) if(roles.getJSONObject(i).getString("name").equals(name)) return true;
    return false;
  }

  private static void saveSkin(Store store,String who,String skin,Uri uri,RectF crop,boolean allowNew) throws Exception {
    if (!PublicUpdates.name(who) || skin.trim().isEmpty() || skin.length()>50) throw new IOException("请填写器者名和衣装名");
    if(!allowNew && !hasRole(store,who)) throw new IOException("请先选择已有角色");
    Context c=store.context;
    JSONObject entry=saveImage(c,uri,crop,true,skin.trim());
    try {
      JSONArray list=rows(c,who);
      list.put(entry);
      if(allowNew) Discovery.recordRole(store,who,"本机导入的小人图");
      if (!db(c).edit().putString(who,list.toString()).commit()) throw new IOException("保存衣装资料失败");
    } catch(Exception e){file(c,entry.getString("local")).delete();throw e;}
  }

  static synchronized void saveRole(Store store,JSONObject note,boolean create,Uri portrait,Uri sprite,RectF crop) throws Exception {
    Context c=store.context;
    String who=note.getString("name");
    JSONObject notes=Discovery.layer(store,"teaNotes"), old=notes.optJSONObject(who);
    if (create && hasRole(store,who)) throw new IOException("该器者已存在，可在喝茶设置中编辑角色资料");
    List<File> written=new ArrayList<>(), replaced=new ArrayList<>();
    try {
      for(String key:new String[]{"portrait","sprite"}) {
        boolean small=key.equals("sprite");
        JSONObject previous=old==null?null:old.optJSONObject(key);
        Uri uri=small?sprite:portrait;
        if (uri==null){if(previous!=null)note.put(key,previous); continue;}
        JSONObject image=saveImage(c,uri,small?crop:null,small,"基础外观");
        written.add(file(c,image.getString("local")));
        if(previous!=null)replaced.add(file(c,previous.getString("local")));
        note.put(key,image);
      }
      notes.put(who,note);
      if(!GameData.prefs(store).edit().putString("teaNotes",notes.toString()).putLong("changed",System.currentTimeMillis()).commit())
        throw new IOException("保存角色资料失败");
    } catch(Exception e){for(File f:written)f.delete();throw e;}
    for(File f:replaced) f.delete();
  }

  static synchronized void remove(Context c, String who, String id) throws Exception {
    Store store=new Store(c);
    JSONObject notes=Discovery.layer(store,"teaNotes"), note=notes.optJSONObject(who);
    JSONObject sprite=note==null?null:note.optJSONObject("sprite");
    if(sprite!=null && id.equals(sprite.optString("local"))){
      note.remove("sprite");
      if(GameData.prefs(store).edit().putString("teaNotes",notes.toString()).commit()) file(c,id).delete();
      return;
    }
    JSONArray before = rows(c, who), after = new JSONArray();
    for (int i = 0; i < before.length(); i++)
      if (!id.equals(before.getJSONObject(i).getString("local"))) after.put(before.get(i));
    if (db(c).edit().putString(who, after.toString()).commit()) file(c, id).delete();
  }
}
