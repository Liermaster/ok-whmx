package cn.wuhua.daybook;

import static cn.wuhua.daybook.ExchangeTitles.Card;
import static cn.wuhua.daybook.ResearchScreen.Page;

import android.graphics.Point;
import java.util.*;

final class ResearchExchange {
  final ResearchRun run;
  final Runner r;
  final ExchangeTitles titles;
  final Set<Integer> seen = new LinkedHashSet<>();
  // Exact title and emblem pixels identify a settled viewport, including card positions.
  final Map<Long, List<Card>> knownRows = new HashMap<>();
  int proposed = -1;
  boolean reviewed, complete;
  private int openTries, leaveTries;
  private boolean submitted;
  private int pickerTries;
  private boolean previewSelected;
  private final boolean compareCards;
  private long nextComparisonTap, leaveDeadline;

  ResearchExchange(ResearchRun run) throws Exception {
    this.run = run;
    r = run.r;
    compareCards=r.p.optBoolean("researchCompareCards",false);
    titles = new ExchangeTitles(run.cards);
  }

  void reset() {
    openTries = leaveTries = pickerTries = 0;
    previewSelected=false;
    submitted = false;
    nextComparisonTap = leaveDeadline = 0;
    clearInventory();
  }

  private void clearInventory() {
    seen.clear();
    knownRows.clear();
    reviewed = false;
    complete = true;
    proposed = -1;
  }

  // Give a conditional effect extra weight when its enabler is actually present.
  private static final String[][] SYNERGIES = {
    {"踔厉风发", "策算加持", "叠刃"},
    {"剑影层叠", "飒沓流星"},
    {"裂足", "滞刺"},
    {"屈人之兵", "牵机", "裂光", "背刺", "百战不殆", "乱军引胜"},
    {"一剑霜寒", "疾重难愈", "失温"},
    {"身纳灵韵", "犒赏三军", "兵强马壮"},
    {"广济众生", "特效药", "以战养战", "草木凝盾", "除恶扶伤"},
    {"攻守势异", "泥沼", "威震", "盾挡反冲", "深陷泥沼", "连环震爆"}
  };

  int teamValue(Set<Integer> inventory) {
    Set<String> shortNames = new HashSet<>();
    int value = 0;
    for (int id : inventory) {
      value += titles.utility[id];
      shortNames.add(titles.names[id].split("·")[1]);
    }
    for (String[] group : SYNERGIES)
      if (shortNames.contains(group[0])) {
        for (int i = 1; i < group.length; i++) if (shortNames.contains(group[i])) value += 30;
      }
    return value;
  }

  int weakest() {
    int pick = -1, bestRemaining = Integer.MIN_VALUE;
    Set<Integer> keep = new HashSet<>(seen);
    for (int id : seen) {
      if (titles.protectedCard(id)) continue;
      keep.remove(id);
      int remaining = teamValue(keep);
      keep.add(id);
      if (remaining > bestRemaining) {
        bestRemaining = remaining;
        pick = id;
      }
    }
    return pick;
  }

  boolean improves(int old, int incoming) {
    if (!reviewed
        || !complete
        || old < 0
        || incoming < 0
        || old != proposed
        || titles.protectedCard(old)
        || seen.contains(incoming)) return false;
    Set<Integer> after = new HashSet<>(seen);
    after.remove(old);
    after.add(incoming);
    return teamValue(after) > teamValue(seen);
  }

  void confirmLeave() throws Exception {
    Point first=run.s.leaveTick();
    if(first==null){
      r.progress("等待放弃置换的确认按钮");
      return;
    }
    r.sleep(160);
    r.watch();
    if(run.s.page()!=Page.SWAP_LEAVE)return;
    Point current=run.s.leaveTick();
    if(current==null||Math.abs(first.x-current.x)>5||Math.abs(first.y-current.y)>5)return;
    r.progress("确认放弃置换，保留现有奇策");
    r.submit(current);
    leaveDeadline=run.now()+15000;
    r.log("等价交换 · 已确认放弃置换，等待返回地图");
  }

  boolean waitingForMap(Page page)throws Exception{
    if(leaveDeadline==0)return false;
    if(page!=Page.SWAP_LEAVE && page!=Page.SWAP && page!=Page.SWAP_PICK
        && page!=Page.EXCHANGE && page!=Page.UNKNOWN){
      leaveDeadline=0;
      return false;
    }
    if(run.now()>=leaveDeadline)throw new Exception("放弃置换已提交，未确认返回地图，未重复点击");
    return true;
  }

  void comparison() throws Exception {
    if (run.now() < nextComparisonTap) return;
    if(!compareCards){
      decline();
      return;
    }
    boolean empty = run.s.has("swapPlus");
    if (!submitted && leaveTries == 0 && !(reviewed && proposed < 0)) {
      if (empty || !reviewed) {
        if (openTries < 2) {
          openTries++;
          waitForTransition(openTries == 1 ? 1400 : 2000);
          if (empty && openTries == 1) run.tapRef("查看可交换的已有奇策", "swapPlus");
          else run.action("点开旧奇策卡位，核对交换列表", r.v.middleX(570), r.v.middleY(245));
          return;
        }
        r.log("等价交换 · 两次打开列表未成功，保留已有奇策");
      } else if (run.s.has("swapDone")) {
        int old = titles.at(570, 305), incoming = titles.at(1029, 305);
        if (improves(old, incoming)) {
          submitted = true;
          waitForTransition(2400);
          run.tapRef("交换「" + titles.names[old] + "」取得「" + titles.names[incoming] + "」", "swapDone");
          return;
        }
      }
    }
    if (++leaveTries > 3) throw new Exception("未能从交换页返回地图，请检查游戏中的放弃按钮");
    waitForTransition(1800);
    if (run.s.has("swapLeave")) run.tapRef("放弃交换，保留现有奇策", "swapLeave");
    else r.progress("等待交换页显示放弃按钮");
  }

  private void decline()throws Exception{
    Point first=run.s.control("swapLeave");
    if(first==null){
      if(++leaveTries>8)throw new Exception("未找到放弃置换按钮，未交换奇策");
      r.progress("等待放弃置换按钮");return;
    }
    long layout=r.v.layoutVersion,epoch=r.svc.focusEpoch;
    r.sleep(180);r.watch();
    if(epoch!=r.svc.focusEpoch)throw new DailyService.ScreenChanged();
    if(layout!=r.v.layoutVersion||run.s.page()!=Page.SWAP)return;
    Point current=run.s.control("swapLeave");
    if(!ScreenGeometry.close(first,current,5))return;
    if(++leaveTries>8)throw new Exception("放弃置换未响应，保留原奇策");
    r.log("等价交换 · 直接放弃，保留现有奇策");
    run.action("放弃置换，保留现有奇策",current.x,current.y);
    waitForTransition(1550);
  }

  // A resumed run can already be inside the old picker. Only return to
  // comparison; never touch the exchange confirmation on that page.
  private void leavePicker()throws Exception{
    if(run.now()<nextComparisonTap||run.s.page()!=Page.SWAP_PICK)return;
    if(++pickerTries>4)throw new Exception("未能关闭置换预览，未交换奇策");
    if(previewSelected&&run.s.has("swapDone")){
      run.tapRef("返回对照页放弃置换","swapDone");
    }else{
      run.action("退出已打开的选卡页，保留奇策",r.v.middleX(580),r.v.middleY(245));
      previewSelected=true;
    }
    waitForTransition(1100);
  }

  private void waitForTransition(long delay) {
    nextComparisonTap = run.now() + delay;
    run.loadingUntil = Math.max(run.loadingUntil, nextComparisonTap + 1800);
  }

  private long rowKey() {
    long hash = 0xcbf29ce484222325L;
    for (int y = 196; y <= 320; y += 3) {
      if (y > 254 && y < 290) continue;
      for (int x = 456; x < 1213; x += 3) {
        hash ^= run.s.v.pixels[y * 1280 + x];
        hash *= 0x100000001b3L;
      }
    }
    return hash;
  }

  // Capture the title ink separately from the animated map behind the list.
  private BitSet titleInk() {
    BitSet ink = new BitSet();
    int index = 0;
    for (int y = 292; y <= 324; y += 2)
      for (int x = 456; x < 1213; x += 3, index++)
        if (titles.titleInk(x, y)) ink.set(index);
    return ink;
  }

  List<Card> viewport() throws Exception {
    List<Card> cards = Collections.emptyList();
    for (int read = 0; read < 3; read++) {
      if (read > 0) { r.sleep(150); r.watch(); }
      if (!run.s.has("swapPick")) {
        cards = Collections.emptyList();
        if (run.s.page() != Page.UNKNOWN) return cards;
        continue;
      }
      long key = rowKey();
      cards = knownRows.get(key);
      if (cards != null) return cards;
      cards = titles.visible();
      if (!cards.isEmpty() && cards.stream().allMatch(c -> c.id >= 0)) {
        knownRows.put(key, cards);
        break;
      }
    }
    return cards;
  }

  void remember(List<Card> cards) {
    for (Card c : cards) {
      if (c.id >= 0) seen.add(c.id);
      else complete = false;
    }
  }

  private List<Card> drag(List<Card> page, boolean forward, boolean alternate, boolean shortDrag) throws Exception {
    if (!run.s.has("swapPick")) return Collections.emptyList();
    int ideal = alternate ? 817 : forward ? 1056 : 580;
    int from = ideal;
    int nearest = Integer.MAX_VALUE;
    for (Card c : page) {
      int distance = Math.abs(c.x - ideal);
      if (distance < nearest) { nearest = distance; from = c.x; }
    }
    // Move at most two slots so a complete neighbouring card remains in both views.
    int span = shortDrag ? 145 : 390;
    int to = Math.max(462, Math.min(1202, from + (forward ? -span : span)));
    r.listDrag(()->run.s.has("swapPick"),from, 380, to, 380, shortDrag ? 280 : 410);
    r.watch();
    BitSet previous = titleInk();
    for (int i = 0; i < 8; i++) {
      r.sleep(110);
      r.watch();
      if (!run.s.has("swapPick")) return Collections.emptyList();
      BitSet current = titleInk();
      previous.xor(current);
      if (previous.cardinality() <= 8) return viewport();
      previous = current;
    }
    return Collections.emptyList();
  }

  private boolean stationary(List<Card> a, List<Card> b) {
    if (a.size() != b.size()) return false;
    for (int i = 0; i < a.size(); i++)
      if (a.get(i).id != b.get(i).id || Math.abs(a.get(i).x - b.get(i).x) > 3) return false;
    return true;
  }

  private Card find(List<Card> page, int id) {
    for (Card c : page) if (c.id == id) return c;
    return null;
  }

  private boolean overlaps(List<Card> a, List<Card> b) {
    for (Card c : a) if (c.id >= 0 && find(b, c.id) != null) return true;
    return false;
  }

  private List<Card> traverse(List<Card> page, boolean forward, int seek) throws Exception {
    List<Card> lastReadable = page;
    int still = 0, blank = 0;
    boolean shortDrag = false;
    for (int i = 0; i < 2 * titles.names.length; i++) {
      if (!run.s.has("swapPick")) return Collections.emptyList();
      if (forward) remember(page);
      if (seek >= 0 && find(page, seek) != null) return page;
      List<Card> next = drag(page, forward, still > 0 || blank % 2 == 1, shortDrag || still > 0);
      if (!page.isEmpty() && stationary(page, next)) {
        // The game can return one old frame after receiving a drag.
        r.sleep(170);
        r.watch();
        next = viewport();
      }
      if (!run.s.has("swapPick")) return Collections.emptyList();
      if (next.isEmpty()) {
        page = next;
        still = 0;
        if (++blank >= 3) break;
        continue;
      }
      if (!page.isEmpty() && stationary(page, next)) {
        if (++still == 2) return next;
      } else {
        still = 0;
        if (forward && !lastReadable.isEmpty() && !overlaps(lastReadable, next)) {
          // Inertia may skip a group of cards. Back up and bridge that gap with shorter strokes.
          if (!shortDrag) {
            shortDrag = true;
            next = drag(next, false, true, true);
          }
          if (!overlaps(lastReadable, next)) complete = false;
        }
      }
      blank = 0;
      page = next;
      if (!page.isEmpty()) lastReadable = page;
    }
    complete = false;
    return page;
  }

  void pick() throws Exception {
    if(!compareCards){leavePicker();return;}
    clearInventory();
    nextComparisonTap = leaveDeadline = 0;
    leaveTries = 0;
    r.progress("查看交换列表最左侧");
    List<Card> page = traverse(viewport(), false, -1);
    r.progress("向右检查可交换奇策");
    page = traverse(page, true, -1);
    proposed = complete && !page.isEmpty() ? weakest() : -1;
    if (proposed >= 0 && find(page, proposed) == null) {
      r.progress("回找「" + titles.names[proposed] + "」");
      page = traverse(page, false, proposed);
    }
    Card target = find(page, proposed);
    if (target == null || !complete || proposed < 0) {
      if (!run.s.has("swapPick")) return;
      // This slot on the positively identified picker only selects a card for preview.
      // Reject the offer on the comparison page if the inventory couldn't be verified.
      proposed = -1;
      target = page.isEmpty() ? new Card(r.v.middleX(580), -1) : page.get(0);
      r.log("等价交换 · " + (!complete || page.isEmpty() ? "列表未核实" : "没有可换出的非破军奇策") + "，保留现有奇策");
    }
    reviewed = true;
    run.action(proposed < 0 ? "返回对照页放弃交换" : "选择换出「" + titles.names[proposed] + "」", target.x, r.v.middleY(245));
    boolean confirmed = false;
    for (int i = 0; i < 16; i++) {
      r.sleep(240);
      r.watch();
      Page current = run.s.page();
      if (current == Page.UNKNOWN) continue;
      if (current != Page.SWAP_PICK) return;
      if (!confirmed && run.s.has("swapDone")) {
        run.tapRef("核对新旧奇策", "swapDone");
        confirmed = true;
      } else if (!confirmed && i == 6) {
        // A missed selection is reversible here. Re-locate the proposed card after motion.
        Card retry = proposed < 0 ? null : find(titles.visible(), proposed);
        if (retry != null) run.action("重新选中已核对的奇策", retry.x, r.v.middleY(245));
        else {
          proposed = -1;
          run.action("选卡返回对照页，保留现有奇策", r.v.middleX(817), r.v.middleY(245));
        }
      }
    }
    throw new Exception("未能确认旧奇策已选中，已停止交换");
  }
}
