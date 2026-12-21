package cn.wuhua.daybook;

import java.util.*;

/** The game's own 12-slot sort is unrelated to the requested deployment order. */
final class TrialFormation {
  final Runner r;
  final TrialScreen s;
  final TrialFaces faces;

  TrialFormation(Runner r,TrialScreen s,TrialFaces faces){
    this.r=r;this.s=s;this.faces=faces;
  }

  void field(int wanted) throws Exception {
    String name=TrialProject.FIELDS[wanted];
    r.progress("确认共振场域 · "+name);
    if(!s.field()){
      if(!s.bench())throw new Exception("未进入战前编队");
      if(wanted==2 && s.has("third"))return;
      r.touch(s.pos(757,324));
      waitField();
    }
    if(s.activeField()!=wanted){
      r.touch(s.pos(323,190+wanted*78));
      waitField();
    }
    if(s.activeField()!=wanted)throw new Exception("未确认选中场域 · "+name);
    // Enabling doesn't dismiss the dialog. The same spot now disables it.
    if(s.has("enable")){
      r.checkedTouch(s.button("enable",640,552,640,360));
      for(int i=0;i<8;i++){
        r.sleep(450);r.shot();
        if(s.has("disable")&&s.activeField()==wanted)break;
      }
    }
    if(!s.has("disable")||s.activeField()!=wanted)throw new Exception("未确认启用场域 · "+name);
    r.touch(s.pos(1148,345));r.sleep(600);r.shot();
    if(!s.bench() || wanted==2&&!s.has("third"))throw new Exception("未确认场域装备 · "+name);
    r.log("试炼 · 已启用"+name);
  }

  void waitField() throws Exception {
    for(int i=0;i<6;i++){
      r.sleep(i==0?700:350);r.shot();
      if(s.field() && s.activeField()>=0)return;
    }
    throw new Exception("未识别共振场域选择页");
  }

  String top(int slot){return s.empty(slot)?"":faces.match(s.col(slot),325);}

  boolean health(int x,int y){
    int green=0;
    for(int dy=-2;dy<=2;dy++)for(int dx=-40;dx<=-37;dx++){
      int c=s.color(x+dx,y+dy);
      if(android.graphics.Color.green(c)>91 && android.graphics.Color.blue(c)>72 &&
          android.graphics.Color.green(c)-android.graphics.Color.red(c)>64)green++;
    }
    return green>=4;
  }

  boolean stamina(int x,int y){
    // Only the blue diamonds count. Red diamonds are already spent.
    int active=0;
    for(int dy=-9;dy<=9;dy+=2)for(int dx=-37;dx<=37;dx+=2){
      int c=s.color(x+dx,y+dy);
      if(android.graphics.Color.green(c)>105 && android.graphics.Color.green(c)-android.graphics.Color.red(c)>55 &&
          android.graphics.Color.blue(c)-android.graphics.Color.red(c)>40)active++;
    }
    return active>=9;
  }

  int prefix(String[] plan){
    int i=0;
    while(i<6 && plan[i].equals(top(i)) && health(s.col(i),365) && stamina(s.col(i),380))i++;
    for(int j=i;j<6;j++)if(!s.empty(j))return -1;
    return i;
  }

  // Reserve surviving starters first, then fill same-role vacancies before
  // taking any cross-role substitutes. Never modify the saved lineup.
  static String[] lineup(org.json.JSONObject profile,int offset,Set<String> available)throws Exception{
    String[] team=TrialProject.team(profile);
    String[] out=new String[6];
    Set<String> used=new HashSet<>();
    for(int i=0;i<6;i++){
      String name=team[offset+i];
      if(available.contains(name)){out[i]=name;used.add(name);}
    }
    for(int pass=0;pass<TrialRole.values().length;pass++)for(int i=0;i<6;i++){
      if(out[i]!=null)continue;
      TrialRole wanted=TrialRole.get(profile,team[offset+i]).priority(pass);
      for(String name:team){
        if(!available.contains(name)||used.contains(name))continue;
        if(TrialRole.get(profile,name)!=wanted)continue;
        out[i]=name;used.add(name);break;
      }
    }
    for(int i=0;i<6;i++)if(out[i]==null)
      throw new Exception("第 "+(i+1)+" 位无可用替补，能出战且有体力的器者不足 6 人");
    return out;
  }

  void clear(int level)throws Exception{
    for(int i=5;i>=0;i--){
      if(s.empty(i))continue;
      r.touch(s.pos(s.col(i),325));
      if(!verify(i,"",level))throw new Exception("未确认第 "+(i+1)+" 位撤下");
    }
  }

  Map<String,Integer> candidates()throws Exception{
    Map<String,Integer> ready=new LinkedHashMap<>();
    int stage=s.stage();
    for(int j=0;j<12;j++){
      int x=s.col(j);
      if(!health(x,j<6?489:599)||!stamina(x,j<6?505:615))continue;
      String name=faces.match(x,j<6?450:559);
      if(name==null){
        r.sleep(380);r.shot();
        if(!s.bench()||s.stage()!=stage)throw new Exception("试炼编队画面发生变化");
        name=faces.match(x,j<6?450:559);
      }
      if(name==null){
        r.log("试炼 · 第 "+(j+1)+" 格头像仍不清晰，暂不选用");
        continue;
      }
      if(ready.put(name,j)!=null)throw new Exception("出现多个相近头像 · "+name);
    }
    return ready;
  }

  void deploy(int level) throws Exception {deploy(level,0);}
  void deploy(int level,int side) throws Exception {
    int offset=TrialSchedule.team(r.p,side,level)*6;
    String squad=offset==0?"一队":"二队";
    String[] original=Arrays.copyOfRange(faces.team,offset,offset+6);
    if(!s.bench()||s.stage()!=level)throw new Exception("试炼关卡发生变化");
    // A removed character can leave a gap or move later slots forward.
    // Reuse a full healthy party, otherwise rebuild in the exact slot order.
    Set<String> rejected=new HashSet<>();
    String[] plan=original;
    if(prefix(original)!=6){
      for(int attempt=0;attempt<=6;attempt++){
        r.progress("核对体力，准备"+squad);
        clear(level);
        Map<String,Integer> ready=candidates();
        ready.keySet().removeAll(rejected);
        plan=lineup(r.p,offset,ready.keySet());
        boolean retry=false;
        for(int i=0;i<6;i++){
          String name=plan[i];
          if(!original[i].equals(name)){
            TrialRole from=TrialRole.get(r.p,original[i]),to=TrialRole.get(r.p,name);
            r.log("试炼 · "+(from==to?"同定位补位":"跨定位补位")+" · "+original[i]+"（"+from.label+"） → "+name+"（"+to.label+"）");
          }
          int j=ready.get(name),x=s.col(j),y=j<6?450:559;
          if(!name.equals(faces.match(x,y)))throw new Exception("候选列表已变动 · "+name);
          r.progress(squad+" · 第 "+(i+1)+" 位 · "+name);
          r.touch(s.pos(x,y));
          if(!verify(i,name,level)){
            // Only skip an unavailable card when it is still visible, the
            // slot stayed vacant, and we are on the same stage.
            if(!s.bench()||s.stage()!=level||!s.empty(i)||!name.equals(faces.match(x,y)))
              throw new Exception("未确认第 "+(i+1)+" 位上阵 · "+name);
            rejected.add(name);retry=true;break;
          }
        }
        if(!retry)break;
      }
    }
    if(prefix(plan)!=6 || !s.has("start"))throw new Exception("上阵顺序或开始试炼按钮未确认");
    r.log("试炼 · 第 "+level+" 关 · "+squad+"顺序已核对");
  }

  boolean verify(int slot,String expected,int level) throws Exception {
    for(int i=0;i<5;i++){
      r.sleep(i==0?530:340);r.shot();
      if(s.bench() && s.stage()==level && expected.equals(top(slot)))return true;
    }
    return false;
  }
}
