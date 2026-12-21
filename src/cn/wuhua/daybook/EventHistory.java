package cn.wuhua.daybook;

import android.graphics.Rect;
import android.graphics.Color;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.json.*;

/** The roster, clears and result text belong to one profile and event edition. */
final class EventHistory {
  final Store store;
  final String key;
  final JSONObject board;
  final JSONObject passed;

  EventHistory(Store store,JSONObject profile,String edition)throws JSONException{this(store,profile,edition,true);}
  EventHistory(Store store,JSONObject profile,String edition,boolean load)throws JSONException{
    this.store=store;
    String owner=Store.accountKey(profile);
    if(owner.isEmpty())owner=profile.optString("pkg")+"/local/"+profile.optString("name");
    key=EventBoard.EVENT+"/"+UUID.nameUUIDFromBytes(owner.getBytes(StandardCharsets.UTF_8));
    JSONObject saved=!load?null:Discovery.group(Discovery.layer(store,"seen"),"eventBoards").optJSONObject(key);
    if(saved==null||edition==null||!edition.equals(saved.optString("edition")))
      saved=new JSONObject().put("event",EventBoard.EVENT).put("edition",edition);
    board=saved;
    passed=Discovery.group(board,"passed");
  }

  boolean passed(String name){return passed.optBoolean(name);}
  void remember(String name)throws JSONException{passed.put(name,true);}
  void save()throws Exception{
    if(board.has("edition"))Discovery.remember(store,"eventBoards",key,board);
  }

  String label(String name){return name+(passed(name)?"　已通过":"");}

  // Repeatability is independent of first-clear status. Require an actual
  // grade seal, a grade label in the seal box or two claimed-reward ribbons.
  static boolean clear(TrialScreen s)throws Exception{
    // The empty dark panel alone can be close to the sampled grade template.
    if(s.error("eventGrade",0,0)<20){
      Rect box=s.v.anchored(new Rect(1176,71,1236,130),1280,0);
      int ink=0,total=0;
      for(int y=box.top;y<box.bottom;y+=2)for(int x=box.left;x<box.right;x+=2){
        int color=s.v.pixels[y*1280+x], red=Color.red(color);
        if(red>92 && red-Color.green(color)>47 && red-Color.blue(color)>35)ink++;
        total++;
      }
      if(ink*10>total)return true;
    }
    int banners=0;
    for(int j=0;j<3;j++)
      if(s.error("eventTaken",70*j,0)<25)banners++;
    if(banners>=2)return true;
    Rect seal=s.v.anchored(new Rect(1162,62,1250,146),1280,0);
    for(Ocr.Word word:s.v.words(seal))
      if(word.text.trim().matches("优|良|中|合格|已通关|已通过"))return true;
    return false;
  }

  String summary()throws JSONException{
    String counts = counts();
    return counts.isEmpty() ? "" : (board.optString("scannedAt")+" "+counts).trim();
  }

  String counts()throws JSONException{
    JSONArray rows=board.optJSONArray("rows");
    if(rows==null||rows.length()==0)return "";
    int cleared=0,quick=0;
    for(int j=0;j<rows.length();j++){
      JSONObject item=rows.getJSONObject(j);
      if(passed(item.getString("name")))cleared++;
      if(item.optBoolean("repeatable"))quick++;
    }
    return "已检查 "+rows.length()
        +" 关 · 已通过 "+cleared+" 关 · 可速通 "+quick+" 关";
  }

  String details()throws JSONException{
    JSONArray rows=board.optJSONArray("rows");
    if(rows==null)return "";
    StringBuilder out=new StringBuilder(EventBoard.EVENT+" · "+EventBoard.MAP);
    String tab="";
    for(int j=0;j<rows.length();j++){
      JSONObject row=rows.getJSONObject(j);
      if(!tab.equals(row.getString("tab"))){
        tab=row.getString("tab");
        out.append("\n\n").append(tab);
      }
      out.append("\n").append(label(row.getString("name"))).append("　战斗");
      if(row.optBoolean("repeatable"))out.append(" · 可速通");
      if(row.has("cost"))out.append("　消耗 ").append(row.getInt("cost"));
      out.append(row.optString("drops"));
    }
    return out.toString();
  }
}
