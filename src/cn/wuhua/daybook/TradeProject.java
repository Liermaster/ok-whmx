package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import org.json.*;
import java.util.*;
import static cn.wuhua.daybook.TradeBook.*;

final class TradeProject {
  static String summary(Main m){
    if(m.tradeTab==2)return SeasonProject.summary(m);
    if(m.tradeTab==1)return "遍历本期旅程签到，仅领取免费奖励";
    TradeBook b=new TradeBook(m.store,m.p);
    JSONObject items=b.plan();
    if(items.length()==0)return "未保存兑换清单";
    return "已选 "+items.length()+" 项 · "+totals(items);
  }
  static void library(Main m){
    TradeBook b=new TradeBook(m.store,m.p);
    m.heading(m.content,"易物所 · 兑换代币");
    LinearLayout card=m.card(m.content);
    int n=0;for(int i=0;i<7;i++)if(b.balance(i)>=0)n++;
    m.option(card,"读取兑换库存",n==0?"首次记录原始数量和可兑次数":"已读取 "+n+" / 7 种代币 · 刷新保留首次记录",()->m.startSpecial("marketRead"));
    m.divider(card);
    m.option(card,"代币明细","首次持有、当前数量、清单消耗和预计剩余",()->balances(m,b));
    pending(m,card,b);
    SeasonProject.library(m);
  }
  static void pending(Main m,LinearLayout card,TradeBook b){
    JSONObject tx=b.pending();if(tx==null)return;
    String id=tx.optString("id");
    Offer item=offers.get(id);
    String name=item!=null?item.name:tx.optString("name",id.isEmpty()?"未知旧商品":id);
    String label=name+" ×"+tx.optInt("qty")+" · 兑换前 "+tx.optInt("before");
    m.divider(card);
    m.option(card,item==null?"旧商品扣款待核对":"有一笔扣款待核对",
        label+(item==null?" · 已不在目录，点此核对":" · 当前 "+b.balanceText(item.shelf)),()->{
      if(m.active()){m.toast("任务运行中，暂不能核对");return;}
      if(item!=null&&!tx.optBoolean("refreshed")){m.toast("请先重新读取兑换库存");return;}
      String note=item==null?"商品已改名或下架，请先查游戏记录。两项操作都会归档旧记录，从清单中移除失效商品，不会替换成其他商品。":"确认已兑换会移除这项计划，确认未兑换会保留原计划。";
      new AlertDialog.Builder(m).setTitle("核对上次兑换").setMessage(label+"。"+note+"只修改本地记录，不会扣款。")
        .setNeutralButton("取消",null)
        .setPositiveButton("已兑换",(d,i)->resolve(m,b,id,true))
        .setNegativeButton("未兑换",(d,i)->resolve(m,b,id,false)).show();
    });
  }
  static void resolve(Main m,TradeBook b,String id,boolean paid){
    if(m.active()||!b.account.equals(Store.accountKey(m.p)))return;
    try{b.resolveReceipt(id,paid);m.redraw();}
    catch(Exception e){m.toast(e.getMessage());m.redraw();}
  }
  static boolean save(Main m,TradeBook b){
    try{b.save();m.redraw();return true;}catch(Exception ex){m.toast(ex.getMessage());return false;}
  }
  static String num(int v){return v<0?"待读取":String.format(Locale.CHINA,"%,d",v);}
  static void balances(Main m,TradeBook b){
    LinearLayout body=m.column();m.pad(body,18,6);
    for(int i=0;i<7;i++){
      if(i>0)m.divider(body);
      LinearLayout row=m.row(body);m.pad(row,4,11);
      m.picture(row,COINS[i],38);
      LinearLayout labels=m.column();m.stretch(row,labels);
      labels.addView(m.text(COINS[i]+"   "+b.balanceText(i),15,true));
      labels.addView(m.secondary("首次 "+num(b.original(i))+"  ·  "+b.when(i),12));
      long use=cost(b.plan(),i);
      if(use>0)labels.addView(m.text("清单 −"+use+"   预计剩余 "+b.spare(i),13,true));
    }
    new AlertDialog.Builder(m).setTitle("兑换代币 · 北京时间").setView(m.scrolling(body)).setPositiveButton("关闭",null).show();
  }
  static void draw(Main m){
    m.tabs(m.content,new String[]{"物资兑换","活动签到","活动商店"},m.tradeTab,i->{m.tradeTab=i;m.go(Main.TRADE);});
    if(m.tradeTab==2){SeasonProject.draw(m,false);return;}
    TradeBook b=new TradeBook(m.store,m.p);
    if(m.tradeTab==1){
      LinearLayout card=m.card(m.content),r=m.row(card);m.pad(r,16,16);
      r.addView(m.icon(R.drawable.ui_calendar,m.green),m.lp(32,32));m.space(r,12);
      LinearLayout desc=m.column();m.stretch(r,desc);
      desc.addView(m.text("旅程将启",18,true));m.space(desc,5);
      desc.addView(m.secondary("自动下翻左侧活动列表，逐期查找免费签到，跳过已领日期和付费补签。",13));
      m.divider(card);
      TextView status=m.secondary(b.data.optString("journey","本账号尚未检查"),14);m.pad(status,16,14);card.addView(status);
      return;
    }
    int s=m.tradeShelf,shop=Math.max(0,s-3);
    m.tabs(m.content,SHOPS,shop,i->{m.tradeShelf=i==0?0:i+3;m.go(Main.TRADE);});
    if(shop==0)m.tabs(m.content,Arrays.copyOf(SHELVES,4),s,i->{m.tradeShelf=i;m.go(Main.TRADE);});
    LinearLayout side=m.details==null?m.content:m.details;
    if(m.details!=null){side.addView(m.text("兑换预算",17,true));m.space(side,12);}
    LinearLayout panel=m.card(side),r=m.row(panel);m.pad(r,14,12);
    m.picture(r,COINS[s],43);
    LinearLayout desc=m.column();m.stretch(r,desc);
    desc.addView(m.text(COINS[s]+"   "+b.balanceText(s),17,true));
    desc.addView(m.secondary("首次 "+num(b.original(s))+"   ·   "+b.when(s),12));
    r.addView(m.action("明细",0,false,()->balances(m,b)));
    pending(m,panel,b);
    m.divider(panel);
    TextView forecast=m.text("",14,true);m.pad(forecast,14,10);forecast.setBackgroundColor(m.soft);panel.addView(forecast);
    TextView total=m.secondary("",13);m.pad(total,14,10);panel.addView(total);
    JSONObject draft;
    boolean resume=b.account.equals(m.tradeOwner)&&b.revision.equals(m.tradeRevision)&&m.tradeDraft!=null;
    try{draft=new JSONObject((resume?m.tradeDraft:b.plan()).toString());}catch(JSONException ex){m.toast("读取清单失败");return;}
    Runnable show=()->{
      long use=cost(draft,s);long spare=b.balance(s)-use;
      forecast.setText("本货架消耗  "+use+"     "+(b.balance(s)<0?"余额待读取":spare<0?"还差  "+(-spare):"预计剩余  "+spare));
      forecast.setTextColor(b.balance(s)>=0&&spare<0?m.amber:m.green);
      total.setText(draft.length()==0?"按兑换次数选择商品，保存后再执行":"共 "+draft.length()+" 项   "+totals(draft));
    };
    show.run();
    String info=s==4?"符牒易市不按月重置":"每月 1 日 04:00 刷新限购（北京时间）";
    m.space(side,10);side.addView(m.secondary(info,12));
    if(b.balance(s)<0){
      m.space(side,10);
      side.addView(m.action("前往资料工具读取库存",R.drawable.ui_search,false,()->m.go(Main.LIBRARY)));
    }
    LinearLayout controls=m.row(m.content);m.pad(controls,0,5);
    if(m.details!=null)m.stretch(controls,m.text(SHELVES[s],16,true));
    ArrayList<Runnable> refresh=new ArrayList<>();
    Runnable update=()->{for(Runnable fn:refresh)fn.run();show.run();};
    controls.addView(m.action("全选可兑",0,false,()->{
      for(Offer o:offers.values())if(o.shelf==s&&b.left(o)>0&&!draft.has(o.id)&&cost(draft,s)+o.price<=b.balance(s))Store.put(draft,o.id,1);
      update.run();
    }));
    m.space(controls,5);
    controls.addView(m.action("清空本页",0,false,()->{for(Offer o:offers.values())if(o.shelf==s)draft.remove(o.id);update.run();}));
    m.space(controls,5);
    Runnable commit=()->{
      if(m.active()){m.toast("请等待当前任务结束");return;}
      String issue=draft.length()==0?null:b.issue(draft,false);
      if(issue!=null){m.toast(issue);return;}
      b.plan(draft);m.tradeDraft=null;if(save(m,b))m.toast("兑换清单已保存");
    };
    if(m.details==null)m.stretch(controls,m.action("保存清单",0,true,commit));
    else {m.space(side,14);side.addView(m.action("保存清单",R.drawable.ui_check,true,commit));}
    LinearLayout list=m.card(m.content);boolean first=true;
    for(Offer o:offers.values())if(o.shelf==s){
      if(!first)m.divider(list);first=false;
      LinearLayout row=m.row(list);m.pad(row,8,9);
      CheckBox box=new CheckBox(m);box.setButtonTintList(android.content.res.ColorStateList.valueOf(m.green));
      box.setContentDescription(o.name);row.addView(box,m.lp(39,44));
      if(!o.textOnly())m.picture(row,o.name,m.getResources().getConfiguration().screenWidthDp<400?32:40);
      LinearLayout label=m.column();m.stretch(row,label);
      label.addView(m.text(o.name,14,true));m.space(label,4);
      int left=b.left(o),max=Math.max(0,Math.min(left,b.balance(s)/o.price));
      TextView label2=m.secondary("",12);label.addView(label2);
      TextView dec=step(m,row,"−"),q=step(m,row,""),inc=step(m,row,"＋");
      q.setMinWidth(m.dp(42));q.setBackground(m.shape(m.soft,8,false));
      java.util.function.IntConsumer set=n->{
        if(n<1)draft.remove(o.id);else Store.put(draft,o.id,Math.min(n,max));update.run();
      };
      box.setOnClickListener(v->set.accept(box.isChecked()?1:0));
      label.setOnClickListener(v->{if(box.isEnabled())box.performClick();});
      dec.setOnClickListener(v->set.accept(draft.optInt(o.id)-1));inc.setOnClickListener(v->set.accept(draft.optInt(o.id)+1));
      q.setOnClickListener(v->{
        int available=(Integer)q.getTag();
        EditText edit=new EditText(m);edit.setInputType(InputType.TYPE_CLASS_NUMBER);edit.setText(""+draft.optInt(o.id));edit.selectAll();
        new AlertDialog.Builder(m).setTitle("兑换次数 · "+o.name).setView(edit).setNegativeButton("取消",null)
          .setNeutralButton("最大 "+available,(d,i)->set.accept(available)).setPositiveButton("确定",(d,i)->{
            try{int n=Integer.parseInt(edit.getText().toString());if(n>=0&&n<=available)set.accept(n);else m.toast("最多 "+available+" 次");}
            catch(Exception ignored){m.toast("请输入兑换次数");}
          }).show();
      });
      refresh.add(()->{
        int n=draft.optInt(o.id);int budget=(int)Math.max(0,Math.min(max,n+(b.balance(s)-cost(draft,s))/o.price));
        q.setTag(budget);q.setText(""+n);box.setChecked(n>0);box.setEnabled(n>0||budget>0);inc.setEnabled(n<budget);dec.setEnabled(n>0);q.setEnabled(max>0);
        inc.setAlpha(n<budget?1:.3f);dec.setAlpha(n>0?1:.3f);row.setBackgroundColor(n>0?0xfff0faf4:0);
        label2.setText("单价 "+o.price+"  ·  "+(left<0?"可兑待核":left==0?"已兑完":"剩余 "+(o.limit>0?Math.max(0,left-n):Math.max(0,budget-n))+" 次")+(n>0?"   −"+(long)o.price*n:""));
      });
    }
    update.run();
    if(m.details==null){m.space(m.content,10);m.content.addView(m.action("保存兑换清单",R.drawable.ui_check,true,commit));}
    m.tradeDraft=draft;m.tradeOwner=b.account;m.tradeRevision=b.revision;
  }
  static TextView step(Main m,LinearLayout row,String label){
    TextView t=m.text(label,16,true);t.setGravity(Gravity.CENTER);t.setTextColor(m.green);
    row.addView(t,m.lp(label.isEmpty()?46:36,42));return t;
  }
  static void start(Main m){
    if(m.tradeTab==2){SeasonProject.start(m,false);return;}
    if(m.tradeTab==1){m.startSpecial("journey");return;}
    TradeBook b=new TradeBook(m.store,m.p);JSONObject items=b.plan();
    if(m.tradeDraft!=null&&!m.tradeDraft.toString().equals(items.toString())){m.toast("请先保存清单");return;}
    String issue=b.issue(items,false);if(issue!=null){m.toast(issue);return;}
    StringBuilder msg=new StringBuilder(m.phoneLabel(m.p)+"\n");
    for(Offer o:offers.values())if(items.has(o.id))msg.append("\n").append(SHELVES[o.shelf]).append(" · ").append(o.name).append(" ×").append(items.optInt(o.id));
    msg.append("\n");
    for(int i=0;i<7;i++)if(cost(items,i)>0)msg.append("\n").append(COINS[i]).append(" −").append(cost(items,i)).append("  余 ").append(b.spare(i));
    msg.append("\n\n按货架连续兑换，每种代币单独结算。余额或限购异常时暂停。");
    new AlertDialog.Builder(m).setTitle("确认兑换 "+items.length()+" 项").setMessage(msg)
      .setNegativeButton("取消",null).setPositiveButton("按清单兑换",(d,i)->{
        if(b.revision.equals(new TradeBook(m.store,m.p).revision))m.startSpecial("marketBuy");else m.toast("库存已变化，请重新确认");
      }).show();
  }
}
