package cn.wuhua.daybook;

import org.json.JSONObject;

/** A per-character substitute preference, independent of profession and slot. */
enum TrialRole {
  DAMAGE("输出",0xff904b21,0xffffeddd),
  SUPPORT("辅助",0xff176652,0xffe3f2ec),
  SURVIVAL("生存",0xff2d598a,0xffe5efff);

  final String label;
  final int color,background;
  TrialRole(String label,int color,int background){
    this.label=label;this.color=color;this.background=background;
  }

  static final String[] LABELS={DAMAGE.label,SUPPORT.label,SURVIVAL.label};
  private static final String KEY="trialRoles", OLD="trialDamage";

  static TrialRole get(JSONObject profile,String name){
    JSONObject overrides=profile.optJSONObject(KEY);
    if(overrides!=null){
      String saved=overrides.optString(name);
      for(TrialRole role:values())if(role.name().equals(saved))return role;
    }
    JSONObject legacy=profile.optJSONObject(OLD);
    if(legacy!=null && legacy.has(name))return legacy.optBoolean(name)?DAMAGE:SUPPORT;
    switch(name){
      case "洛神赋图":return SURVIVAL;
      case "错金博山炉":case "天王石刻":case "银摩竭":case "李小孩项链":return DAMAGE;
      default:return SUPPORT;
    }
  }

  void save(JSONObject profile,String character){
    JSONObject roles=profile.optJSONObject(KEY);
    if(roles==null)roles=new JSONObject();
    Store.put(roles,character,name());
    Store.put(profile,KEY,roles);
    JSONObject legacy=profile.optJSONObject(OLD);
    if(legacy!=null)legacy.remove(character);
  }

  static void clear(JSONObject profile,String name){
    for(String key:new String[]{KEY,OLD}){
      JSONObject roles=profile.optJSONObject(key);
      if(name==null)profile.remove(key);
      else if(roles!=null)roles.remove(name);
    }
  }

  TrialRole priority(int rank){
    if(rank==0)return this;
    if(this==DAMAGE)return rank==1?SUPPORT:SURVIVAL;
    if(rank==2)return DAMAGE;
    return this==SURVIVAL?SUPPORT:SURVIVAL;
  }
}
