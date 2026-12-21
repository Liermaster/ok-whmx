package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.text.InputType;
import android.widget.*;
import java.util.*;
import org.json.*;
import static cn.wuhua.daybook.SeasonBook.*;
import static cn.wuhua.daybook.TradeProject.num;

final class SeasonProject {
  static void market(Main m){m.tradeTab=2;m.go(Main.TRADE);}
  static String summary(Main m){
    SeasonBook b=new SeasonBook(m.store,m.p);
    if(!b.live())return b.summary();
    if(m.page==Main.STORY)return b.data.optLong("storyTime")==0?"请先刷新活动剧情":
        b.data.optString("story")+" · 已处理 "+b.count()+" / "+b.chapters().length()+" 节";
    if(b.pending()!=null)return "核对余额和限购，不会继续兑换";
    return b.plan().length()==0?"未保存活动清单":b.plan().length()+" 项 · "+b.coin()+" ×"+total(b.items(),b.plan());
  }
  static void status(Main m,LinearLayout container){
    SeasonBook b=new SeasonBook(m.store,m.p);
    TextView status=m.secondary(b.summary(),13);m.pad(status,14,7);container.addView(status);
  }
  static void library(Main m){
    SeasonBook b=new SeasonBook(m.store,m.p);
    m.heading(m.content,"活动资料");
    LinearLayout card=m.card(m.content);
    m.option(card,"读取活动商店",b.live()?b.name()+" · "+(b.data.optBoolean("verified")?b.items().size()+" 种商品":"待核对"):"只查本期代币和货架",()->m.startSpecial("seasonRead"));
    m.divider(card);
    m.option(card,"读取剧情目录","只查本期章节",()->m.startSpecial("seasonChapters"));
    m.divider(card);
    m.option(card,b.coin().isEmpty()?"活动代币":b.coin(),"本期首次 "+num(b.data.optInt("first",-1))+"  ·  "+(b.data.optBoolean("estimate")?"预计 ":"当前 ")+num(b.balance())+"  ·  "+TradeBook.stamp(b.data.optLong("time")),()->market(m));
  }
  static void draw(Main m,boolean story){
    SeasonBook b=new SeasonBook(m.store,m.p);
    m.space(m.content,12);
    LinearLayout head=m.row(m.content);m.pad(head,0,4);
    LinearLayout title=m.column();m.stretch(head,title);
    title.addView(m.text(b.live()?b.name()+" · "+b.data.optString(story?"story":"shop",story?"活动剧情":"活动商店"):"读取本期活动",17,true));
    title.addView(m.secondary(b.live()?"预计 "+TradeBook.stamp(b.data.optLong("until"))+" 结束（北京时间）":story?"识别当前活动和章节":"识别当前活动、代币和商品",12));
    String refresh=story?"seasonChapters":"seasonRead";
    head.addView(m.action("刷新",R.drawable.ui_search,false,()->m.startSpecial(refresh)));
    m.space(m.content,10);
    if(b.pending()!=null&&!story)pending(m,b);
    if(!b.live()||!(story?b.data.optLong("storyTime")>0:b.data.optBoolean("verified"))){
      LinearLayout box=m.card(m.content);m.pad(box,15,14);
      box.addView(m.text(story?"尚未确认本期章节":"尚未确认本期货架",16,true));
      m.space(box,6);
      box.addView(m.secondary(story?"仅读取章节目录，不播放剧情。":"仅读取本期商店、代币余额和限购。不会兑换商品。",14));
      if(story){m.space(box,8);box.addView(m.secondary("直接开始剧情会先确认并读取当前活动，随后处理未完成章节。",13));}
      m.space(box,12);box.addView(m.action(story?"读取剧情目录":"读取活动商店",R.drawable.ui_search,true,()->m.startSpecial(refresh)));return;
    }
    if(story)story(m,b);else shop(m,b);
  }
  static void pending(Main m,SeasonBook b){
    JSONObject p=b.pending();
    int before=p.optInt("before"),cost=p.optInt("cost");
    String detail=p.optString("name")+" ×"+p.optInt("qty")+"  ·  "+p.optString("coin")+" "+num(before)+" → "+num(before-cost);
    LinearLayout block=m.card(m.content);
    m.option(block,"上次扣款待核实 · 点击查看",detail,()->new AlertDialog.Builder(m)
      .setTitle("核对上次兑换").setMessage(detail+"\n预计扣除 "+num(cost)+"。自动核对只读取本期余额和限购，核实后保留未兑换的商品，不会继续下单。")
      .setNegativeButton("取消",null)
      .setPositiveButton("自动核对",(d,i)->{if(!m.active())m.startSpecial("seasonRead");})
      .setNeutralButton("手动处理",(d,i)->new AlertDialog.Builder(m).setTitle("已在游戏内核实扣款？")
        .setMessage("这会清除待核实记录和原清单。若没有确认游戏中的实际结果，请先自动核对。")
        .setNegativeButton("取消",null).setPositiveButton("已核实，清空清单",(dialog,which)->{
          if(m.active())return;
          b.data.remove("receipt");b.plan(new JSONObject());Store.put(b.data,"verified",false);save(m,b);
        }).show()).show());
    m.space(m.content,9);
  }
  static void story(Main m,SeasonBook b){
    JSONArray rows=b.chapters();
    int limit=m.p.optInt("seasonLimit");
    LinearLayout block=m.card(m.content);
    m.option(block,"本次处理",limit==0?"全部未处理章节":limit+" 节",()->{
      List<String> n=new ArrayList<>();n.add("全部未处理章节");for(int j=1;j<=rows.length();j++)n.add(j+" 节");
      m.select("本次处理数量",n,k->{if(!m.active()){Store.put(m.p,"seasonLimit",k);m.persist();m.redraw();}});
    });
    m.divider(block);
    TextView info=m.secondary("换期自动重读并跳过剧情，同期只处理新增或未完成的章节。游戏没有标明已读时，首次可能重看。遇到消耗或选择分支会暂停。",13);m.pad(info,14,10);block.addView(info);
    LinearLayout bar=m.row(m.content);m.pad(bar,0,9);
    m.stretch(bar,m.text("已处理  "+b.count()+" / "+rows.length()+" 节",15,true));
    if(b.count()>0)bar.addView(m.action("重置进度",0,false,()->new AlertDialog.Builder(m).setTitle("重置本期剧情记录？")
      .setMessage("仅清除助手保存的本期章节进度。").setNegativeButton("取消",null)
      .setPositiveButton("重置",(d,i)->{if(!m.active()){b.data.remove("seen");save(m,b);}}).show()));
    LinearLayout list=m.card(m.content);
    for(int i=0;i<rows.length();i++){
      String name=rows.optString(i);if(i>0)m.divider(list);
      LinearLayout line=m.row(list);m.pad(line,14,11);
      TextView n=m.secondary(String.format(Locale.ROOT,"%02d",i+1),13);line.addView(n);m.space(line,12);
      m.stretch(line,m.text(name,15,true));
      TextView tag=m.text(b.seen(name)?"已处理":"待处理",13,true);m.pad(tag,10,6);
      tag.setTextColor(b.seen(name)?m.green:m.amber);tag.setBackground(m.shape(b.seen(name)?m.soft:0xfffff1da,8,false));line.addView(tag);
    }
  }
  static boolean save(Main m,SeasonBook b){
    try{b.save();m.seasonDraft=null;m.redraw();return true;}
    catch(IllegalStateException e){m.toast(e.getMessage());return false;}
  }
  static void shop(Main m,SeasonBook b){
    Map<String,Item> items=b.items();
    boolean keep=m.seasonDraft!=null&&b.account.equals(m.seasonOwner)&&b.revision.equals(m.seasonRevision);
    JSONObject draft;
    try{draft=new JSONObject((keep?m.seasonDraft:b.plan()).toString());}
    catch(JSONException e){m.toast("读取本期兑换清单失败");return;}
    m.seasonDraft=draft;m.seasonOwner=b.account;m.seasonRevision=b.revision;
    LinearLayout side=m.details==null?m.content:m.details;
    if(m.details!=null)m.heading(side,"本期预算");
    LinearLayout box=m.card(side),r=m.row(box);m.pad(r,14,13);
    LinearLayout desc=m.column();m.stretch(r,desc);
    desc.addView(m.text(b.coin()+"    "+(b.data.optBoolean("estimate")?"预计 ":"")+num(b.balance()),17,true));m.space(desc,5);
    desc.addView(m.secondary("首次 "+num(b.data.optInt("first"))+"   ·   "+TradeBook.stamp(b.data.optLong("time")),13));
    TextView forecast=m.text("",14,true);m.pad(forecast,14,11);forecast.setBackgroundColor(m.soft);box.addView(forecast);
    TextView totals=m.secondary("",13);m.pad(totals,14,9);box.addView(totals);
    ArrayList<Runnable> refresh=new ArrayList<>();
    Runnable update=()->{
      long amount=total(items,draft);
      forecast.setText("清单需 "+amount+"   ·   "+(b.balance()>=amount?"预计剩余 "+(b.balance()-amount):"上次余额不足，兑换前刷新"));
      totals.setText(draft.length()+" 项已选   ·   "+(b.plan().toString().equals(draft.toString())?(draft.length()==0?"按兑换次数选择":"清单已保存"):"清单待保存"));
      for(Runnable fn:refresh)fn.run();
    };
    Runnable commit=()->{
      if(m.active()){m.toast("请等待当前任务结束");return;}
      String issue=draft.length()==0?null:b.issue(draft,false);if(issue!=null){m.toast(issue);return;}
      b.plan(draft);if(save(m,b))m.toast("本期兑换清单已保存");
    };
    LinearLayout bar=m.row(m.content);m.pad(bar,0,6);
    if(m.details!=null)m.stretch(bar,m.text(items.size()+" 种商品",15,true));
    bar.addView(m.action("全选可兑",0,false,()->{
      for(Item o:items.values())if(o.left>0&&!draft.has(o.id)&&total(items,draft)+o.price<=b.balance())Store.put(draft,o.id,1);
      update.run();
    }));
    m.space(bar,5);bar.addView(m.action("清空",0,false,()->{for(Item o:items.values())draft.remove(o.id);update.run();}));
    m.space(bar,5);
    if(m.details==null)m.stretch(bar,m.action("保存清单",0,true,commit));
    else {m.space(side,12);side.addView(m.action("保存清单",R.drawable.ui_check,true,commit));
      m.space(side,12);side.addView(m.secondary("先刷新余额，再按货架顺序兑换。价格或限购不符时暂停。",13));}
    LinearLayout list=m.card(m.content);boolean first=true;
    for(Item o:items.values()){
      if(!first)m.divider(list);first=false;
      LinearLayout row=m.row(list);m.pad(row,7,9);
      CheckBox box1=new CheckBox(m);box1.setButtonTintList(android.content.res.ColorStateList.valueOf(m.green));
      box1.setContentDescription(o.name+" 单价 "+o.price);row.addView(box1,m.lp(38,44));
      if(!o.name.matches(".*(?:头像|徽章|合同).*")||o.name.equals("特调合同（特出）"))m.picture(row,o.name,35);
      LinearLayout title=m.column();m.stretch(row,title);title.addView(m.text(o.name,14,true));m.space(title,4);
      TextView detail=m.secondary("",12);title.addView(detail);
      TextView minus=TradeProject.step(m,row,"−"),q=TradeProject.step(m,row,""),plus=TradeProject.step(m,row,"＋");
      q.setMinWidth(m.dp(40));q.setBackground(m.shape(m.soft,8,false));
      java.util.function.IntConsumer set=n->{
        if(m.active())return;
        if(n<1)draft.remove(o.id);else if(n<=(Integer)q.getTag())Store.put(draft,o.id,n);
        update.run();
      };
      box1.setOnClickListener(t->set.accept(box1.isChecked()?1:0));title.setOnClickListener(t->{if(box1.isEnabled())box1.performClick();});
      minus.setOnClickListener(t->set.accept(draft.optInt(o.id)-1));plus.setOnClickListener(t->set.accept(draft.optInt(o.id)+1));
      q.setOnClickListener(t->{
        int cap=(Integer)q.getTag();EditText edit=new EditText(m);edit.setInputType(InputType.TYPE_CLASS_NUMBER);edit.setText(""+draft.optInt(o.id));edit.selectAll();
        new AlertDialog.Builder(m).setTitle(o.name+" · 兑换次数").setView(edit).setNegativeButton("取消",null)
          .setNeutralButton("最大 "+cap,(d,i)->set.accept(cap)).setPositiveButton("确定",(d,i)->{
            try{int n=Integer.parseInt(edit.getText().toString());if(n>=0&&n<=cap)set.accept(n);else m.toast("最多 "+cap+" 次");}
            catch(NumberFormatException ex){m.toast("请输入兑换次数");}
          }).show();
      });
      refresh.add(()->{
        int n=draft.optInt(o.id),cap=Math.min(o.left,MAX);
        q.setTag(cap);q.setText(""+n);q.setEnabled(cap>0);minus.setEnabled(n>0);plus.setEnabled(n<cap);
        box1.setChecked(n>0);box1.setEnabled(n>0||cap>0);
        minus.setAlpha(n>0?1:.3f);plus.setAlpha(n<cap?1:.3f);row.setBackgroundColor(n>0?0xfff0faf4:0);
        detail.setText("单价 "+o.price+"  ·  "+(o.limit==0?"不限购":o.left==0?"已兑完":"剩余 "+(o.left-n)+" 次")+(n>0?"   −"+(long)o.price*n:""));
      });
    }
    update.run();
  }
  static void start(Main m,boolean story){
    SeasonBook b=new SeasonBook(m.store,m.p);
    if(story){m.startSpecial("seasonStory");return;}
    if(b.pending()!=null){m.startSpecial("seasonRead");return;}
    if(!b.live()){m.toast("请先读取本期活动");return;}
    if(!b.revision.equals(m.seasonRevision)||m.seasonDraft==null||!b.plan().toString().equals(m.seasonDraft.toString())){
      m.toast("请先保存本期清单并核对余额");return;
    }
    String issue=b.issue(b.plan(),false);if(issue!=null){m.toast(issue);return;}
    StringBuilder lines=new StringBuilder();
    for(Item o:b.items().values()){
      int q=b.plan().optInt(o.id);if(q>0)lines.append(o.name).append(" ×").append(q).append("   −").append((long)o.price*q).append('\n');
    }
    long amount=total(b.items(),b.plan());
    new AlertDialog.Builder(m).setTitle(b.name()+" · 确认活动兑换").setMessage(lines+"\n消耗 "+b.coin()+" "+amount+"。下单前自动刷新余额，不足时保留清单并停止。")
      .setNegativeButton("取消",null).setPositiveButton("确认兑换",(d,i)->{
        if(!m.active()&&b.revision.equals(new SeasonBook(m.store,m.p).revision))m.startSpecial("seasonBuy");else m.toast("活动库存已变化，请重新核对");
      }).show();
  }
}
