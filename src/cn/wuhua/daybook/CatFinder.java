package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import java.io.InputStream;
import java.util.*;
import org.json.*;

// Positions are centers in the game's normalized 1280 x 720 frame.
final class CatFinder {
  private static final int COLS = 4, ROWS = 3, TILE_W = 320, TILE_H = 226, TOP = 42;
  private final List<List<Sprite>> scales = new ArrayList<>();
  private final int[] priority = new int[COLS * ROWS], motion = new int[COLS * ROWS];
  private final int[] samples = new int[COLS * ROWS * 20 * 16];
  private final Rect[] changes = new Rect[COLS * ROWS];
  private boolean previous;
  private int pass;
  final CatCover cover;
  final DeskJump deskJump;
  private final UnderDeskCat underDesk;
  private final TeaSillCat teaSill;
  private final CatSites sites;
  private final HallCat hall;
  private final CatFace restingFace;
  private final CatCoil curledTail;
  private Point last;
  private Sprite lastSprite;
  private long lastTime;
  private Point tapped;
  private boolean atWindow;
  private boolean atBoard,atEdge;
  private long tappedTime;
  final CatTrack track=new CatTrack();
  private boolean onShelf;
  boolean foundOnShelf(){return onShelf;}
  Point shelfCat(Vision v) {
    Point p=sites.shelfCat(v.pixels,SystemClock.uptimeMillis()-tappedTime<450?tapped:null,v.unitY()/v.unitX());
    onShelf=p!=null;
    return p;
  }
  boolean restingPose(){return atWindow||atBoard||atEdge||onShelf;}
  Point reacquire(Vision v,long stamp)throws Exception{
    if(hall!=null){
      Point planter=CatLookout.planterCat(v);
      if(planter!=null)return planter;
    }
    // A validated sprite near its previous position is cheap to identify.
    // The old point is only a search hint and can never be returned by itself.
    if(last!=null&&lastSprite!=null&&stamp>lastTime&&stamp-lastTime<=650){
      Rect near=new Rect(last.x-120,last.y-92,last.x+121,last.y+93);
      Point recent=SystemClock.uptimeMillis()-tappedTime<450?tapped:null;
      Point next=lastSprite.search(v.pixels,near,recent);
      if(visible(v.pixels,next))return remember(next,lastSprite,stamp);
    }
    return locate(v,stamp);
  }

  static final class Sprite {
    final Vision.Patch patch;
    final int[] anchors = new int[4];
    final int[] offsets = new int[4];

    Sprite(Bitmap image) {
      patch = new Vision.Patch(image);
      // Distinct, spatially separated interior colors reject scenery before full correlation.
      for (int a = 0; a < 4; a++) {
        double highest = -1;
        for (int i = 0; i < patch.n; i++) {
          int x = patch.x[i], y = patch.y[i];
          double spacing = 64;
          for (int j = 0; j < a; j++) {
            int k = anchors[j];
            spacing = Math.min(spacing, Math.abs(x - patch.x[k]) + Math.abs(y - patch.y[k]));
          }
          if (spacing < 5) continue;
          int inner = image.getPixel(Math.min(x + 2, image.getWidth() - 1), y);
          if (Color.alpha(inner) < 175) continue;
          double salience =
              spacing
                  + Math.abs(patch.lum[i] - patch.mean) * .32
                  - Math.abs(Color.red(inner) - patch.r[i]) * .30;
          if (salience > highest) {
            highest = salience;
            anchors[a] = i;
          }
        }
        int k = anchors[a];
        offsets[a] = patch.y[k] * 1280 + patch.x[k];
      }
    }

    boolean plausible(int[] pixels, int at) {
      int miss = 0;
      for (int a = 0; a < 4; a++) {
        int z = pixels[at + offsets[a]], k = anchors[a];
        int distance =
            Math.abs((z >> 16 & 255) - patch.r[k])
                + Math.abs((z >> 8 & 255) - patch.g[k])
                + Math.abs((z & 255) - patch.b[k]);
        if (distance > 125 && ++miss == 3) return false;
      }
      return true;
    }

    Point search(int[] pix, Rect centers, Point reject) {
      return search(pix,centers,reject,.905);
    }

    Point search(int[] pix, Rect centers, Point reject, double minimum) {
      int w = patch.w, h = patch.h;
      int x0 = Math.max(0, centers.left - w / 2), x1 = Math.min(1280 - w, centers.right - w / 2);
      int y0 = Math.max(0, centers.top - h / 2), y1 = Math.min(720 - h, centers.bottom - h / 2);
      double best = minimum;
      Point hit = null;
      for (int y = y0; y <= y1; y += 3)
        for (int x = x0; x <= x1; x += 3) {
          if (!plausible(pix, y * 1280 + x) || patch.score(pix, x, y) < .64) continue;
          for (int yy = Math.max(0, y - 2); yy <= Math.min(720 - h, y + 2); yy++)
            for (int xx = Math.max(0, x - 2); xx <= Math.min(1280 - w, x + 2); xx++) {
              double score = patch.score(pix, xx, yy);
              if (score <= best) continue;
              int cx = xx + w / 2, cy = yy + h / 2;
              if (reject != null && Math.abs(cx - reject.x) < 20 && Math.abs(cy - reject.y) < 17)
                continue;
              best = score;
              hit = new Point(cx, cy);
              if (score >= .963) return hit;
            }
        }
      return hit;
    }
  }

  CatFinder(Context c, String room, JSONArray hints) throws Exception {
    this(c, room, hints, new HashMap<>(), new CatFace(c), new CatCoil(c));
  }

  CatFinder(Context c, String room, JSONArray hints, Map<String, List<Sprite>> sprites, CatFace restingFace, CatCoil curledTail)
      throws Exception {
    cover = room.equals("办公室") ? new CatCover(c) : null;
    deskJump = cover == null ? null : new DeskJump(c);
    underDesk = cover == null ? null : new UnderDeskCat(c);
    teaSill = room.equals("茶室") ? new TeaSillCat(c) : null;
    sites = new CatSites(c,room);
    hall = room.equals("博览厅") ? new HallCat(c) : null;
    this.restingFace = restingFace;
    this.curledTail = curledTail;
    List<String> keys =
        new ArrayList<>(
            Arrays.asList(
                "catJump",
                "catAir",
                "catSit",
                "catRest",
                "catJumpMirror",
                "catAirMirror",
                "catSitMirror",
                "catRestMirror",
                "catSide"));
    keys.add(
        room.equals("工作间")
            ? "catShelf"
            : room.equals("博览厅") ? "catMuseum" : room.equals("办公室") ? "catOffice" : "catTea");
    for (int i = 0; i < changes.length; i++) changes[i] = new Rect();
    float[] sizes = {1f, .92f, 1.10f, .78f, 1.23f, .65f, 1.35f, .85f};
    for (float ignored : sizes) scales.add(new ArrayList<>());
    for (String key : keys) {
      List<Sprite> group = sprites.get(key);
      if (group == null) {
        group = new ArrayList<>();
        try (InputStream in = c.getAssets().open("images/" + key + ".png")) {
          Bitmap base = BitmapFactory.decodeStream(in);
          for (int i = 0; i < sizes.length; i++) {
            Bitmap b =
                Bitmap.createScaledBitmap(
                    base,
                    Math.round(base.getWidth() * sizes[i]),
                    Math.round(base.getHeight() * sizes[i]),
                    true);
            group.add(new Sprite(b));
            if (b != base) b.recycle();
          }
          base.recycle();
        }
        sprites.put(key, group);
      }
      for (int i = 0; i < sizes.length; i++) scales.get(i).add(group.get(i));
    }
    for (int i = 0; i < hints.length(); i++) {
      JSONArray row = hints.getJSONArray(i);
      if (!room.equals(row.optString(0))) continue;
      String[] xy = row.optString(7).replace("%", "").split("/");
      if (xy.length != 2) continue;
      int x = (int) (Double.parseDouble(xy[0].trim()) * 12.8),
          y = (int) (Double.parseDouble(xy[1].trim()) * 7.2);
      int tile =
          Math.max(0, Math.min(ROWS - 1, (y - TOP) / TILE_H)) * COLS
              + Math.min(COLS - 1, Math.max(0, x / TILE_W));
      priority[tile] += row.optString(3).contains("跑动") ? 4 : 1;
    }
  }

  boolean coveredSites() { return sites.covered(); }

  Point shelfCat(int[] pixels) {
    Point p=sites.shelfCat(pixels,SystemClock.uptimeMillis()-tappedTime<450?tapped:null);
    onShelf=p!=null;
    return p;
  }

  boolean foundAtWindow() { return atWindow; }

  Point windowCat(Vision v) {
    Point reject=SystemClock.uptimeMillis()-tappedTime<450?tapped:null;
    return windowCat(v.pixels,v.unitY()/v.unitX(),reject);
  }

  private Point windowCat(int[] pixels,float ratio,Point reject) {
    Point point=cover==null?null:OfficeSill.locate(pixels,ratio,reject);
    atWindow=visible(pixels,point);
    if(atWindow)last=null;
    return atWindow?point:null;
  }

  Point underDeskCat(int[] pixels) {
    return underDesk == null ? null : underDesk.locate(pixels,
        SystemClock.uptimeMillis() - tappedTime < 450 ? tapped : null);
  }

  Point teaSillCat(int[] pixels) {
    return teaSill == null ? null : teaSill.locate(pixels,
        SystemClock.uptimeMillis() - tappedTime < 450 ? tapped : null);
  }

  boolean foundAtBoard() { return atBoard; }
  boolean foundAtEdge() { return atEdge; }

  Point teaCat(Vision v) {
    return teaCat(v.pixels, v.unitY()/v.unitX(),
        SystemClock.uptimeMillis()-tappedTime<450?tapped:null);
  }

  private Point teaCat(int[] pixels, float ratio, Point reject) {
    if (teaSill == null) return null;
    Point board = TeaBoardCat.locate(pixels, ratio, reject);
    atBoard = board != null;
    Point edge=atBoard?null:TeaEdgeCat.locate(pixels,ratio,reject);
    atEdge=edge!=null;
    if(atEdge)return edge;
    return atBoard ? board : teaSill.locate(pixels, reject);
  }

  void resetView() {resetView(false);}

  void resetView(boolean panning) {
    sites.resetView(panning);track.reset();onShelf=false;
    atWindow=false;
    atBoard=atEdge=false;
    if (deskJump != null) deskJump.reset();
    if (cover != null) cover.reset();
    last = null;
    previous = false;
    tapped = null;
    // Keep the tile/scale rotation when re-entering a room. Slow system screenshots
    // can otherwise spend every visit on the same few poses.
  }

  void tapped(Point p) {
    track.reset();tapped = p;
    tappedTime = SystemClock.uptimeMillis();
  }

  private void movements(int[] pixels) {
    int k = 0;
    for (int t = 0; t < motion.length; t++) {
      int diff = 0;
      changes[t].setEmpty();
      for (int j = 0; j < 16; j++)
        for (int i = 0; i < 20; i++) {
          int x = t % COLS * TILE_W + 8 + i * 16, y = TOP + t / COLS * TILE_H + 5 + j * 14;
          int z = pixels[y * 1280 + x], old = samples[k];
          if (Math.abs((z >> 16 & 255) - (old >> 16 & 255))
                  + Math.abs((z >> 8 & 255) - (old >> 8 & 255))
                  + Math.abs((z & 255) - (old & 255))
              > 76) {
            diff++;
            changes[t].union(x, y, x + 1, y + 1);
          }
          samples[k++] = z;
        }
      motion[t] = previous ? diff : 0;
    }
    previous = true;
  }

  private long motionLayout=-1;
  private int motionWidth,motionHeight;
  Point locate(Vision vision, long stamp) {
    if(motionLayout!=-1&&(motionLayout!=vision.layoutVersion||motionWidth!=vision.viewW||motionHeight!=vision.viewH))resetView();
    motionLayout=vision.layoutVersion;motionWidth=vision.viewW;motionHeight=vision.viewH;
    return locate(vision.pixels,stamp,vision.unitY()/vision.unitX());
  }

  Point locate(int[] pixels, long stamp) {return locate(pixels,stamp,1f);}

  private Point locate(int[] pixels, long stamp,float ratio) {
    long now = SystemClock.uptimeMillis();
    Point reject = now - tappedTime < 450 ? tapped : null;
    onShelf=false;
    Point window=windowCat(pixels,ratio,reject);
    if(window!=null)return window;
    if (teaSill != null) {
      Point sleeping = teaCat(pixels,ratio,reject);
      if (sleeping != null) { last = null; return sleeping; }
    }
    Point shelf = sites.shelfCat(pixels, reject,ratio);
    if (shelf != null) { onShelf=true;last=null;return shelf; }
    if (deskJump != null) {
      Point below = underDesk.locate(pixels, reject);
      if (below != null) { last = null; return below; }
      Point hopping = deskJump.locate(pixels, stamp, reject);
      if (deskJump.matched) { last = null; return hopping; }
    }
    if (cover != null && cover.active()) {
      Point exposed = cover.exposedPart(pixels,reject);
      if (exposed != null) { last = null; return exposed; }
    }
    if (last != null && stamp - lastTime <= 950 && stamp >= lastTime) {
      Point q =
          lastSprite.search(
              pixels, new Rect(last.x - 105, last.y - 92, last.x + 105, last.y + 92), reject);
      if (visible(pixels,q)) return remember(q, lastSprite, stamp);
    }
    Point runner=sites.passingCat(pixels,reject);
    if(runner!=null){last=null;return runner;}
    Point face = hall==null ? null : hall.locate(pixels,ratio,reject);
    if (face==null) face=restingFace.locate(pixels,reject,ratio);
    if (!visible(pixels,face)) face = curledTail.locate(pixels, reject);
    if (!visible(pixels,face)) face = sites.locate(pixels, reject);
    if (visible(pixels,face)) {
      last = null;
      return face;
    }
    movements(pixels);
    Integer[] order = new Integer[motion.length];
    for (int i = 0; i < order.length; i++) order[i] = i;
    int turn = pass++, start = Math.floorMod(turn, motion.length);
    Arrays.sort(
        order, (a, b) -> Integer.compare(motion[b] * 6 + priority[b], motion[a] * 6 + priority[a]));
    for (int i = 0; i < 2; i++) {
      int tile = order[i];
      if (motion[tile] < 1 || motion[tile] > 180) continue;
      Rect changed = new Rect(changes[tile]);
      changed.inset(-55, -45);
      for (int scale = 0; scale < scales.size(); scale++) {
        for (int n : new int[] {0, 1, 4, 5, 8}) {
          Sprite s = scales.get(scale).get(n);
          Point q = s.search(pixels, changed, reject);
          if (visible(pixels,q)) return remember(q, s, stamp);
        }
        if (SystemClock.uptimeMillis() - now > 55) break;
      }
      if (SystemClock.uptimeMillis() - now > 55) break;
    }
    // Reserve a rotating tile for the whole camera view even when other characters animate.
    int swap = Arrays.asList(order).indexOf(start);
    order[swap] = order[0];
    order[0] = start;
    for (int i = 0; i < order.length; i++) {
      int tile = order[i], x = tile % COLS * TILE_W, y = TOP + tile / COLS * TILE_H;
      Rect area = new Rect(x, y, x + TILE_W - 1, Math.min(718, y + TILE_H - 1));
      int alternate = (turn / motion.length) % scales.size();
      List<Sprite> group = scales.get(i == 0 ? alternate : 0);
      // Rotate poses when revisiting the same tile and scale, including on slow devices.
      int first = turn / (motion.length * scales.size()) % group.size();
      for (int j = 0; j < group.size(); j++) {
        Sprite s = group.get((first + j) % group.size());
        Point q = s.search(pixels, area, reject);
        if (visible(pixels,q)) return remember(q, s, stamp);
        if (SystemClock.uptimeMillis() - now >= 108) return null;
      }
    }
    return null;
  }

  private boolean visible(int[] pixels, Point point) {
    return point != null && (cover == null || cover.tapVisible(pixels,point));
  }

  private Point remember(Point q, Sprite sprite, long stamp) {
    last = q;
    lastTime = stamp;
    lastSprite = sprite;
    return q;
  }
}
