package cn.wuhua.daybook;

/** Horizontal room search. Compare the background above the floor, away from the HUD and chibis. */
final class CatPan {
  private static final int COLS = 148, ROWS = 10;
  private final int[] before = new int[COLS * ROWS], after = new int[COLS * ROWS];
  private boolean pending, moved;
  private final boolean workshop,patrol;
  private int direction, stationary, advances, passes;
  CatPan(boolean workshop, int visit) {
    this(workshop,visit,false);
  }
  CatPan(boolean workshop,int visit,boolean patrol) {
    this.patrol=patrol;
    this.workshop = workshop;
    direction = workshop && visit % 2 == 0 ? -1 : 1;
  }
  private int peekDirection, peeksLeft;
  private boolean peekTried, checkingPeek, retryPeek;

  void noteCover(int x) {
    if (peekTried) return;
    peekTried = true;
    peekDirection = x < 640 ? -1 : 1;
    peeksLeft = 2;
  }

  private static void sample(int[] frame, int[] grid) {
    for (int row = 0; row < ROWS; row++) {
      int at = (104 + row * 29) * 1280 + 48;
      for (int col = 0; col < COLS; col++, at += 8) {
        int p = frame[at], q = frame[at + 3];
        grid[row * COLS + col] = (luma(p) + luma(q)) / 2;
      }
    }
  }

  private static int luma(int p) {
    return ((p >> 16 & 255) + 2 * (p >> 8 & 255) + (p & 255)) / 4;
  }

  void observe(int[] frame) {
    if (!pending || moved) return;
    sample(frame, after);
    // A horizontal translation must explain the change in several background strips.
    // Furniture can move by different amounts with perspective, so allow each strip
    // to support a different distance in the same direction.
    int leftVotes = 0, rightVotes = 0;
    for (int row = 0; row < ROWS; row++) {
      int offset = row * COLS, bestGain = 0, bestShift = 0;
      for (int shift = -75; shift <= 75; shift++) {
        if (shift == 0) continue;
        int begin = Math.max(0, -shift), end = Math.min(COLS, COLS - shift);
        int same = 0, shifted = 0, count = 0;
        for (int col = begin; col < end; col += 2) {
          int ref = before[offset + col];
          same += Math.min(60, Math.abs(ref - after[offset + col]));
          shifted += Math.min(60, Math.abs(ref - after[offset + col + shift]));
          count++;
        }
        int gain = (same - shifted) / count;
        if (gain > bestGain && shifted * 4 < same * 3) {
          bestGain = gain;
          bestShift = shift;
        }
      }
      if (bestGain >= 5) {
        if (bestShift < 0) leftVotes++;
        else rightVotes++;
        int votes = workshop ? (direction > 0 ? leftVotes : rightVotes) : Math.max(leftVotes, rightVotes);
        if (votes >= 5) { moved = true; return; }
      }
    }
  }

  String directionLabel() {
    if (checkingPeek) return "共振场域 · 换角度守候";
    return direction > 0 ? "向右搜" : "向左搜";
  }
  boolean complete() { return !patrol && passes >= 2; }
  int circuit() {return 1+passes/2;}

  // A failed drag gets another track promptly. Keep overlapping views on both
  // directions of every pass, including when a cat stays hidden for over a minute.
  int dwell() {
    if(stationary>0)return 1;
    if(checkingPeek)return 4;
    return passes%2==0?6:8;
  }

  String finishStep() {
    if (!pending) return "";
    pending = false;
    String label = directionLabel();
    if (checkingPeek) {
      checkingPeek = false;
      if (!moved && !retryPeek) { peeksLeft++; retryPeek = true; }
      else retryPeek = false;
      return label + (moved ? " · 镜头已移动" : " · 镜头未移动");
    }
    String result;
    if (moved) {
      stationary = 0;
      advances++;
      result = label + " · 镜头已移动";
    } else {
      stationary++;
      result = label + " · 未检测到镜头移动";
    }
    // Retry a missed drag on a different track before reversing at an apparent boundary.
    // A long animated panorama must also eventually be searched in the other direction.
    if (stationary >= 2 || (!patrol && advances >= (workshop && passes == 0 ? 3 : 9))) {
      passes++;
      if(patrol)peekTried=false;
      direction = -direction;
      stationary = 0;
      advances = 0;
    }
    return result;
  }

  void drag(Runner runner, String room) throws Exception {
    sample(runner.v.pixels, before);
    moved = false;
    pending = true;
    if (peeksLeft > 0) {
      checkingPeek = true;
      int sign = peeksLeft == 2 ? peekDirection : -peekDirection;
      int distance = peeksLeft == 2 ? 165 : 315;
      int start = sign > 0 ? 1050 : 230;
      runner.progress(room + " · 从共振场域" + (sign > 0 ? "右侧" : "左侧") + "找猫");
      int track = retryPeek ? 126 : 505;
      runner.swipe(start, track, start - sign * distance, track);
      peeksLeft--;
      return;
    }
    // Begin in the outer floor area. If that touch was intercepted, try the upper wall.
    int start = direction > 0 ? 1090 : 190, end = start - direction * 470;
    int y = stationary == 0 ? 505 : 126;
    runner.progress(room + " · " + directionLabel() + (stationary == 0 ? "" : " · 换位置重试"));
    runner.swipe(start, y, end, y);
  }
}
