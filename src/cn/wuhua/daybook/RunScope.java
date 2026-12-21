package cn.wuhua.daybook;

import org.json.JSONObject;

/** A selected profile identifies the requested account, not necessarily the foreground player. */
final class RunScope {
  enum Mode { INSPECT, CURRENT, PROFILE }
  final Mode mode;
  private long epoch=-1;
  private String binding="";
  RunScope(JSONObject p) {
    boolean inspect=p.optBoolean("eventOnly")||p.optBoolean("readGame")||p.optBoolean("browseGame")
        ||"winterPreview".equals(p.optString("winterAction"));
    mode=inspect?Mode.INSPECT:OverlayActions.currentGame(p)?Mode.CURRENT:Mode.PROFILE;
  }
  void clear(){epoch=-1;binding="";}
  void verifiedProfile(Runner r)throws Exception{
    if(mode!=Mode.PROFILE||r.svc.focusEpoch!=r.svc.frameEpoch)throw new DailyService.ScreenChanged();
    epoch=r.svc.focusEpoch;binding=Store.accountKey(r.p);
    r.svc.linkProfile(r.token,epoch);
  }
  boolean bind(Runner r,String first,String second,long observed) {
    clear();
    if(first.isEmpty()||!first.equals(second)||observed!=r.svc.focusEpoch
        ||!r.store.uniqueNickname(r.p,r.store.profiles(),first))return false;
    binding=Store.accountKey(r.p);epoch=observed;
    return !binding.isEmpty();
  }
  void verifyForeground(Runner r)throws Exception{
    clear();
    if(Store.accountKey(r.p).isEmpty())return;
    r.watch();
    if(r.homeScreen()){
      long observed=r.svc.focusEpoch;
      String first=PhoneGate.nickname(r.v);
      if(!first.isEmpty()){
        r.sleep(220);r.watch();
        if(r.homeScreen()&&bind(r,first,PhoneGate.nickname(r.v),observed)){
          r.log("当前游戏 · 已核对所选账号的唯一昵称");return;
        }
      }
    }
    r.log("未核实所选账号，只记录公共资料，不使用账号体力药");
  }
  boolean owns(Runner r){
    if(mode==Mode.PROFILE)return epoch<0||epoch==r.svc.focusEpoch&&binding.equals(Store.accountKey(r.p));
    return !binding.isEmpty()&&epoch==r.svc.focusEpoch&&binding.equals(Store.accountKey(r.p));
  }
  boolean mayUseMedicine(Runner r){
    return mode!=Mode.INSPECT&&owns(r)&&r.p.optBoolean("eventMedicine",false);
  }
}
