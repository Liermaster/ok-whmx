package cn.wuhua.daybook;

/** Count observed camera time. A stalled capture or a long interruption must not use up a view. */
final class CatWatch {
  private long previous = -1, observed, limit;
  CatWatch(int seconds) { limit = seconds * 1000L; }

  void frame(long uptime) {
    if (uptime <= previous) return;
    if (previous >= 0) observed += Math.min(500L, uptime - previous);
    previous = uptime;
  }

  void interrupted() { previous = -1; }
  int seconds() { return (int) (observed / 1000); }
  int limitSeconds() { return (int) ((limit + 999) / 1000); }
  boolean complete() { return observed >= limit; }
  void waitForNextAppearance(int seconds) {
    limit = Math.max(limit, observed + seconds * 1000L);
  }
}
