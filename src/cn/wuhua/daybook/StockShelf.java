package cn.wuhua.daybook;

import android.content.Context;
import java.io.*;
import java.util.*;

// Additional card artwork sampled from real inventory pages, without quantity badges.
final class StockShelf {
  static final int W = 26, H = 19;
  final List<Art> refs = new ArrayList<>();

  static final class Art {
    final int group, item;
    final int[] colors = new int[W * H];

    Art(DataInputStream in) throws IOException {
      group = in.readByte();
      item = in.readShort();
      for (int i = 0; i < colors.length; i++)
        colors[i] =
            in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
    }
  }

  StockShelf(Context ctx) throws IOException {
    try (DataInputStream in =
        new DataInputStream(new BufferedInputStream(ctx.getAssets().open("stock-shelf.bin")))) {
      int n = in.readUnsignedShort();
      for (int i = 0; i < n; i++) refs.add(new Art(in));
    }
  }

  static final class Cell {
    final int col, y;
    String key, name;

    Cell(int c, int row) {
      col = c;
      y = row;
    }
  }

  static final class Page {
    final List<List<Cell>> rows = new ArrayList<>();
    boolean top, bottom, valid = true;
  }

  static int light(int p) {
    return ((p >> 16 & 255) + (p >> 8 & 255) + (p & 255)) / 3;
  }

  static int diff(int a, int b) {
    return Math.abs((a >> 16 & 255) - (b >> 16 & 255))
        + Math.abs((a >> 8 & 255) - (b >> 8 & 255))
        + Math.abs((a & 255) - (b & 255));
  }

  private int match(int[] pix, Cell cell, int group) {
    int best = 46, second = 90, bestId = -1;
    for (int k = 0; k < refs.size(); k++) {
      Art a = refs.get(k);
      if (a.group != group) continue;
      int lowest = 90;
      for (int dy = -6; dy <= 6; dy++)
        for (int dx = -2; dx <= 2; dx++) {
          int start = (cell.y - 40 + dy) * 1280 + 364 + 150 * cell.col + dx;
          int rough = 0;
          for (int i = 2; i < W * H; i += 19)
            rough += diff(a.colors[i], pix[start + (i / W) * 5120 + (i % W) * 4]);
          if (rough > 26 * 83) continue;
          // The central emblem distinguishes cards with identical rarity rings.
          int center = 0;
          for (int y = 4; y < 16; y++)
            for (int x = 6; x < 19; x++)
              center += diff(a.colors[y * W + x], pix[start + y * 5120 + x * 4]);
          if (center > 12 * 13 * 56) continue;
          int sum = 0, at = 0;
          for (int y = 0; y < H && sum < lowest * W * H; y++)
            for (int x = 0; x < W; x++) sum += diff(a.colors[at++], pix[start + y * 5120 + x * 4]);
          lowest = Math.min(lowest, sum / (W * H));
        }
      if (lowest < best) {
        second = best;
        best = lowest;
        bestId = k;
      } else second = Math.min(second, lowest);
    }
    return bestId >= 0 && second - best >= 9 ? bestId : -1;
  }

  static boolean selectedTab(int[] pix, int group) {
    for (int i = 0; i < 3; i++) {
      int y = StockScanner.CENTERS[i], level = 0;
      for (int x = 195; x < 229; x += 3) level += light(pix[y * 1280 + x]);
      if ((level / 12 > 99) != (i == group)) return false;
    }
    return true;
  }

  Page page(int[] pix, int group, List<Stock.Item> items) {
    Page page = new Page();
    boolean[][] occupied = new boolean[6][690];
    boolean[] band = new boolean[691];
    for (int y = 113; y < 690; y++)
      for (int c = 0; c < 6; c++) {
        int dark = 0;
        for (int x = 360 + c * 150; x < 461 + c * 150; x += 3)
          if (light(pix[y * 1280 + x]) < 155) dark++;
        occupied[c][y] = dark >= 11;
        band[y] |= occupied[c][y];
      }
    // Join short breaks caused by a bright illustration inside a dark card.
    for (int gap = 1; gap <= 5; gap++) {
      boolean[] prev = band.clone();
      for (int y = 113 + gap; y < 690 - gap; y++) band[y] |= prev[y - gap] && prev[y + gap];
    }
    int begin = -1, first = -1, last = -1;
    boolean partialBottom = false;
    for (int y = 113; y <= 690; y++) {
      if (band[y]) {
        if (begin < 0) begin = y;
        continue;
      }
      if (begin < 0) continue;
      int lo = begin, size = y - lo;
      begin = -1;
      if (size < 25) continue;
      if (size < 95 || lo == 113 && size < 112 || y == 690 && size < 113) {
        if (y >= 688) partialBottom = true;
        else if (lo > 116) page.valid = false;
        continue;
      }
      if (size > 132) page.valid = false;
      int cy = (lo + y) / 2;
      if (last >= 0 && Math.abs(cy - last - 128) > 10) page.valid = false;
      if (first < 0) first = cy;
      last = cy;
      List<Cell> row = new ArrayList<>();
      boolean empty = false;
      for (int c = 0; c < 6; c++) {
        int dark = 0;
        for (int yy = cy - 25; yy < cy + 25; yy++) if (occupied[c][yy]) dark++;
        if (dark < 15) {
          // An empty warehouse slot has the pale, neutral grid background.
          // A bright card with a dark outline is not evidence of an empty slot.
          int outliers = 0;
          for (int yy = cy - 43; yy <= cy + 43; yy += 7)
            for (int x = 359 + c * 150; x < 468 + c * 150; x += 6) {
              int rgb = pix[yy * 1280 + x], r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
              if (Math.min(r, Math.min(g, b)) < 143
                  || Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 35) outliers++;
            }
          if (outliers > 7) page.valid = false;
          empty = true;
          continue;
        }
        if (empty) page.valid = false;
        Cell cell = new Cell(c, cy);
        int id = match(pix, cell, group);
        if (id >= 0) {
          int item = refs.get(id).item;
          if (item >= 0) cell.name = items.get(item).name;
          cell.key = item >= 0 ? cell.name : "#" + id;
        }
        row.add(cell);
      }
      if (row.isEmpty() || !page.rows.isEmpty() && page.rows.get(page.rows.size() - 1).size() != 6)
        page.valid = false;
      page.rows.add(row);
    }
    int firstWhite = -1, lastWhite = -1, bright = 0, run = 0;
    for (int y = 121; y <= 639; y++) {
      int a = pix[y * 1280 + 1242], b = pix[y * 1280 + 1243];
      run = light(a) >= 228 && light(b) >= 228 ? run + 1 : 0;
      if (run > bright) {
        bright = run;
        firstWhite = y - run + 1;
        lastWhite = y;
      }
    }
    boolean shortList =
        bright < 4 && first >= 0 && Math.abs(first - 181) <= 7 && last + 61 < 684 && !partialBottom;
    boolean thumb = bright >= 8;
    page.top = Math.abs(first - 181) <= 7 && (shortList || thumb && firstWhite <= 129);
    page.bottom = !partialBottom && (shortList || thumb && lastWhite >= 621);
    page.valid &= !page.rows.isEmpty();
    return page;
  }

  static final class Coverage {
    boolean valid = true;
    Page previous;
    final Set<String> present = new HashSet<>();

    void add(Page p) {
      valid &= p.valid && (previous == null ? p.top : overlaps(previous, p));
      for (List<Cell> row : p.rows)
        for (Cell c : row) {
          if (c.key == null) valid = false;
          if (c.name != null) present.add(c.name);
        }
      previous = p;
    }

    static boolean overlaps(Page a, Page b) {
      for (int n = Math.min(a.rows.size(), b.rows.size()); n > 0; n--) {
        boolean same = true;
        for (int i = 0; i < n && same; i++) {
          List<Cell> x = a.rows.get(a.rows.size() - n + i), y = b.rows.get(i);
          if (x.size() != y.size() || x.isEmpty()) {
            same = false;
            break;
          }
          for (int j = 0; j < x.size(); j++)
            if (x.get(j).key == null || !x.get(j).key.equals(y.get(j).key)) {
              same = false;
              break;
            }
        }
        if (same) return true;
      }
      return false;
    }

    boolean complete() {
      return valid && previous != null && previous.bottom;
    }
  }
}
