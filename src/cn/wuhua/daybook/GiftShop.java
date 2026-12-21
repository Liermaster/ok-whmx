package cn.wuhua.daybook;

import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import java.util.Arrays;
import java.util.List;

final class GiftShop {
  private static final Rect HEADING = new Rect(0, 0, 169, 74);
  private static final Rect TABS = new Rect(307, 78, 992, 164);
  private static final Rect CATEGORIES = new Rect(2, 180, 255, 710);
  private static final Rect TITLES = new Rect(235, 396, 1278, 482);
  private static final String DAILY = "冬谷每日补贴";
  static final List<String> PRODUCTS = Arrays.asList(DAILY, "冬谷每周补贴", "冬谷每月补贴",
      "周次征调礼包", "月度征调礼盒");
  private static final List<String> CATEGORIES_TEXT = Arrays.asList("循时补给", "彩珀补给", "限时补给",
      "周期购买", "招集类补给", "资源类补给");
  private final Runner r;

  GiftShop(Runner r) { this.r = r; }

  private Point heading() throws Exception {
    return r.first(HEADING, "@giftShopTitle", "=商亭");
  }

  private Point tab() throws Exception {
    Point p = r.first(TABS, "@giftTabOn", "@giftTabOff", "=礼包");
    return p != null ? p : r.v.matchLayout("libao", TABS);
  }

  // Selected tabs and categories have a cream background; inactive tabs have a dark one.
  private boolean selected(Point p) {
    if (p == null) return false;
    int light = 0;
    for (int y = p.y - 11; y <= p.y + 11; y += 3) {
      for (int x = p.x - 29; x <= p.x + 29; x += 3) {
        int c = r.v.pixels[y * 1280 + x];
        if (Color.red(c) >= 163 && Color.green(c) >= 146 && Color.blue(c) >= 105) light++;
      }
    }
    return light >= 81;
  }

  private boolean giftTab() throws Exception {
    return heading() != null && selected(tab());
  }

  private Point category() throws Exception {
    Point p = r.tpl("giftSupplyOn");
    if (p == null) p = r.menu(CATEGORIES, "循时补给", CATEGORIES_TEXT);
    return p != null ? p : r.v.matchLayout("xunshibuji", CATEGORIES);
  }

  private Point card() throws Exception {
    if (!giftTab() || !selected(category())) return null;
    Point p = r.tpl("giftDailyTitle");
    if (p == null) p = r.tpl("giftSoldTitle");
    return p != null ? p : r.menu(TITLES, DAILY, PRODUCTS);
  }

  private Point sold(Rect area, boolean shelf) throws Exception {
    if (shelf) {
      Point mark = r.v.match("giftSoldMark", area);
      if (mark != null) return mark;
    }
    StringBuilder line = new StringBuilder();
    for (Ocr.Word word : r.v.words(area)) {
      String label = java.text.Normalizer.normalize(word.text, java.text.Normalizer.Form.NFKC);
      if (label.contains("售罄") || label.contains("今日已领")
          || label.contains("已领取")) return new Point(word.box.centerX(), word.box.centerY());
      line.append(Vision.norm(label));
    }
    return line.toString().matches(".*限购[:：]?1/1(?![0-9]).*")
        ? new Point(area.centerX(), area.centerY()) : null;
  }

  // The free card moves when sold. Only its own column may provide the receipt.
  private boolean shelfSold(Point card) throws Exception {
    return card != null && sold(new Rect(Math.max(237, card.x - 107), card.y + 100,
        Math.min(1278, card.x + 107), Math.min(710, card.y + 184)), true) != null;
  }

  private boolean dialogSold() throws Exception {
    return sold(new Rect(335, 458, 665, 505), false) != null;
  }

  String collect() throws Exception {
    r.openPage("商亭", () -> r.homeScreen() ? r.first(Runner.BOTTOM, "@homeGift", "@shangting", "=商亭") : null,
        this::heading);
    r.openPage("顶部「礼包」", () -> heading() != null ? tab() : null,
        () -> giftTab() ? new Point() : null);
    r.openPage("循时补给", () -> {
      Point p = giftTab() ? category() : null;
      return selected(p) ? null : p;
    }, this::card);

    r.openPage("冬谷每日补贴", this::card,
        () -> r.dailyGiftDialog() || shelfSold(card()) ? new Point() : null);
    ActionWindow waiting=new ActionWindow(r,30000);
    int retries=0;
    while (true) {
      waiting.check("免费补贴及价格核对");
      if (r.dailyGiftDialog()) {
        if (dialogSold()) return "跳过 · 今日免费补贴已领";
        Point buy = r.freeGiftButton();
        if (buy != null) {
          try{
            r.verifiedSubmit(buy,null,r.v.middle.at(499,533),r.v.middle.at(504,194));
            break;
          }catch(FrameGuard.NotSent busy){
            if(++retries>4)throw busy;
            r.log("每日免费礼包 · 购买手势未发出，重读每日补贴和免费价格，第 "+retries+" 次");
            r.sleep(320);
            r.watch();
            continue;
          }
        }
        for (Ocr.Word word : r.v.words(r.v.anchored(new Rect(397,505,602,561),640,360)))
          if (word.text.matches(".*[0-9０-９¥￥元].*")) throw new Exception("当前补贴显示付费价格");
      } else if (shelfSold(card())) return "跳过 · 今日免费补贴已领";
      r.watch();
    }
    r.settle(() -> (r.dailyGiftDialog() ? dialogSold() : shelfSold(card())) ? new Point() : null);
    return "每日免费补贴已领取";
  }

  void leave() throws Exception {
    r.openPage("退出商亭并返回主页", () -> {
      if (r.rewardVisible()) { r.dismissReward(); return null; }
      if (r.dailyGiftDialog()) return r.v.middle.at(1110,367);
      if (heading() == null) return null;
      Rect home = new Rect(197, 2, 278, 65);
      Point p = r.v.match("stockHome", home);
      if (p == null) p = r.v.match("zhuye", home);
      return p != null ? p : r.pageBack();
    }, () -> r.homeScreen() && heading() == null ? new Point() : null);
  }
}
