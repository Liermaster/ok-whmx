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
  final Map<String,Integer> observed=new LinkedHashMap<>();
  final Set<String> resourceNames=new HashSet<>();
  final Set<String> uncertain=new LinkedHashSet<>();
  int direct,details;
  boolean resourcesComplete,materialsComplete;
  GrowthStock(Runner r,GrowthPlan plan)throws Exception{
    this.r=r;this.plan=plan;a=new WeeklyActions(r);
    scanner=new StockScanner(r);shelf=new StockShelf(r.svc);
    for(Stock.Item item:scanner.stock.items)if(item.group.equals("资源"))resourceNames.add(key(item.name));
    for(String name:plan.need.keySet())register(name);
    if(plan.xp>0)for(String name:plan.equipment?GrowthPlan.PAINT:GrowthPlan.BOOK)register(name);
    if(r.p.optBoolean("growMake",true)){
      JSONObject recipes=plan.d.getJSONObject("recipes");
      for(String name:plan.need.keySet()){
        JSONObject row=recipes.optJSONObject(name);
        if(row==null)continue;
        for(Iterator<String> it=row.keys();it.hasNext();){
          String key=it.next();
          if(key.startsWith("任意考核素材"))for(String n:GrowthPlan.alternatives(key))register(n);
          else register(key);
        }
      }
    }
  }
  void register(String name){
    names.put(key(name),name);
    String box=GrowthPlan.boxFor(name);
    if(!box.isEmpty()&&r.p.optBoolean("growBoxes",true))names.put(key(box),box);
  }
  static String key(String raw){return Vision.norm(GrowthPlan.normal(raw));}
  static void open(Runner r)throws Exception{
    r.home();
    r.openPage("物资库",()->r.homeScreen()?r.first(StockScanner.ENTRY,"@homeWarehouseLabel","=物资库"):null,
      ()->r.exact("物料",new Rect(70,132,230,203)),30000);
  }
  static String title(Vision v)throws Exception{
    List<Ocr.Word> words=v.words(Runner.ALL);
    MaterialCard card=MaterialCard.find(v,words);
    if(card!=null){
      String choice=card.resolve(v,words);
      if(choice!=null)return choice;
    }
    String t=StockScanner.detailTitle(words,v.pixels);
    if(!t.isEmpty()){
      if(t.contains("核定牌")||t.contains("资质证明"))
        for(Ocr.Word w:words)if(key(w.text).equals(key(t))){
          String k=GrowthAudit.materialTitle(v,w,words);
          if(k.isEmpty())return "";
          if(!key(t).equals(k))return k.replace("i","I").replace("v","V");
        }
      return GrowthPlan.normal(t);
    }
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
  // Track an inventory tile by its picture while inertia settles. Exclude
  // level, stack count, badge and the left-hand lock from the sample.
  static final class Tile {
    final int x,y;
    final long layout;
    final int[] samples=new int[81];
    Tile(Vision v,int x,int y){
      this.x=x;this.y=y;this.layout=v.layoutVersion;
      int at=0;
      for(int j=-4;j<=4;j++)for(int i=-4;i<=4;i++)samples[at++]=pixel(v,x,y,i,j);
    }
    int pixel(Vision v,int cx,int cy,int i,int j){
      int px=cx+Math.round(i*7*v.unitX()),py=cy+Math.round(j*7*v.unitY());
      return v.pixels[py*1280+px];
    }
    Point relocate(Vision v){
      if(layout!=v.layoutVersion)return null;
      int best=Integer.MAX_VALUE;Point found=null;
      for(int dy=-18;dy<=18;dy++)for(int dx=-2;dx<=2;dx++){
        int cx=x+dx,cy=y+dy;
        if(cx<33||cx>1247||cy<v.middleY(149)||cy>v.middleY(655))continue;
        int difference=0,n=0,busy=0;
        for(int j=-4;j<=4;j++)for(int i=-4;i<=4;i++){
          int a=samples[n++],b=pixel(v,cx,cy,i,j);
          int d=Math.abs((a>>16&255)-(b>>16&255))+Math.abs((a>>8&255)-(b>>8&255))+Math.abs((a&255)-(b&255));
          difference+=d;
          if(d>106)busy++;
        }
        int score=difference+Math.abs(dy)*35+Math.abs(dx)*85;
        if(busy<=12&&difference<=81*53&&score<best){best=score;found=new Point(cx,cy);}
      }
      return found;
    }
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
    String title=key(r.v.middle.label(293,138,115,22));
    if(!a.text("0/1")||!a.text("可选择")||!a.text("选择"))return "";
    if(title.equals(key("考核自选包IV"))&&a.text("矿物颜料")&&a.text("海藻胶"))return "考核自选包IV";
    return "";
  }
  // Use only the interior of the illustration; counters and limited-time ribbons
  // change independently. A different illustration falls back to the detail card.
  static String stamp(int[] pixels,int x,int y,int group){
    long hash=0xcbf29ce484222325L;
    for(int j=-26;j<=27;j+=5)for(int i=-36;i<=36;i+=5){
      int c=pixels[(y+j)*1280+x+i];
      hash=(hash^(c&0xf8f8f8))*0x100000001b3L;
    }
    return "growthIcon2/"+group+"/"+Long.toHexString(hash);
  }
  static int direct(Vision v,StockShelf.Cell c)throws Exception{
    int left=c.x-58;
    if(v.unitX()!=1f||v.unitY()!=1f||left!=356+150*c.col){
      int x=c.x+Math.round(11*v.unitX()),y=v.middleY(c.y+50);
      String a=Stock.quantity(RoleLabel.at(v,x,y,100,23));
      if(!a.matches("[0-9]{1,9}"))return -1;
      for(Ocr.Word w:v.words(Runner.ALL))
        if(Math.abs(w.box.centerY()-y)<11*v.unitY()&&Math.abs(w.box.centerX()-x)<47*v.unitX()
            &&Stock.quantity(w.text).equals(a))return Integer.parseInt(a);
      return -1;
    }
    String line=Stock.quantity(RoleLabel.at(v,left+69,c.y+50,100,23));
    String full="";
    for(Ocr.Word w:v.words(Runner.ALL)){
      if(Math.abs(w.box.centerY()-c.y-50)>10||w.box.centerX()<left+48||w.box.centerX()>left+124)continue;
      full=Stock.quantity(w.text);if(!full.isEmpty())break;
    }
    if(full.endsWith("万")||full.endsWith("亿")||line.endsWith("万")||line.endsWith("亿"))return -1;
    if(line.equals(full)&&line.matches("[0-9]{1,9}"))return Integer.parseInt(line);
    if(!line.isEmpty()&&!full.isEmpty())return -1;
    String q=StockScanner.readQuantity(v,new StockScanner.Hit(c.name,left,c.y-42,1));
    return q.matches("[0-9]{1,9}")&&(q.equals(line)||q.equals(full))?Integer.parseInt(q):-1;
  }
  void note(String name,int n)throws Exception{
    Integer last=observed.get(name);
    if(last!=null&&last!=n)throw new Exception("库存变化 · "+name+"，请重新核算");
    observed.put(name,n);
  }
  boolean enough(int tabId){
    if(tabId==2)return observed.containsKey("冬谷币");
    for(String n:names.values()){
      if(n.equals("冬谷币")||observed.containsKey(n))continue;
      if(tabId==0&&n.contains("自选包")||tabId<0&&resourceNames.contains(key(n)))continue;
      return false;
    }
    return true;
  }
  static boolean selected(Vision v,int group){
    int match=0;
    for(int i=-1;i<Stock.GROUPS.length;i++){
      int row=i==-1?173:StockScanner.CENTERS[i],bright=0;
      for(int dx=185;dx<230;dx+=4)for(int dy=-12;dy<=12;dy+=6){
        int color=v.west.pixel(dx,row+dy);
        if(android.graphics.Color.red(color)>145&&android.graphics.Color.green(color)>126)bright++;
      }
      if(i==group){if(bright<39)return false;match++;}
      else if(bright>28)return false;
    }
    return match==1;
  }
  void select(int group,String tab)throws Exception{
    int y=group<0?173:StockScanner.CENTERS[group];
    r.openPage("物资库 · "+tab,()->{
      if(!a.title("物资库")||a.text("获取途径")||a.text("副属性")||selected(r.v,group))return null;
      return a.exact(tab,144,y,73,24);
    },()->a.title("物资库")&&selected(r.v,group)&&a.exact(tab,144,y,73,24)!=null?new Point():null,22000);
    r.sleep(390);r.watch();
    if(!a.title("物资库")||!selected(r.v,group))throw new Exception("未确认已进入"+tab+"分类");
  }
  boolean scan(int tabId,String find)throws Exception{
    if(!a.title("物资库")||a.text("库存")||a.text("获取途径"))open(r);
    String tab=tabId<0?"物料":Stock.GROUPS[tabId];
    select(tabId,tab);
    Set<String> seen=new HashSet<>();
    StockShelf.Coverage coverage=new StockShelf.Coverage();
    boolean complete=false;
    int last=0;
    int reflows=0;
    pages:for(int page=0;page<52;page++){
      if(!a.title("物资库")||!selected(r.v,tabId))throw new Exception("物资库页面变化");
      StockShelf.Page grid=shelf.page(r.v,tabId,scanner.stock.items);
      if(grid.rows.isEmpty()){
        if(scanner.emptyShelfLabel()){r.sleep(225);r.shot();complete=page==0&&scanner.emptyShelfLabel();break;}
        throw new Exception("未确认"+tab+"列表");
      }
      int sig=0;
      for(List<StockShelf.Cell> row:grid.rows)for(StockShelf.Cell c:row){
        if(find==null&&enough(tabId)){MaterialLedger.observe(scanner.stock,observed);return true;}
        int x=c.x,y=r.v.middleY(c.y);
        int id=signature(r.v.pixels,x,y);sig=31*sig+id;
        String mark=stamp(r.v.pixels,x,y,tabId);
        if(c.name==null){
          String learned=scanner.stock.db.getString(mark,"");
          if(!learned.isEmpty())c.name=learned;
        }
        if(c.name!=null){
          c.key=key(c.name);
          String wanted=names.get(c.key);
          if(wanted==null||find!=null&&!find.equals(wanted)||find==null&&observed.containsKey(wanted))continue;
          if(find==null&&!wanted.equals("冬谷币")){
            int q=direct(r.v,c);
            if(q>=0){note(wanted,q);direct++;continue;}
          }
        }
        if(!seen.add(mark))continue;
        if(!a.title("物资库")||!selected(r.v,tabId))throw new Exception("物资分类已变化");
        r.progress(tab+" · 第 "+(page+1)+" 屏 · 已确认 "+observed.size()+" 种");
        details++;
        Tile tile=new Tile(r.v,x,y);
        if(!ViewEntry.open(r,tab+" · 第 "+(page+1)+" 屏物资详情",new Point(x,y),530,()->
            a.title("物资库")&&selected(r.v,tabId)?tile.relocate(r.v):null,
            ()->a.text("获取途径")||a.text("库存")||!title(r.v).isEmpty(),false)){
          if(reflows<4&&a.title("物资库")&&selected(r.v,tabId)){
            reflows++;seen.remove(mark);
            r.log("培养 · "+tab+"列表未打开详情，重新定位 "+x+","+y+" · 第 "+reflows+" 次");
            r.sleep(460);r.watch();continue pages;
          }
          throw new Exception("未确认"+tab+"物资详情 "+x+","+y+"，未按空库存记录");
        }
        String t=title(r.v);
        if(t.isEmpty()){r.sleep(575);r.shot();t=title(r.v);}
        if(t.isEmpty()&&!a.text("获取途径")&&!a.text("库存"))throw new Exception("未确认物资详情");
        String name=names.get(key(t));
        if(find!=null&&!find.equals(name))name=null;
        if(!t.isEmpty()&&!unclearPack(t)&&t.length()>=2&&t.length()<=24&&a.text("库存")){
          c.key=key(t);
          if(c.name!=null&&!key(c.name).equals(c.key))scanner.stock.db.edit().remove(mark).apply();
          else if(amount(r.v,t)>=0&&t.matches("[\\p{IsHan}A-Za-z0-9·—-]+"))
            scanner.stock.db.edit().putString(mark,t).apply();
        }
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
            if(find==null)note(confirmed,quantity);
            c.key=key(confirmed);
            scanner.stock.db.edit().putString(mark,confirmed).apply();
            r.v.middle.click(a,501,606,710);
            if(!a.title("物资库")||a.text("可选择数量"))throw new Exception("未返回物资库");
            continue;
          }
        }
        if(find!=null&&find.equals(name))return true;
        if(name!=null){
          int n=amount(r.v,t);
          if(n<0&&plan.need.containsKey(name))throw new Exception("库存数量未读清 · "+name);
          if(n>=0)note(name,n);else uncertain.add(name);
          if(tabId==2&&name.equals("冬谷币")){r.v.middle.click(a,1130,350,450);return true;}
        }
        r.v.middle.click(a,1130,350,450);
        for(int j=0;j<6&&(!a.title("物资库")||!selected(r.v,tabId)||a.text("获取途径"));j++){
          if(j==3&&!t.isEmpty()&&t.equals(title(r.v))&&(a.text("库存")||a.text("获取途径")))
            r.navigate(r.v.middle.at(1130,350));
          r.sleep(280);r.watch();
        }
        if(!a.title("物资库")||!selected(r.v,tabId)||a.text("获取途径"))throw new Exception("未返回物资库");
      }
      reflows=0;
      coverage.add(grid);
      if(find==null)MaterialLedger.observe(scanner.stock,observed);
      if(grid.bottom){complete=coverage.complete();break;}
      if(page>0&&last==sig)break;
      last=sig;
      r.listDrag(()->a.title("物资库")&&selected(r.v,tabId)&&!a.text("获取途径"),816,590,816,335,845);r.sleep(1050);r.shot();
    }
    if(tabId==0)resourcesComplete=complete;
    if(tabId<0)materialsComplete=complete;
    return false;
  }
  void read()throws Exception{
    r.stage("培养 · 核对材料","读取物资库");
    if(!enough(0))scan(0,null);
    // A box is unnecessary when all tracked inputs are already available.
    if(plan.xp==0)for(String name:plan.need.keySet()){
      String pack=GrowthPlan.boxFor(name);
      if(pack.isEmpty()||observed.getOrDefault(name,0)<plan.need.get(name))continue;
      boolean another=false;
      for(String n:names.values())if(!name.equals(n)&&pack.equals(GrowthPlan.boxFor(n))&&
          (!observed.containsKey(n)||observed.get(n)<plan.need.getOrDefault(n,0)))another=true;
      if(!another)names.remove(key(pack));
    }
    if(plan.need.containsKey("冬谷币")){
      if(!a.title("物资库"))open(r);
      if(a.title("物资库")){
        r.v.header.click(a,914,30,620);
        if(title(r.v).equals("冬谷币")){
          int coins=amount(r.v,"冬谷币");
          if(coins>=0){
            r.sleep(200);r.shot();
            if(title(r.v).equals("冬谷币")&&amount(r.v,"冬谷币")==coins)note("冬谷币",coins);
          }
          r.v.middle.click(a,1110,418,465);
        }
      }
      if(!observed.containsKey("冬谷币"))scan(2,null);
    }
    boolean extra=false;
    for(String n:names.values())if(!observed.containsKey(n)&&!resourceNames.contains(key(n))&&!n.equals("冬谷币")){extra=true;break;}
    if(extra)scan(-1,null);
    for(String name:names.values()){
      if(observed.containsKey(name)||name.equals("冬谷币"))continue;
      boolean complete=resourceNames.contains(key(name))?resourcesComplete:
          name.contains("自选包")?materialsComplete:materialsComplete&&resourcesComplete;
      if(complete&&!uncertain.contains(name))note(name,0);else uncertain.add(name);
    }
    if(plan.need.containsKey("冬谷币")&&!observed.containsKey("冬谷币"))uncertain.add("冬谷币");
    MaterialLedger.observe(scanner.stock,observed);
    plan.stock.putAll(observed);
    uncertain.removeAll(observed.keySet());
    plan.uncertain.addAll(uncertain);
    r.log("培养 · 图标直读 "+direct+" 种 · 详情核对 "+details+" 次"+
        (uncertain.isEmpty()?"":" · 待核对 "+String.join("、",uncertain)));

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
    if(!a.text("可选择")||!key(pack).equals(key(r.v.middle.label(293,138,115,22))))throw new Exception("未确认物资包种类");
    if(pack.equals("考核自选包IV")&&!pack.equals(boxHeader()))throw new Exception("自选包内容不一致");
    Point pick=null;
    for(int pass=0;pass<2&&pick==null;pass++){
      if(pass>0){
        r.listDrag(()->key(pack).equals(key(r.v.middle.label(293,138,115,22))),962,316,438,316,695);r.sleep(890);r.shot();
        if(!key(pack).equals(key(r.v.middle.label(293,138,115,22))))throw new Exception("滑动后自选包未确认");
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
      if(i<count)r.v.middle.click(a,1071,511,360);
    }
    if(!key(pack).equals(key(r.v.middle.label(293,138,115,22)))||a.exact("取消",pick.x,440,38,17)==null)
      throw new Exception("提交前未确认自选包");
    Map<String,Integer> delta=new LinkedHashMap<>();
    delta.put(pack,-count);delta.put(item,count);
    MaterialLedger income=a.change(r.v.middle.at(775,606),"使用自选包",delta);r.sleep(400);r.shot();
    if(a.text("可选择数量")||!a.title("物资库"))throw new Exception("未确认自选包使用结果");
    income.confirmed();
  }
  void exchange()throws Exception{
    open(r);select(0,"资源");
    if(!a.title("物资库"))throw new Exception("未确认资源页");
    StockShelf.Page grid=shelf.page(r.v,0,scanner.stock.items);
    if(grid.rows.isEmpty())throw new Exception("资源列表未读清");
    for(StockShelf.Cell c:grid.rows.get(0)){
      int x=c.x,y=r.v.middleY(c.y);
      if(x<32||x>=1248||y<32||y>=688)continue;
      int id=signature(r.v.pixels,x,y);
      long layout=r.v.layoutVersion;
      if(!ViewEntry.open(r,"资源详情",new Point(x,y),540,()->layout==r.v.layoutVersion&&a.title("物资库")
          &&signature(r.v.pixels,x,y)==id?new Point(x,y):null,()->a.text("库存")||a.text("获取途径"),false))
        throw new Exception("未确认物资信息");
      if(!a.text("库存")&&!a.text("获取途径"))throw new Exception("未确认物资信息");
      for(Ocr.Word w:r.v.words(Runner.ALL))if(w.text.contains("物质交换机")){
        Point go=a.exact("前往",842,w.box.centerY(),42,16);
        if(go==null)continue;
        String original=title(r.v);
        if(ViewEntry.open(r,"物质交换机",go,1470,()->{
          if(original.isEmpty()||!original.equals(title(r.v))||!a.text("获取途径"))return null;
          for(Ocr.Word label:r.v.words(Runner.ALL))if(label.text.contains("物质交换机"))
            return a.exact("前往",842,label.box.centerY(),42,16);
          return null;
        },()->a.title("物质交换机"),false))return;
        throw new Exception("未到达物质交换机");
      }
      r.v.middle.click(a,1133,360,493);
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
        if(new WeeklyExchange(a).make(name,batch)!=null)throw new Exception("合成回执待核对，暂停下一批");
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
        for(int check=0;balance<0&&check<3;check++){
          r.sleep(325);r.watch();
          if(r.homeScreen())balance=meter.balance(true);
        }
        if(balance<0)throw new Exception("未读取体力，已停止");
        // Refill only if even one run cannot start. For a long verified plan,
        // combine up to two single doses, each confirmed independently.
        int target=balance<price&&remaining>=4?Math.min(100,price*4):price;
        for(int doses=0;doses<2&&balance<target&&r.p.optBoolean("growMedicine");doses++){
          if(!r.homeScreen()||r.tpl("homeEnergyIcon")==null)throw new Exception("未确认体力入口");
          EventMedicine medicines=new EventMedicine(r);
          r.openPage("活力值药剂",()->r.homeScreen()&&r.tpl("homeEnergyIcon")!=null?
              r.v.anchored(1221,295,1280,0):null,
              ()->medicines.active()||medicines.paying()?new Point():null,17000);
          int prior=balance;
          medicines.useOne("培养",balance,target);
          r.shot();balance=meter.balance(true);
          if(balance<=prior)throw new Exception("体力恢复未核实，未重复用药");
        }
        if(balance<price)throw new Exception("体力不足，已停止");
        int n=Math.min(10,Math.min(remaining,balance/price));
        JSONObject config=new JSONObject(r.p.toString()).put(GameData.KEY,e.getKey()).put("runs",n);
        r.stage("培养 · 补齐材料",stage.getString(2)+" ×"+n);
        String result=new Play(r,game,config).stamina(gains);
        if(!result.endsWith("已结算 "+n+" 次"))throw new Exception(result+"，停止后续消耗");
        remaining-=n;
        r.log("培养 · "+stage.getString(2)+" 已结算 "+n+" 次，剩余 "+remaining+" 次");
      }
    }
  }
}
