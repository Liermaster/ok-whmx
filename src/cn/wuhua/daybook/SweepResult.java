package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import java.util.Arrays;
import java.util.concurrent.TimeoutException;

final class SweepResult {
  private static final Rect TITLE = new Rect(680, 0, 1278, 220);
  private static final Rect FINISH = new Rect(1002, 571, 1255, 703);

  static boolean visible(Runner r) throws Exception {
    return r.has("settledStage") || r.exact("结算完成", TITLE) != null
        || r.has("sweepFinish") && r.exact("结算完成", Runner.ALL) != null;
  }

  static Point finishButton(Runner r) throws Exception {
    Point hit = r.tpl("sweepFinish");
    if (hit == null) hit = r.exact("完成", FINISH);
    return enabledRed(r, hit);
  }

  static Point enabledRed(Runner r, Point hit) {
    if (hit == null || hit.x < 41 || hit.x + 41 >= 1280 || hit.y < 0 || hit.y >= 720) return null;
    for (int dx : new int[]{-41, 41}) {
      int c = r.v.pixels[hit.y * 1280 + hit.x + dx];
      int red = Color.red(c);
      if (red < 105 || red - Color.green(c) < 45 || red - Color.blue(c) < 40) return null;
    }
    return hit;
  }

  static boolean tapNavigation(Runner r, Point button) throws Exception {
    try {
      r.touch(button);
      return true;
    } catch (DailyService.ScreenChanged | TimeoutException e) {
      r.svc.check(r.token);
      r.progress(r.navigationDeferred?"画面变化，未点击，重新定位":"点击回执中断，重新识别当前画面");
      return false;
    }
  }

  private static String landing(Runner r) throws Exception {
    if (r.has("sweepDialog") || SweepNotice.read(r) != null) return "";
    if (r.homeScreen()) return "主界面";
    Rect nav = new Rect(5, 2, 500, 78);
    String prep = EventLayout.heading(new GameReader.Screen(r.v.words(nav)),
        Arrays.asList("战前准备", "战斗准备", "关卡详情", "演训", "执行", "关卡选择"));
    if (!prep.isEmpty()) return prep;
    return r.has("readEventBack") ? r.eventReturnTitle() : "";
  }

  // Only accelerate a just-submitted sweep. Never use this on a leftover
  // results page, an energy dialog, or an unrecognized transition.
  static Point animationBlank(Runner r)throws Exception{
    if(!visible(r)||finishButton(r)!=null||r.has("sweepDialog")||r.has("recruitCount")
        ||r.has("sweepNoticeYes")||r.rewardVisible()||GameConnection.loading(r)
        ||GameConnection.retry(r)!=null||SweepEnergy.shortagePrompt(r)!=null)return null;
    Rect caption=r.v.controlArea(new Rect(642,143,982,249));
    if(r.txt("获得奖励",caption)==null&&r.txt("收藏家等级",r.v.controlArea(new Rect(50,165,443,368)))==null)
      return null;
    if(r.first(Runner.MODAL,"=确认","=确定","购买活力","补充活力","是否继续","=取消")!=null)return null;
    return r.v.anchored(537,95,640,360);
  }

  // Called on the first result frame. Some frames show the heading while rewards are still animating.
  static void leave(Runner r) throws Exception {
    leave(r,null); // A leftover screen at startup has no verified account.
  }

  static void leave(Runner r,BattleFavor gains)throws Exception{
    leave(r,gains,null);
  }
  static void leave(Runner r,BattleFavor gains,MaterialLedger receipt)throws Exception{
    r.progress("等待结算动画播放完毕");
    int attempts=0;
    boolean maySpeed=gains!=null;
    long start=r.wallTime(),epoch=r.svc.focusEpoch,layout=-1;
    long nextTap = 0;
    Point previous = null;
    String previousPage = "";
    while (true) {
      r.svc.check(r.token);
      if(epoch!=r.svc.focusEpoch)throw new TouchCheck.Failure("退出结算时游戏窗口已变化，已停止操作");
      if(r.wallTime()-start>=30000)
        throw new TouchCheck.Failure("已看到速通结算，30 秒内未确认退出，未重复速通");
      long current=r.v==null?-1:r.v.layoutVersion;
      if(layout!=current){previous=null;previousPage="";layout=current;}
      if (visible(r)) {
        previousPage = "";
        Point button = finishButton(r);
        if(button!=null)maySpeed=false;
        if(maySpeed&&button==null){
          Point blank=animationBlank(r);
          if(blank!=null){
            maySpeed=false;
            r.progress("加速速通结算动画");
            r.checkedNavigate(blank);
            r.shot();previous=null;continue;
          }
        }
        if (button != null && previous != null && Math.abs(button.x - previous.x) <= 10
            && Math.abs(button.y - previous.y) <= 10 && r.elapsed() >= nextTap) {
          if(attempts>=4)
            throw new TouchCheck.Failure("速通结算页连续 4 次未退出，未重复速通");
          if(attempts==0){
            // A stable completed result and active Finish button are the
            // receipt. Exiting this page is separate and cannot undo a drop.
            if(receipt!=null){
              receipt.confirmed();
              if(r.daily!=null)r.daily.settled("stamina");
              r.log("速通 · 已核实结算并记录掉落，等待退出");
            }
            if(gains!=null)gains.collect(null);
          }
          attempts++;
          if (tapNavigation(r, button)) {
            r.progress("已点完成，等待退出结算页");
            r.log("速通结算 · 已点完成，第 " + attempts + " 次");
          }
          nextTap = r.elapsed() + Math.min(8000L, 1500L * attempts);
          button = null;
        }
        previous = button;
      } else {
        previous = null;
        String page = landing(r);
        if (!page.isEmpty() && page.equals(previousPage)) {
          r.log("速通结算 · 已退出到" + page);
          return;
        }
        previousPage = page;
      }
      // Bound with real time, not frame count. Even when a screen can be
      // read hundreds of times per second, allow the pending transition
      // its full response interval and keep checking cancellation.
      long remaining=nextTap-r.elapsed();
      if(remaining>0)r.sleep(Math.min(remaining,200L));
      else if(previous==null&&previousPage.isEmpty())r.sleep(100);
      r.shot();
    }
  }
}
