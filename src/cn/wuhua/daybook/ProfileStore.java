package cn.wuhua.daybook;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** A failed migration must never turn the recovery view into a writable account. */
final class ProfileStore {
  static final String KEY="profiles", BACKUP="profiles.previous";
  private final SharedPreferences prefs;
  private String opened;
  private boolean loaded, blocked;
  ProfileStore(SharedPreferences source){prefs=source;}

  static final class View {
    final JSONArray valid=new JSONArray();
    int errors;
    boolean healthy(){return errors==0&&valid.length()>0;}
  }
  static View parse(String text){
    View out=new View();
    try{
      JSONArray records=new JSONArray(text);
      for(int i=0;i<records.length();i++){
        try{
          JSONObject p=records.getJSONObject(i);
          if(p.length()==0||p.has("pkg")&&!(p.opt("pkg") instanceof String)
              ||p.has("enabled")&&p.optJSONObject("enabled")==null
              ||p.has("order")&&p.optJSONArray("order")==null
              ||p.has("phone")&&!(p.opt("phone") instanceof String))throw new JSONException("账号格式无效");
          TrialProject.upgradeRoster(p);
          JSONArray order=new JSONArray(), old=p.optJSONArray("order");
          Set<String> rest=new LinkedHashSet<>(Arrays.asList(Store.IDS));
          if(old!=null)for(int j=0;j<old.length();j++)if(rest.remove(old.optString(j)))order.put(old.optString(j));
          for(String id:rest)order.put(id);
          p.put("order",order);
          p.put("order",Store.flatten(Store.order(p,false),Store.order(p,true)));
          if(!p.has("enabled"))p.put("enabled",new JSONObject());
          else p.getJSONObject("enabled").remove("sign");
          if(!p.has("phone"))p.put("phone",Phones.full(p.optString("account")));
          p.remove("nick");p.remove("account");
          out.valid.put(p);
        }catch(Exception invalid){out.errors++;}
      }
    }catch(Exception invalid){out.errors++;}
    return out;
  }
  private String backup(){
    try{return prefs.getString(BACKUP,"");}catch(ClassCastException bad){return "";}
  }
  private String raw(){
    try{return prefs.getString(KEY,null);}
    catch(ClassCastException invalid){return "";}
  }
  JSONArray load(){
    synchronized(ProfileStore.class){
      opened=raw();loaded=true;blocked=false;
      if(opened==null)return new JSONArray().put(Store.fresh("账号一"));
      View view=parse(opened);
      if(view.healthy())return view.valid;
      blocked=true;
      if(view.valid.length()>0)return view.valid;
      View prior=parse(backup());
      if(prior.healthy())return prior.valid;
      return new JSONArray().put(Store.fresh("配置待恢复"));
    }
  }
  boolean locked(){return blocked;}
  boolean save(JSONArray all,int index){
    synchronized(ProfileStore.class){
      String previous=raw(), next=all.toString();
      if(blocked||loaded&&!Objects.equals(opened,previous)
          ||index<0||index>=all.length()||!parse(next).healthy()
          ||previous!=null&&!parse(previous).healthy())return false;
      SharedPreferences.Editor e=prefs.edit();
      if(previous!=null&&!previous.equals(next))e.putString(BACKUP,previous);
      else if(previous==null)e.putString(BACKUP,next);
      e.putString(KEY,next).putInt("selected",index);
      if(!e.commit()){blocked=true;return false;}
      opened=next;loaded=true;return true;
    }
  }
  boolean hasBackup(){return parse(backup()).healthy();}
  boolean canRestore(){
    return blocked&&opened!=null&&prefs.getAll().get(KEY) instanceof String
        &&(hasBackup()||parse(opened).valid.length()>0);
  }
  boolean restore(){
    synchronized(ProfileStore.class){
      if(!canRestore()||!Objects.equals(raw(),opened))return false;
      String previous=hasBackup()?backup():parse(opened).valid.toString();
      if(!parse(previous).healthy())return false;
      if(!prefs.edit().putString("profiles.quarantine."+UUID.randomUUID(),opened)
          .putString(KEY,previous).putString(BACKUP,previous).putInt("selected",0).commit())return false;
      opened=previous;blocked=false;return true;
    }
  }
}
