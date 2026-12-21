package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Read the recipients of positive gains in this run. A sweep has its own
 * party and the report can reorder the portraits in either battle mode. */
final class BattleFavor {
  final Runner r;
  private boolean recorded;
  private TrialFaces faces;
  private final Map<String,byte[]> party=new LinkedHashMap<>();

  BattleFavor(Runner runner){r=runner;}

  private boolean enabled(){return !Store.accountKey(r.p).isEmpty();}

  private TrialFaces library()throws Exception{
    if(faces==null)faces=new TrialFaces(r.store,new TrialScreen(r),new String[0]);
    return faces;
  }

  private Point text(String name,Rect area)throws Exception{
    return r.exact(name,r.v.anchored(area,640,360));
  }

  static Point cancelAdjustment(Runner r)throws Exception{
    Point title=r.exact("器者调整",r.v.anchored(new Rect(280,145,476,208),640,360));
    if(title==null)return null;
    return r.exact("取消",r.v.anchored(new Rect(675,507,810,570),640,360));
  }

  private boolean marked(int x,int y)throws Exception{
    int count=0;
    for(int dx=-24;dx<=24;dx+=3){
      int c=library().s.color(x+dx,y-10);
      if(Color.green(c)>149&&Color.blue(c)>148&&Color.green(c)-Color.red(c)>48)count++;
    }
    return count>=13;
  }

  // Read the printed selection numbers. The order of the list itself can change.
  String[] labels()throws Exception{
    String[] result=new String[6];
    Set<String> seen=new HashSet<>();
    for(int row=0;row<2;row++)for(int col=0;col<5;col++){
      int x=578+94*col,y=310+110*row;
      if(!marked(x,y))continue;
      Point no=library().s.pos(x,y-50),label=library().s.pos(x,y);
      int index=WeeklyActions.integer(RoleLabel.at(r.v,no.x,no.y,36,49))-1;
      if(index<0||index>=6||result[index]!=null)continue;
      String name=library().lookup(RoleLabel.at(r.v,label.x,label.y,84,18));
      if(name!=null&&seen.add(name))result[index]=name;
    }
    return result;
  }

  private byte[][] previewFaces()throws Exception{
    byte[][] portraits=new byte[6][];
    for(int i=0;i<6;i++)
      portraits[i]=library().face(366+74*(i%2),286+Math.round(72.5f*(i/2)),.70f);
    return portraits;
  }

  void preview()throws Exception{preview(null);}
  void preview(PortraitIndex index)throws Exception{
    party.clear();
    if(!enabled()||SweepPreview.locate(r)==null)return;
    Point adjust=text("调整",new Rect(344,484,469,546));
    if(adjust==null||text("速通战斗",new Rect(260,117,592,218))==null)return;
    byte[][] before=previewFaces();
    for(byte[] portrait:before){
      String known=library().identify(Collections.singletonList(portrait));
      if(known!=null)party.put(known,portrait);
    }
    if(index==null&&party.size()==6)return;
    r.progress("速通 · 核对感应器者姓名");
    boolean entered=ViewEntry.open(r,"速通器者调整",adjust,660,()->{
      if(SweepPreview.locate(r)==null||text("速通战斗",new Rect(260,117,592,218))==null)return null;
      return text("调整",new Rect(344,484,469,546));
    },()->cancelAdjustment(r)!=null,false);
    Point cancel;
    if(!entered){
      if(SweepPreview.locate(r)!=null&&text("调整",new Rect(344,484,469,546))!=null)return;
      throw new Exception("未确认速通器者调整页，未提交速通");
    }
    String[] names=labels();
    r.sleep(220);r.watch();
    cancel=cancelAdjustment(r);
    if(cancel==null)throw new Exception("速通器者调整页已变化，未提交速通");
    String[] check=labels();
    if(index!=null){
      for(int slot=0;slot<6;slot++)
        if(names[slot]!=null&&names[slot].equals(check[slot]))index.confirmed.add(names[slot]);
      if(!index.confirmed.contains(index.target))index.scan(library());
      cancel=cancelAdjustment(r);
      if(cancel==null)throw new Exception("未确认取消器者调整，已停止");
    }
    // Only cancel this dialog. Never press 一键调整 or the red confirm button.
    r.navigate(cancel);
    for(int i=0;i<8;i++){
      r.sleep(i==0?620:320);r.watch();
      if(SweepPreview.locate(r)!=null&&text("调整",new Rect(344,484,469,546))!=null){
        byte[][] after=previewFaces();
        for(int slot=0;slot<6;slot++){
          if(TrialFaces.distance(before[slot],after[slot])>14)
            throw new Exception("速通感应队伍已变化，未提交速通");
        }
        for(int slot=0;slot<6;slot++){
          String name=names[slot];
          if(name==null||!name.equals(check[slot]))continue;
          party.put(name,after[slot]);
          library().learn(name,after[slot]);
        }
        return;
      }
      if(i==3){
        Point again=cancelAdjustment(r);
        if(again!=null)r.navigate(again);
      }
    }
    throw new Exception("未确认返回速通预览，未提交速通");
  }

  private String recipient(int x,int y)throws Exception{
    List<byte[]> probes=new ArrayList<>();
    for(int dy=-1;dy<=1;dy++)probes.add(library().face(x,y+dy,.67f));
    int best=255,next=255;
    String found=null;
    for(Map.Entry<String,byte[]> e:party.entrySet()){
      int distance=255;
      for(byte[] probe:probes)distance=Math.min(distance,TrialFaces.distance(e.getValue(),probe));
      if(distance<best){next=best;best=distance;found=e.getKey();}
      else next=Math.min(next,distance);
    }
    if(best<=22&&best+6<=next)return found;
    return library().identify(probes);
  }

  // Read only the amount below each portrait. The report already includes the
  // run count. Event EXP, loot quantities and the full-favor text are unrelated.
  Map<String,Integer> recipients(String[] verifiedTeam)throws Exception{
    boolean event=verifiedTeam!=null;
    Map<String,Integer> values=new LinkedHashMap<>();
    Set<String> duplicates=new HashSet<>();
    int positive=0,common=0;
    for(int i=0;i<6;i++){
      int x=(event?852:231)+72*i;
      Point p=library().s.pos(x,event?520:552);
      int points=FavorGain.amount(RoleLabel.at(r.v,p.x,p.y,60,18));
      if(points==0)continue;
      if(positive++==0)common=points;
      else if(common!=points)common=0;
      String name=recipient(x,event?477:510);
      if(name==null)continue;
      if(event?!Arrays.asList(verifiedTeam).contains(name):party.size()==6&&!party.containsKey(name))continue;
      if(values.put(name,points)!=null)duplicates.add(name);
    }
    for(String name:duplicates)values.remove(name);
    // Only a uniform award for all six permits using the known team without
    // pairing an amount with an ambiguous portrait.
    if(positive==6&&common>0){
      Collection<String> roster=event?Arrays.asList(verifiedTeam):party.keySet();
      if(roster.size()==6&&new HashSet<>(roster).size()==6)
        for(String name:roster)values.put(name,common);
    }
    if(positive>values.size())r.log("战斗好感度 · "+(positive-values.size())+" 个头像未确认，保留原记录");
    return values;
  }

  // One claim per newly submitted battle, independent of tap retries, repeated
  // victory frames and the next stage having the exact same party and amounts.
  void submitted(){recorded=false;}

  void collect(String[] verifiedTeam)throws Exception{
    if(recorded||!enabled())return;
    try{
      if(verifiedTeam!=null){
        String nick=r.store.homeNickname(r.p);
        if(!r.store.uniqueNickname(r.p,r.store.profiles(),nick)||
            text(nick,new Rect(816,98,1098,151))==null){
          r.log("活动 · 结算昵称未匹配当前账号，保留原好感度");
          return;
        }
      }
      Map<String,Integer> points=recipients(verifiedTeam);
      recorded=true;
      for(Map.Entry<String,Integer> item:points.entrySet())
        FavorGain.add(r,verifiedTeam==null?"速通":"活动",item.getKey(),item.getValue());
    }catch(Exception ex){
      r.svc.check(r.token);
      r.log("战斗好感度待复核 · "+ex.getMessage());
    }
  }
}
