package cn.wuhua.daybook;

/** Trial rewards have two consecutive sets of five rows. Read only the scroll
 * indicator and the action column. Names, item artwork and amounts rotate. */
final class TrialRewards {
  enum State { UNKNOWN, LOCKED, READY, CLAIMED }

  private final TrialScreen screen;
  private final State[] rows = new State[10];

  TrialRewards(TrialScreen screen) {
    this.screen = screen;
    java.util.Arrays.fill(rows, State.UNKNOWN);
  }

  // The track spans y=135..542. A ten-row list has a 172px thumb at 720p.
  // An unrecognised layout must never be interpreted as a fresh challenge.
  int scrollTop() {
    int start = -1, longest = 0, length = 0;
    for (int y = 127; y <= 550; y++) {
      boolean bright = false;
      for (int x = 1058; x <= 1066; x++) {
        int c = screen.color(x, y);
        if (((c >> 16) & 255) > 123 && ((c >> 8) & 255) > 123 && (c & 255) > 123) {
          bright = true;
          break;
        }
      }
      if (!bright) { length = 0; continue; }
      if (++length > longest) {
        longest = length;
        start = y + 1 - length;
      }
    }
    return longest >= 157 && longest <= 187 && start >= 130 && start <= 376 ? start : -1;
  }

  static int center(int index, int top) {
    return Math.round(178 + 98.2f * index - (top - 135) * (562f / 236));
  }

  private State action(int y) {
    int ready = 255, claimed = 255, locked = 255;
    for (int offset = -6; offset <= 6; offset += 6) {
      ready = Math.min(ready, screen.error("available", 0, y + offset - 237));
      claimed = Math.min(claimed, screen.error("received", 0, y + offset - 348));
      locked = Math.min(locked, screen.error("unmet", 0, y + offset - 190));
    }
    if (ready < 18 && ready + 3 < Math.min(claimed, locked)) return State.READY;
    if (claimed < 17 && claimed + 3 < Math.min(ready, locked)) return State.CLAIMED;
    if (locked < 17 && locked + 3 < Math.min(ready, claimed)) return State.LOCKED;
    return State.UNKNOWN;
  }

  boolean read() {
    if (!screen.rewards()) return false;
    int top = scrollTop();
    if (top < 0) return false;
    State[] page = rows.clone();
    int seen = 0;
    for (int i = 0; i < rows.length; i++) {
      int y = center(i, top);
      if (y < 158 || y > 517) continue;
      State next = action(y);
      if (next == State.UNKNOWN) continue;
      if (rows[i] != State.UNKNOWN && rows[i] != next) return false;
      page[i] = next;
      seen++;
    }
    if (seen < 3) return false;
    System.arraycopy(page, 0, rows, 0, rows.length);
    return true;
  }

  int missing() {
    for (int i = 0; i < rows.length; i++) if (rows[i] == State.UNKNOWN) return i;
    return -1;
  }

  boolean cleared(int side) throws Exception {
    return cleared(side,5);
  }
  boolean claimed(org.json.JSONObject p){
    for(int side=0;side<2;side++)for(int i=0;i<TrialSchedule.limit(p,side);i++)
      if(rows[5*side+i]!=State.CLAIMED)return false;
    return true;
  }
  boolean cleared(int side,int limit)throws Exception {
    State fifth = rows[side * 5 + limit-1];
    if (fifth == State.UNKNOWN) throw new Exception("未确认试炼第 "+limit+" 关奖励状态，未重复挑战");
    return fifth == State.READY || fifth == State.CLAIMED;
  }

  boolean allClaimed() {
    for (State row : rows) if (row != State.CLAIMED) return false;
    return true;
  }
}
