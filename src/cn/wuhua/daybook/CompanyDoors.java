package cn.wuhua.daybook;

import android.graphics.Point;
import android.graphics.Rect;

/** Door labels anchor the small print at the lower left of each sign. */
final class CompanyDoors {
  static final String[] NAMES = {"办公室", "工作间", "博览厅", "茶室"};
  private static final int[][] SIGNS = {
    {492,187,-42,53}, {350,373,-51,45}, {910,236,-57,57}, {1036,468,-53,50}
  };
  final Point[] entry = new Point[SIGNS.length];
  int marked = -1;
  boolean allClear = true;

  private static Point sign(Vision v, int i) throws Exception {
    int[] s = SIGNS[i];
    return v.match("doorTitle"+i, new Rect(s[0]-90,s[1]-86,s[0]+90,s[1]+86));
  }

  static boolean hasMapSigns(Vision v) throws Exception {
    int seen = 0;
    for (int i=0; i<SIGNS.length; i++)
      if (sign(v, i) != null && ++seen == 2) return true;
    return false;
  }

  static CompanyDoors read(Vision v) throws Exception {
    CompanyDoors doors = new CompanyDoors();
    for (int i = 0; i < SIGNS.length; i++) {
      int[] s = SIGNS[i];
      Point label = sign(v, i);
      doors.entry[i] = label;
      if (label == null) { doors.allClear = false; continue; }
      int x = label.x + s[2], y = label.y + s[3];
      Rect corner = new Rect(x-42, y-38, x+39, y+36);
      for (String shape : new String[]{"doorPrint1","pawOffice","pawWorkshop","doorPrint0","doorPrint2"}) {
        if (v.match(shape, corner) != null) {
          doors.marked = i;
          doors.allClear = false;
          return doors;
        }
      }
      if (v.match("doorClear"+i, new Rect(x-13,y-14,x+17,y+14)) == null) doors.allClear = false;
    }
    return doors;
  }
}
