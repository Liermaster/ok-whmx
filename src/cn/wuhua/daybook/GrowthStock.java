package cn.wuhua.daybook;
import android.graphics.*;
import java.util.*;
import org.json.*;

final class GrowthStock {
  final Runner r;
  final WeeklyActions a;
  final GrowthPlan plan;
  final StockScanner scanner;
  final StockShelf shelf;
  final Map<String,String> names=new HashMap<>();
  final Map<String,Integer> observed=new HashMap<>();
  GrowthStock(Runner r,GrowthPlan plan)throws Exception{
    this.r=r;this.plan=plan;a=new WeeklyActions(r);
    scanner=new StockScanner(r);shelf=new StockShelf(r.svc);
    for(String name:plan.need.keySet())register(name);
    for(String n:GrowthPlan.BOOK)register(n);
    for(String n:GrowthPlan.PAINT)register(n);
    for(String n:GrowthPlan.TIER3)register(n);
    JSONObject recipes=plan.d.getJSONObject("recipes");
    for(Iterator<String> it=recipes.keys();it.hasNext();){
      JSONObject cost=recipes.getJSONObject(it.next());
      for(Iterator<String> keys=cost.keys();keys.hasNext();)register(keys.next());
    }
  }
  void register(String name){
    names.put(key(name),name);
    String box=GrowthPlan.boxFor(name);
    if(!box.isEmpty())names.put(key(box),box);
  }
  static String key(String raw){return Vision.norm(GrowthPlan.normal(raw));}
  static void open(Runner r)throws Exception{
    r.home();
    r.openPage("物资库",()->r.homeScreen()?r.first(StockScanner.ENTRY,"@homeWarehouseLabel","=物资库"):null,
      ()->r.exact("物料",new Rect(70,132,230,203)),30000);
  }
  static String title(Vision v)throws Exception{
    List<Ocr.Word> words=v.words(Runner.ALL);
    String t=StockScanner.detailTitle(words,v.pixels);
    if(!t.isEmpty())return GrowthPlan.normal(t);
    for(Ocr.Word count:words){
      if(!count.text.contains("库存")||count.box.centerX()<690)continue;
      for(Ocr.Word w:words){
        int dy=w.box.centerY()-count.box.centerY();
        if(w.box.left>440&&w.box.left<570&&dy>=18&&dy<=65)return GrowthPlan.normal(w.text);
      }
    }
    return "";
  }
  static int amount(Vision v,String raw)throws Exception{
    String value=StockScanner.detailAmount(v,v.words(Runner.ALL),raw);
    return value.matches("[0-9]{1,9}")?Integer.parseInt(value):-1;
  }
  static int signature(int[] pixels,int x,int y){
    int h=0;
    for(int j=-32;j<=32;j+=9)for(int i=-32;i<=32;i+=9)
      h=31*h+(pixels[(y+j)*1280+x+i]&0xf0f0f0);
    return h;
  }
  static boolean unclearPack(String text){
    return key(text).equals(key("考核自选包IX"));
  }
  String boxHeader()throws Exception{
    String title=key(a.label(293,138,115,22));
    if(!a.text("0/1")||!a.text("可选择")||!a.text("选择"))return "";
    if(title.equals(key("考核自选包IV"))&&a.text("矿物颜料")&&a.text("海藻胶"))return "考核自选包IV";
    return "";
  }
  boolean scan(int tabId,String find)throws Exception{
    open(r);String tab=tabId<0?"物料":Stock.GROUPS[tabId];
    Point choice=a.exact(tab,144,tabId<0?173:StockScanner.CENTERS[tabId],73,24);
    if(choice==null)throw new Exception("未确认库存分类 "+tab);
    a.click(choice.x,choice.y,880);
    Set<Integer> seen=new HashSet<>();
    int last=0;
    for(int page=0;page<52;page++){
      if(!a.title("物资库")||!a.text(tab))throw new Exception("物资库页面变化");
      StockShelf.Page grid=shelf.page(r.v.pixels,tabId,scanner.stock.items);
      if(grid.rows.isEmpty()){
        if(scanner.emptyShelfLabel())break;
        throw new Exception("未确认"+tab+"列表");
      }
      int sig=0;
      for(List<StockShelf.Cell> row:grid.rows)for(StockShelf.Cell c:row){
        int x=414+150*c.col,y=c.y;
        int id=signature(r.v.pixels,x,y);sig=31*sig+id;
        if(!seen.add(id))continue;
        if(c.name!=null&&!names.containsKey(key(c.name)))continue;
        if(!a.title("物资库")||!a.text(tab)||signature(r.v.pixels,x,y)!=id)throw new Exception("物资列表已移动");
        r.progress(tab+" · 第 "+(page+1)+" 屏 · "+seen.size()+" 件");
        a.click(x,y,455);
        String t=title(r.v);
        if(t.isEmpty()){r.sleep(575);r.shot();t=title(r.v);}
        if(t.isEmpty()&&!a.text("获取途径")&&!a.text("库存"))throw new Exception("未确认物资详情");
        String name=names.get(key(t));
        // The IV ligature can look like IX in the small detail title.
        // Never map ambiguous text directly. Check the independent picker and its contents.
        if(tabId<0&&unclearPack(t)&&r.p.optBoolean("growBoxes",true)){
          Point use=a.exact("使用",824,226,58,98);
          int quantity=amount(r.v,t);
          if(use!=null&&quantity>0){
            if("考核自选包IV".equals(find))return true;
            a.click(use.x,use.y,900);
            String confirmed=boxHeader();
            if(confirmed.isEmpty())throw new Exception("未确认考核包品级");
            observed.put(confirmed,quantity);
            a.click(501,606,710);
            if(!a.title("物资库")||a.text("可选择数量"))throw new Exception("未返回物资库");
            continue;
          }
        }
        if(find!=null&&find.equals(name))return true;
        if(name!=null){
          int n=amount(r.v,t);
          if(n<0&&plan.need.containsKey(name))throw new Exception("库存数量未读清 · "+name);
          if(n>=0)observed.put(name,n);
          if(tabId==2&&name.equals("冬谷币")){a.click(1130,350,450);return true;}
        }
        a.click(1130,350,383);
        if(!a.title("物资库")||a.text("获取途径"))throw new Exception("未返回物资库");
      }
      if(grid.bottom||page>0&&last==sig)break;
      last=sig;
      r.drag(816,590,816,330,865);r.sleep(875);r.shot();
    }
    return false;
  }
  void read()throws Exception{
    r.stage("培养 · 核对材料","读取物资库");
    scan(0,null);
    if(plan.need.containsKey("冬谷币")){
      open(r);
      if(a.title("物资库")){
        a.click(914,30,620);
        if(title(r.v).equals("冬谷币")){
          int coins=amount(r.v,"冬谷币");
          if(coins>=0)observed.put("冬谷币",coins);
          a.click(1110,418,465);
        }
      }
      if(!observed.containsKey("冬谷币"))scan(2,null);
    }
    if(plan.xp>0||plan.need.containsKey(GrowthPlan.BOOK[4])||r.p.optBoolean("growBoxes",true))
      scan(-1,null);
    plan.stock.putAll(observed);
    if(plan.need.containsKey("冬谷币")&&!plan.stock.containsKey("冬谷币"))throw new Exception("冬谷币精确库存未确认，未刷取");
  }
  static boolean itemLabel(String label,String item){
    return key(label).equals(key(item))||item.contains("核定牌")&&
      (label.equals(item.substring(0,2)+"核定牌")||label.equals(item.substring(0,2)+"核定"));
  }
  void box(String item,String pack,int count)throws Exception{
    if(!scan(-1,pack))throw new Exception("未重新找到 "+pack);
    Point use=a.exact("使用",824,226,58,98);
    if(use==null||amount(r.v,title(r.v))<count)throw new Exception("物资包库存变化");
    a.click(use.x,use.y,860);
    if(!a.text("可选择")||!key(pack).equals(key(a.label(293,138,115,22))))throw new Exception("未确认物资包种类");
    if(pack.equals("考核自选包IV")&&!pack.equals(boxHeader()))throw new Exception("自选包内容不一致");
    Point pick=null;
    for(int pass=0;pass<2&&pick==null;pass++){
      if(pass>0){
        r.drag(962,316,438,316,695);r.sleep(890);r.shot();
        if(!key(pack).equals(key(a.label(293,138,115,22))))throw new Exception("滑动后自选包未确认");
      }
      for(Ocr.Word w:r.v.words(Runner.ALL))if(itemLabel(w.text,item)&&Math.abs(w.box.centerY()-399)<17)
        pick=a.exact("选择",w.box.centerX(),440,35,18);
    }
    if(pick==null||!a.text("0/1")||!a.text("可选择"))throw new Exception("未确认自选包目标 "+item);
    a.click(pick.x,pick.y,500);
    for(int i=1;i<=count;i++){
      boolean selected=false;
      for(Ocr.Word w:r.v.words(Runner.ALL))if(itemLabel(w.text,item)&&Math.abs(w.box.centerX()-pick.x)<30&&Math.abs(w.box.centerY()-400)<17)selected=true;
      String amount=a.label(567,511,60,15).replace("可选择数","");
      if(!amount.contains("/"))amount=RoleLabel.at(r.v,606,511,82,29);
      if(!a.text("1/1")||!selected||a.exact("取消",pick.x,440,38,17)==null||!amount.matches(i+"/[0-9]+"))
        throw new Exception("自选包选项或数量变化，未提交");
      if(i<count)a.click(1071,511,360);
    }
    if(!key(pack).equals(key(a.label(293,138,115,22)))||a.exact("取消",pick.x,440,38,17)==null)
      throw new Exception("提交前未确认自选包");
    a.submit(new Point(775,606));
    if(a.text("可选择数量"))throw new Exception("未确认自选包使用结果");
  }
  void exchange()throws Exception{
    open(r);a.click(146,245,790);
    if(!a.title("物资库"))throw new Exception("未确认资源页");
    for(int col=0;col<6;col++){
      a.click(414+150*col,180,540);
      if(!a.text("库存")&&!a.text("获取途径"))throw new Exception("未确认物资信息");
      for(Ocr.Word w:r.v.words(Runner.ALL))if(w.text.contains("物质交换机")){
        Point go=a.exact("前往",842,w.box.centerY(),42,16);
        if(go==null)continue;
        a.click(go.x,go.y,1470);
        if(a.title("物质交换机"))return;
        throw new Exception("未到达物质交换机");
      }
      a.click(1133,360,493);
    }
    throw new Exception("未找到物质交换机入口");
  }
  void acquire(GameData game)throws Exception{
    if(!plan.blocked.isEmpty())throw new Exception("无可用来源或未开启刷取 · "+GrowthPlan.summary(plan.blocked));
    Map<String,Integer> left=new HashMap<>(plan.boxes);
    for(String name:plan.use.keySet()){
      String pack=plan.use.get(name);
      int n=Math.min(left.get(pack),plan.need.get(name)-plan.stock.getOrDefault(name,0));
      if(n>0){box(name,pack,n);GrowthPlan.add(left,pack,-n);}
    }
    farm(game,new BattleFavor(r));
    for(String name:plan.craft.keySet()){
      int n=plan.craft.get(name);
      while(n>0){
        exchange();
        int batch=Math.min(20,n);
        new WeeklyExchange(a).make(name,batch);
        n-=batch;
      }
    }
  }

  private void farm(GameData game,BattleFavor gains)throws Exception{
    for(Map.Entry<String,Integer> e:plan.farm.entrySet()){
      JSONArray stage=game.stages.getJSONArray(game.index(e.getKey()));
      int price=stage.getInt(3),remaining=e.getValue();
      while(remaining>0){
        r.home();r.shot();
        SweepEnergy meter=new SweepEnergy(r,price);
        int balance=meter.balance(true);
        if(balance<0)throw new Exception("未读取体力，已停止");
        if(balance<price&&r.p.optBoolean("growMedicine")){
          if(!r.homeScreen()||r.tpl("homeEnergyIcon")==null)throw new Exception("未确认体力入口");
          r.navigate(r.v.anchored(1221,295,1280,0));
          new EventMedicine(r).useOne("培养",balance,price);
          r.shot();balance=meter.balance(true);
        }
        if(balance<price)throw new Exception("体力不足，已停止");
        int n=Math.min(10,Math.min(remaining,balance/price));
        JSONObject config=new JSONObject(r.p.toString()).put(GameData.KEY,e.getKey()).put("runs",n);
        r.stage("培养 · 补齐材料",stage.getString(2)+" ×"+n);
        String result=new Play(r,game,config).stamina(gains);
        if(!result.endsWith("已结算 "+n+" 次"))throw new Exception(result+"，停止后续消耗");
        remaining-=n;
      }
    }
  }
}
