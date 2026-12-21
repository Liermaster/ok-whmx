package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;
import org.json.*;

final class GrowthGear {
  final GrowthRun g;
  final Runner r;
  final WeeklyActions a;
  final WeeklyEquipment equip;
  final List<String> pool;
  String identity="";
  GrowthGear(GrowthRun g){
    this.g=g;r=g.r;a=g.a;equip=new WeeklyEquipment(a);
    pool=GrowthProject.stats(g.d,g.name);
  }
  static String stat(List<String> pool,String raw,String value){
    String name=RoleLabel.key(raw).replaceFirst("^[x×♡❤♥⚔]+","").replace("生命上限","生命值").replace("攻击百分比","攻击力百分比");
    if(!value.matches("[0-9]+([.][0-9]+)?[%％]?"))return "";
    if(name.equals("攻击力")||name.equals("生命值")){
      if(value.endsWith("%")||value.endsWith("％"))name+="百分比";
    }
    return pool.contains(name)?name:"";
  }
  String line(int x,int y,int w,int h)throws Exception{
    String result=a.label(x,y,w/2,h/2);
    return result.isEmpty()?a.panel(x).line(x,y,w,h+5):result;
  }
  List<String> attrs(int page)throws Exception{
    List<String> out=new ArrayList<>();
    int x=page==0?810:page==1?440:563;
    int value=page==0?946:page==1?563:751;
    for(int i=0;i<3;i++){
      int y=page==0?245+36*i:page==1?274+42*i:293+44*i;
      String label=line(x,y,158,25),number=line(value,y,82,25);
      String attr=stat(pool,label,number);
      if(attr.isEmpty())for(Ocr.Word w:r.v.words(Runner.ALL)){
        if(!a.panel(x).near(w,x,y,77,13))continue;
        attr=stat(pool,w.text,number);
        if(!attr.isEmpty())break;
      }
      if(attr.isEmpty())return Collections.emptyList();
      out.add(attr);
    }
    return out;
  }
  boolean gradePicked(){
    int count=0;
    for(int x=118;x<308;x+=4)if(StockShelf.light(r.v.west.pixel(x,306))>204)count++;
    return count>20;
  }
  boolean filtered()throws Exception{
    if(!equip.inventory())return false;
    int teal=0;
    for(int x=1030;x<1096;x+=3){
      int c=r.v.header.pixel(x,71);
      if(Color.green(c)-Color.red(c)>26&&Color.blue(c)-Color.red(c)>22)teal++;
    }
    return teal>=15;
  }
  // A small interior colour sample only shortlists candidates. The name,
  // level and all three attributes are still verified on the open card.
  static byte[] sample(Vision v,int x,int y){
    byte[] image=new byte[11*11*3];int pos=0;
    for(int dy=-5;dy<=5;dy++)for(int dx=-5;dx<=5;dx++){
      int pixel=v.pixels[(y+Math.round(6*dy*v.unitY()))*1280+x+Math.round(6*dx*v.unitX())];
      image[pos++]=(byte)Color.red(pixel);image[pos++]=(byte)Color.green(pixel);image[pos++]=(byte)Color.blue(pixel);
    }
    return image;
  }
  static boolean resembles(Vision v,int x,int y,byte[] ref){
    if(ref.length!=363)return false;
    for(int dy=-4;dy<=4;dy+=2)for(int dx=-2;dx<=2;dx+=2){
      int total=0;
      byte[] test=sample(v,x+dx,y+dy);
      for(int i=0;i<test.length;i++)total+=Math.abs((test[i]&255)-(ref[i]&255));
      if(total<ref.length*19)return true;
    }
    return false;
  }
  static String candidateKey(JSONObject p){return "gearCandidate/"+Store.accountKey(p);}
  static String readCandidate(Runner r)throws Exception{
    r.stage("挑选低等级武器","只看库存和词条，不消耗材料");
    JSONObject data=r.store.asset("growth.json");
    GrowthGear reader=new GrowthRun(r,"",1,2,data).gear;
    reader.filter();
    StockShelf shelf=new StockShelf(r.svc);
    int last=0,repeated=0;
    for(int page=0;page<70;page++){
      r.progress("筛选盈级武器 · 第 "+(page+1)+" 屏");
      if(!reader.equip.inventory())throw new Exception("装备库存已变化");
      StockShelf.Page grid=shelf.page(r.v,-1,Collections.emptyList());
      int signature=0;
      for(List<StockShelf.Cell> row:grid.rows)for(StockShelf.Cell c:row){
        int x=c.x,y=r.v.middleY(c.y);
        signature=signature*31+GrowthStock.signature(r.v.pixels,x,y);
        if(!reader.equip.fresh(x,y))continue;
        String pattern=android.util.Base64.encodeToString(sample(r.v,x,y),android.util.Base64.NO_WRAP);
        r.progress("核对 1 级装备 · 第 "+(page+1)+" 屏");
        reader.equip.detail(new Point(x,y),780);
        String name=reader.a.label(541,157,91,18);
        if(!data.getJSONObject("gear").has(name)){
          name="";
          for(Ocr.Word w:r.v.words(Runner.ALL))if(r.v.middle.near(w,541,157,102,22)&&
              data.getJSONObject("gear").has(w.text.trim()))name=w.text.trim();
        }
        if(!name.isEmpty()&&reader.level()==1&&!reader.a.text("已穿戴")){
          GrowthGear match=new GrowthRun(r,name,1,2,data).gear;
          List<String> stats=match.attrs(0);
          if(stats.size()==3&&reader.distance()>0){
            r.sleep(240);r.watch();
            if(reader.a.exact(name,541,157,91,21)!=null&&reader.level()==1&&stats.equals(match.attrs(0))){
              JSONObject choice=new JSONObject().put("name",name).put("attrs",String.join("/",stats)).put("pattern",pattern);
              r.svc.check(r.token);
              r.store.prefs.edit().putString(candidateKey(r.p),choice.toString()).apply();
              r.log("武器检查 · "+name+" · 1 级 · "+choice.getString("attrs"));
              reader.r.v.middle.click(reader.a,1190,360,590);
              return name+" · 1 级 · 可从培养页选用";
            }
          }
        }
        r.v.middle.click(reader.a,1190,360,560);
        if(!reader.equip.inventory())throw new Exception("装备预览未关闭");
      }
      if(signature==last)repeated++;else repeated=0;
      if(grid.bottom||repeated>=2)break;
      last=signature;
      reader.scrollGear();
    }
    throw new Exception("未找到姓名、等级和词条都可核实的 1 级盈级武器");
  }
  void scrollGear()throws Exception{
    r.listDrag(equip::inventory,816,592,816,298,790);r.sleep(1380);r.shot();
  }
  void filter()throws Exception{
    GrowthStock.open(r);
    if(!equip.inventory())throw new Exception("未确认装备库存");
    r.openPage("装备筛选",()->equip.inventory()?r.v.header.at(1068,85):null,
        ()->a.exact("详细筛选",385,56,82,27),18000);
    Point details=a.exact("详细筛选",385,56,82,27);
    if(details==null)throw new Exception("未找到详细筛选");
    if(!a.text("副属性"))r.openPage("详细筛选",()->a.exact("详细筛选",385,56,82,27),
        ()->a.text("副属性")&&a.text("品阶")?new Point():null,18000);
    if(!a.text("品阶")||!a.text("副属性"))throw new Exception("未确认装备品阶筛选");
    if(a.exact("重置",1170,496,43,24)!=null)r.v.east.click(a,1170,454,475);
    if(!gradePicked())r.v.west.click(a,220,313,490);
    if(!gradePicked()||!a.text("副属性"))throw new Exception("未确认仅选盈级装备");
    r.v.east.click(a,1170,583,980);
    if(!filtered())throw new Exception("盈级筛选未生效");
  }
  int level()throws Exception{
    String raw=line(798,157,96,28);
    if(raw.equals("lv")||raw.equals("lv."))raw=r.v.middle.line(798,157,87,31);
    return raw.matches("lv\\.?[0-9]{1,2}")?Integer.parseInt(raw.replaceAll("[^0-9]","")):-1;
  }
  boolean costMatches(int expected)throws Exception{
    if(expected<=0||!equip.sameGear(g.name))return false;
    // The coin can be read as a separate 0 by line OCR. Re-read only
    // the digit column and compare with the selected paint's exact cost.
    String value=Integer.toString(expected);
    String label=a.label(1007,603,54,18);
    if(label.matches("[1-9][0-9]{0,6}")&&!value.equals(label))return false;
    return value.equals(r.v.east.line(1012,604,88,25))||value.equals(r.v.east.line(1018,604,117,29));
  }
  boolean preview(int target,int fee)throws Exception{
    if(!costMatches(fee))return false;
    String line=r.v.east.line(971,174,184,32);
    if(!line.contains("lv"))line=line(946,174,195,30);
    return line.matches(".*lv[.]?"+target+"$");
  }
  int actualLevel()throws Exception{
    if(!equip.sameGear(g.name))return -1;
    for(Ocr.Word w:r.v.words(Runner.ALL)){
      if(!r.v.east.near(w,925,174,137,18))continue;
      String t=RoleLabel.key(w.text);
      if(t.matches("lv\\.?[0-9]{1,2}"))return Integer.parseInt(t.replaceAll("[^0-9]",""));
      if(t.contains("→"))return -1;
    }
    for(int x:new int[]{910,930,948,965,982}){
      String value=r.v.east.line(x,174,101,29);
      if(value.matches("lv\\.?[0-9]{1,2}"))return Integer.parseInt(value.replaceAll("[^0-9]",""));
    }
    return -1;
  }
  int distance()throws Exception{
    String raw=line(282,330,54,26);
    if(raw.matches("[0-9]{1,5}"))return Integer.parseInt(raw);
    for(Ocr.Word w:r.v.words(Runner.ALL))if(Math.abs(w.box.centerY()-330)<15&&w.box.left>=245&&w.box.left<295&&w.text.matches("[0-9]{1,5}"))return Integer.parseInt(w.text);
    return -1;
  }
  void find(boolean enter)throws Exception{
    filter();
    int last=0,unread=0;
    String chosen=g.mode==1&&g.goal==2&&g.name.equals(r.p.optString("lowWeapon"))?r.p.optString("lowStats"):"";
    if(!chosen.isEmpty()&&!GrowthProject.terms(r.p,0).equals(Collections.singletonList(chosen.split("/")[0])))chosen="";
    if(identity.isEmpty()&&!chosen.isEmpty())identity=chosen;
    byte[] match=null;
    if(!chosen.isEmpty()){
      JSONObject candidate=new JSONObject(r.store.prefs.getString(candidateKey(r.p),"{}"));
      if(candidate.optString("name").equals(g.name)&&chosen.equals(candidate.optString("attrs"))&&candidate.has("pattern"))
        match=android.util.Base64.decode(candidate.getString("pattern"),android.util.Base64.DEFAULT);
    }
    StockShelf shelf=new StockShelf(r.svc);
    for(int pg=0;pg<150;pg++){
      if(!equip.inventory())throw new Exception("装备列表已变化");
      StockShelf.Page grid=shelf.page(r.v,-1,Collections.emptyList());
      if(grid.rows.isEmpty())break;
      int sig=0;
      for(List<StockShelf.Cell> row:grid.rows)for(StockShelf.Cell cell:row){
        int x=cell.x,y=r.v.middleY(cell.y);
        sig=31*sig+GrowthStock.signature(r.v.pixels,x,y);
        if(!equip.inventory())throw new Exception("未确认装备列表");
        if(match!=null&&!resembles(r.v,x,y,match))continue;
        if(match==null&&!chosen.isEmpty()&&(g.level==0||enter)&&!equip.fresh(x,y))continue;
        equip.detail(new Point(x,y),480);
        Point btn=a.exact("强化",907,574,45,24);
        if(btn==null||!a.text("副属性"))throw new Exception("未确认武器详情");
        if(a.exact(g.name,541,157,91,21)!=null){
          List<String> attr=attrs(0);
          int lv=level();
          if(!chosen.isEmpty())r.log("核实武器 · "+g.name+" · "+lv+" 级 · "+String.join("/",attr));
          if(attr.size()!=3||lv<1)unread++;
          else if(GrowthPlan.match(r.p,attr)[0]>=0){
            String key=String.join("/",attr);
            if((identity.isEmpty()||identity.equals(key))&&(chosen.isEmpty()||lv<=2&&!a.text("已穿戴"))){
              identity=key;g.level=lv;g.progress=0;
              if(!chosen.isEmpty()&&enter&&lv>=g.goal)throw new Exception("该武器已达到目标，未继续消耗");
              g.cap=60;
              int next=distance();
              if(g.mode==1&&lv<g.goal){
                for(int cap:GrowthPlan.GEAR)if(cap>=lv){g.cap=cap;break;}
                if(lv==g.cap&&next>0)for(int cap:GrowthPlan.GEAR)if(cap>lv){g.cap=cap;break;}
                if(lv<g.cap){
                  int cost=g.d.getJSONArray("paint").getInt(lv);
                  if(next<=0||next>cost)throw new Exception("未确认武器距下一级经验");
                  g.progress=cost-next;
                }
              }
              if(enter){
                equip.enhance(g.name,btn,1020);
                if(!equip.sameGear(g.name))throw new Exception("强化武器与目标不符");
              }else r.v.middle.click(a,1190,360,535);
              return;
            }
          }
        }
        r.v.middle.click(a,1190,360,455);
      }
      if(pg>0&&sig==last||grid.bottom)break;
      last=sig;r.progress("查找盈级 "+g.name+" · "+(pg+1)+" 屏");
      scrollGear();
    }
    throw new Exception(unread>0?"有 "+unread+" 件目标武器的词条未读清，未消耗":"无胚子 · "+g.name);
  }
  boolean picked(int i){
    int y=292+44*i;
    int count=0;
    for(int x:new int[]{482,483,484,796,797,798})for(int yy=y-14;yy<y+15;yy++){
      int c=r.v.middle.pixel(x,yy);
      if(Color.green(c)>Color.red(c)+23&&Color.blue(c)>Color.red(c)+18)count++;
    }
    return count>16;
  }
  void locks(List<String> original,int[] m,boolean second)throws Exception{
    if(!a.text("锁定属性")||!a.title("装备养成")||!original.equals(attrs(1)))throw new Exception("未确认洗练原属性");
    r.v.middle.click(a,758,119,670);
    if(a.exact("锁定属性",644,486,69,22)==null||!attrs(2).equals(original))throw new Exception("锁定面板属性与武器不符");
    int mask=1<<m[0];
    if(second&&m[1]>=0)mask|=1<<m[1];
    boolean changed=false;
    for(int i=0;i<3;i++){
      if(picked(i)&&(mask&(1<<i))==0)throw new Exception("已有其他锁定词，保留原锁定");
      if(!picked(i)&&(mask&(1<<i))!=0){
        r.v.middle.click(a,606,294+44*i,460);
        if(!picked(i)||!attrs(2).equals(original))throw new Exception("未确认锁定词条");
        changed=true;
      }
    }
    if(!changed){r.v.middle.click(a,1117,451,560);return;}
    for(int i=0;i<3;i++)if(picked(i)!=((mask&(1<<i))!=0))throw new Exception("锁定顺序异常");
    a.submit(a.exact("锁定属性",644,486,70,21));
    if(a.exact("锁定属性",644,486,69,22)!=null||!original.equals(attrs(1)))throw new Exception("未确认锁定结果");
  }
  String wash()throws Exception{
    find(true);
    r.v.west.click(a,147,256,880);
    boolean second=r.p.optBoolean("growSecond");
    int limit=Math.min(200,Math.max(1,r.p.optInt("growTries",10)));
    int locked=0;
    for(int count=0;count<=limit;count++){
      List<String> before=attrs(1);
      if(before.size()!=3||!a.title("装备养成")||count==0&&!String.join("/",before).equals(identity))throw new Exception("未确认当前三条属性");
      int[] m=GrowthPlan.match(r.p,before);
      if(m[0]<0)throw new Exception("无胚子");
      if(m[second?2:1]>=0)return g.name+" · 达到目标，洗练 "+count+" 次";
      if(count==limit)break;
      int n=second&&m[1]>=0?2:1;
      if(n!=locked){locks(before,m,second);locked=n;}
      r.progress(g.name+" · 已锁 "+n+" 条 · 洗练 "+(count+1)+"/"+limit);
      if(!a.title("装备养成")||!before.equals(attrs(1)))throw new Exception("锁定后属性变化");
      String cost=line(761,594,94,25);
      int[] amounts=GrowthRun.ratio(cost);
      if(amounts==null||amounts[0]<amounts[1])throw new Exception("洗练材料不足或数量未确认");
      Point wash=a.exact("洗练",761,642,51,24);
      if(wash==null)wash=a.exact("洗炼",761,642,51,24);
      a.submit(wash);
      Point keep=r.first(new Rect(626,504,1228,707),"=保存属性","=替换属性","=保留新属性","=替换","=保存");
      if(keep!=null){
        if(!a.text("新属性")&&!a.text("洗练后")&&!a.text("替换属性"))throw new Exception("未确认洗练结果");
        a.submit(keep);
      }
      List<String> after=attrs(1);
      if(after.size()!=3||!after.get(m[0]).equals(before.get(m[0]))||n==2&&!after.get(m[1]).equals(before.get(m[1])))
        throw new Exception("未确认洗练后锁定词，停止继续消耗");
      int[] left=GrowthRun.ratio(line(761,594,94,25));
      if(left==null||left[0]!=amounts[0]-amounts[1])throw new Exception("未确认本次洗练扣除，未重复提交");
    }
    return "已达本次洗练上限 "+limit+" 次";
  }
}
