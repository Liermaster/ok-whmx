package cn.wuhua.daybook;

import android.graphics.*;
import java.util.regex.*;

/** Both tabs contain the words 活力值药剂. Only the bright left tab can submit a dose. */
final class EventMedicine {
  private static final Pattern STOCK=Pattern.compile("库存([0-9]{1,5})");
  private static final Pattern GAIN=Pattern.compile("总计恢复([0-9]{1,3})活力值");
  private final Runner r;
  private final Vision v;
  EventMedicine(Runner r){this.r=r;v=r.v;}

  private Point at(int x,int y){return v.anchored(x,y,640,360);}
  private String line(int l,int t,int right,int b)throws Exception{
    return RoleLabel.line(v,v.anchored(new Rect(l,t,right,b),640,360));
  }
  private int pixel(int x,int y){
    Point p=at(x,y);
    return v.pixels[1280*p.y+p.x];
  }
  private boolean red(int x,int y){
    int c=pixel(x,y);
    return Color.red(c)>105 && Color.red(c)>Color.green(c)+55 && Color.red(c)>Color.blue(c)+51;
  }
  private boolean light(int x,int y){
    int c=pixel(x,y);
    return Color.red(c)>138 && Color.green(c)>130 && Color.blue(c)>99;
  }
  private int number(String text){
    return text.matches("[0-9]{1,4}")?Integer.parseInt(text):-1;
  }

  boolean active()throws Exception{
    return light(245,139)&&!light(522,136)&&"活力值药剂".equals(line(240,130,375,167));
  }
  boolean paying()throws Exception{
    return (!light(245,139)&&light(522,136)&&"活力值药剂".equals(line(240,130,375,167))) ||
        r.first(Runner.MODAL,"是否购买","购买补充","确认购买","灰珀库存","购买体力")!=null;
  }
  int current()throws Exception{return number(line(745,297,842,361));}
  boolean selectedRowClipped()throws Exception{
    // The panel remembers a fractional scroll after a refill. A visible
    // highlight with the minus/count cut off is never proof of one dose.
    return active()&&!paying()&&red(982,573)&&GAIN.matcher(line(832,425,1033,460)).matches()
        &&light(437,214)&&!light(283,197);
  }
  static Point cancelForAccount(Runner r)throws Exception{
    if(r.first(r.v.anchored(new Rect(229,112,562,180),640,360),"活力值药剂","购买活力值")==null)return null;
    EventMedicine m=new EventMedicine(r);
    if(!m.active()||m.paying()||m.current()<0)return null;
    return m.at(674,573);
  }

  static final class Dose {
    int row=-1,stock,before,after;
    boolean selected;
    boolean same(Dose d){
      return d!=null&&row==d.row&&stock==d.stock&&before==d.before&&after==d.after&&selected==d.selected;
    }
  }

  Dose read()throws Exception{
    if(!active()||paying())return null;
    Dose d=new Dose();
    d.before=current();
    if(d.before<0)return null;
    // Each selected stack has a minus control and an explicit quantity.
    for(int i=0;i<4;i++){
      int y=202+104*i;
      boolean selected=red(244,y-8)&&red(265,y+8)&&light(282,y-8);
      Matcher m=STOCK.matcher(line(410,y+52,520,y+80));
      int count=m.matches()?Integer.parseInt(m.group(1)):0;
      if(selected){
        if(d.selected||count<1||!"1".equals(line(271,y-15,309,y+15)))return null;
        d.selected=true;
      }
      if(selected||d.row<0&&count>0){d.row=i;d.stock=count;}
    }
    String total=line(832,425,1033,460);
    if(!d.selected){
      if(red(982,573)||GAIN.matcher(total).matches())return null;
      return d;
    }
    Matcher m=GAIN.matcher(total);
    if(!m.matches()||!red(882,566)||!red(982,573)||red(644,562))return null;
    d.after=number(line(900,287,1036,359));
    return d.after>d.before && d.after-d.before==Integer.parseInt(m.group(1))?d:null;
  }

  void useOne(String stage,int before,int price)throws Exception{
    Dose last=null;
    boolean tapped=false;
    int restored=0;
    for(int i=0;i<18;i++){
      r.sleep(i==0?680:380);r.shot();
      if(paying())throw new Exception(stage+" 体力不足，已停止，未购买体力");
      Dose d=read();
      if(d==null&&i>=2&&restored<2&&active()&&!paying()&&
          (selectedRowClipped()||i>=5&&red(982,573))){
        restored++;last=null;
        r.progress("药剂数量被遮挡，重新定位列表顶部");
        Point from=at(398,245),to=at(398,492);
        r.scrollList(()->active()&&!paying(),()->r.drag(from.x,from.y,to.x,to.y,590));
        r.sleep(650);continue;
      }
      if(d==null||!d.same(last)){last=d;continue;}
      if(d.before>=price){
        r.navigate(d.selected?at(674,573):at(1140,358));
        r.sleep(790);
        return;
      }
      if(d.row<0)throw new Exception(stage+" 体力不足且没有可用的体力药，已停止");
      if(d.before!=before && d.before!=before+1)throw new Exception("体力和战前读数不符，未用药");
      if(!d.selected){
        if(tapped)continue;
        last=null;
        r.navigate(at(357,237+104*d.row));
        tapped=!r.navigationDeferred;
        continue;
      }
      r.progress(stage+" · 使用 1 份体力药，恢复 "+(d.after-d.before)+" 点");
      if(!r.scope.owns(r)||r.scope.mode==RunScope.Mode.INSPECT)throw new Exception("账号状态已变化，未使用体力药");
      try{
        r.verifiedSubmit(at(927,574),null,at(290,202+104*d.row),at(794,329),
            at(965,323),at(930,443),at(311,148));
      }catch(FrameGuard.NotSent veto){
        last=null;
        r.progress("用药手势未发出，重新核对药剂及恢复量");
        continue;
      }
      waitForReturn(stage,d.after);
      return;
    }
    throw new Exception(stage+" 体力不足，未确认单份可用体力药，已停止");
  }

  private void waitForReturn(String stage,int expected)throws Exception{
    EventBoard board=new EventBoard(new GameReader(r));
    SweepEnergy meter=new SweepEnergy(r,0);
    boolean closed=false;
    for(int i=0;i<21;i++){
      r.sleep(i==0?1050:560);r.shot();
      if(paying())throw new Exception("出现购买提示，已停止，未购买体力");
      if(active()){
        if(!closed && current()>=expected){
          closed=true;
          r.navigate(red(982,573)?at(674,573):at(1140,358));
        }
        continue;
      }
      if("培养".equals(stage)&&r.homeScreen()&&meter.balance(true)>=expected){
        r.log("培养 · 已使用一份体力药");return;
      }
      EventBoard.Prep page=board.prep();
      if(page!=null && page.name.equals(stage) && meter.balance(false)>=expected){
        r.log("活动 · "+stage+" 已使用 1 份体力药，体力已恢复");
        return;
      }
    }
    throw new Exception("未确认用药结果，已停止，未重复使用");
  }
}
