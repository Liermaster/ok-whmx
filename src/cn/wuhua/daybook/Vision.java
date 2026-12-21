package cn.wuhua.daybook;

import android.content.*;
import android.graphics.*;
import java.io.*;
import java.util.*;
import org.json.*;

final class Vision {
  static final Rect ALL = new Rect(0, 0, 1280, 720);
  final Context ctx;
  final Map<String, Patch> patches = new HashMap<>();
  final Map<String, Patch> fittedPatches = new HashMap<>();
  final JSONObject config;
  final Ocr ocr;
  Bitmap image;
  private FrameAnalysis facts;
  FrameAnalysis analyze()throws Exception{
    if(facts==null)facts=new FrameAnalysis(this);
    return facts;
  }
  static final class Scratch {
    final byte[] mask=new byte[1280*720];
    final int[] pixels=new int[1280*720];
  }
  private Scratch working;
  Scratch scratch(){if(working==null)working=new Scratch();return working;}

  // Only inert label text is shared across frames. Positions, confirmation prompts,
  // quantities and order evidence always come from the current frame.
  private final Map<String,Sign> signCache=new LinkedHashMap<>();
  private static final class Sign {
    final int[] rgb;final String label;
    Sign(int[] pixels,String text){rgb=pixels;label=text;}
  }
  String signName(Rect box)throws Exception{
    Rect area=new Rect(box);area.inset(-3,-4);area.intersect(ALL);
    int[] current=new int[area.width()*area.height()];
    image.getPixels(current,0,area.width(),area.left,area.top,area.width(),area.height());
    String key=box.toShortString()+"/"+viewW+"/"+viewH;
    Sign old=signCache.get(key);
    if(old!=null&&Arrays.equals(old.rgb,current))return old.label;
    String text=VerticalSigns.read(this,box);
    if(!text.isEmpty()){
      if(signCache.size()>=12)signCache.clear();
      signCache.put(key,new Sign(current,text));
    }
    return text;
  }
  long recognizedAt;

  void recognized() {
    recognizedAt = android.os.SystemClock.uptimeMillis();
  }

  final int[] pixels = new int[1280 * 720];
  int left, top, viewW, viewH;
  long layoutVersion;
  private final Rect panelBounds=new Rect(),gameBounds=new Rect();
  void panel(Rect game,Rect panel,Rect crop){
    Rect physical=new Rect(panel);physical.offset(crop.left,crop.top);
    Rect outer=new Rect(game);outer.offset(crop.left,crop.top);
    if(!physical.equals(panelBounds)||!outer.equals(gameBounds)){
      layoutVersion++;panelBounds.set(physical);gameBounds.set(outer);
    }
    input.remember(game,panel,crop);
  }
  final FrameGuard input=new FrameGuard();
  private int frameOriginX,frameOriginY;
  final Map<String, List<Ocr.Word>> words = new HashMap<>();
  final Map<String, Point> matches = new HashMap<>();
  final Set<String> fittedMatches = new HashSet<>();
  HomeMenu.Layout homeMenu;
  CompanyDoors doors;
  // Some games size the 3-D camera against the full surface, then mask
  // the top and bottom and draw the HUD in the smaller viewport.
  float sceneZoom=1f;
  final GamePanel topLeft=new GamePanel(this,0,0),topRight=new GamePanel(this,1280,0),
      bottomLeft=new GamePanel(this,0,720),bottomRight=new GamePanel(this,1280,720);
  final GamePanel west=new GamePanel(this,0,360),east=new GamePanel(this,1280,360),
      middle=new GamePanel(this,640,360),footer=new GamePanel(this,1280,720),
      header=new GamePanel(this,1280,0);

  Vision(Context c, Ocr o) throws Exception {
    ctx = c;
    ocr = o;
    config = new Store(c).asset("templates.json");
  }

  void frame(Bitmap b) throws Exception {
    frame(b, viewport(b));
  }

  void frame(Bitmap b, Rect bounds) throws Exception {
    frame(b, bounds, false);
  }

  void frame(Bitmap b, Rect bounds, boolean allowPortraitDialog) throws Exception {
    if (bounds.width() < bounds.height() && !allowPortraitDialog) {
      b.recycle();
      throw new Exception("游戏尚未进入横屏");
    }
    int oldWidth = viewW, oldHeight = viewH;
    if (oldWidth!=bounds.width() || oldHeight!=bounds.height() ||
        frameOriginX!=bounds.left || frameOriginY!=bounds.top) hudInset=0;
    frameOriginX=bounds.left;frameOriginY=bounds.top;
    left = bounds.left;
    top = bounds.top;
    viewW = bounds.width();
    viewH = bounds.height();
    sceneZoom=1f;rightInset=-1;
    if(bounds.top>0 && bounds.width()==b.getWidth() &&
        Math.abs(bounds.top-(b.getHeight()-bounds.bottom))<=2 &&
        Math.abs(viewH-viewW*9f/16f)<2)
      sceneZoom=Math.min(1.5f,b.getHeight()/(float)viewH);
    if ((long) viewW * oldHeight != (long) oldWidth * viewH) fittedPatches.clear();
    if (image != null) image.recycle();
    Bitmap part = Bitmap.createBitmap(b, left, top, viewW, viewH);
    image = Bitmap.createScaledBitmap(part, 1280, 720, true);
    if (part != image) part.recycle();
    if (b != part && b != image) b.recycle();
    image.getPixels(pixels, 0, 1280, 0, 0, 1280, 720);
    recognizedAt = 0;
    facts=null;
    words.clear();
    matches.clear();
    fittedMatches.clear();
    homeMenu = null;
    doors = null;
    if (unitX()<.985f) {
      Point arrow=match("readEventBack",null);
      if (arrow!=null && arrow.y>=25 && arrow.y<=41 && fittedMatches.contains("readEventBack"))
        observeInset(arrow.x-Math.round(52*unitX()));
    }
  }

  static Rect viewport(Bitmap b) {
    int w = b.getWidth(), h = b.getHeight();
    Rect full = new Rect(0, 0, w, h);
    if(w<320||h<180)return full;
    // A measured window may have margins on all four sides. A centred
    // 16:9 seam is only a fallback for artwork partly hidden by an overlay.
    Rect measured=ScreenGeometry.content(b,full);
    boolean horizontal=measured.left>0||measured.right<w;
    boolean vertical=measured.top>0||measured.bottom<h;
    if(horizontal||measured.top>0&&measured.bottom<h)return measured;
    if(w<h)return full;
    Rect decorated=ScreenGeometry.patterned(b,full);
    if(!decorated.equals(full))return decorated;
    int top=Math.round((h-w*720f/1280)/2);
    if(top>2&&decoratedLetterbox(b,top))return new Rect(0,top,w,h-top);
    return vertical?measured:full;
  }

  static int litSamples(Bitmap b, boolean columns, int side, int depth) {
    int extent = columns ? b.getWidth() : b.getHeight();
    int cross = columns ? b.getHeight() : b.getWidth();
    int pos = side == 0 ? depth : extent - 1 - depth, lit = 0;
    for (int i = 1; i <= 21; i++) {
      int along = cross * i / 22;
      int rgb = columns ? b.getPixel(pos, along) : b.getPixel(along, pos);
      if (Color.red(rgb) > 12 || Color.green(rgb) > 12 || Color.blue(rgb) > 12) lit++;
    }
    return lit;
  }

  // Some tablets draw a dark patterned mat above and below the 16:9 game.
  // Require a mostly neutral mat and a horizontal seam on both sides.
  private static boolean decoratedLetterbox(Bitmap b, int margin) {
    int w = b.getWidth(), h = b.getHeight();
    if (margin < 10) return false;
    int span = Math.max(2, Math.round(w / 640f));
    int weakestSeam = 40, strongestSeam = 0;
    for (int side = 0; side < 2; side++) {
      int neutral = 0, outerNeutral = 0;
      for (int row = 1; row <= 2; row++) {
        int y = margin * row / 3;
        for (int col = 1; col <= 40; col++) {
          int p = b.getPixel(w * col / 41, side == 0 ? y : h - 1 - y);
          int hi = Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p)));
          int lo = Math.min(Color.red(p), Math.min(Color.green(p), Color.blue(p)));
          if (hi < 62 && hi - lo < 15) {
            neutral++;
            if (col <= 12 || col >= 29) outerNeutral++;
          }
        }
      }
      // The assistant's status panel may cover the middle of the upper mat.
      if (neutral < 58 && outerNeutral < 38) return false;
      int widest = 0;
      for (int y = Math.max(span, margin - 3 * span); y <= margin + 3 * span; y++) {
        int edges = 0, strong = 0;
        int center = side == 0 ? y : h - 1 - y;
        for (int col = 1; col <= 40; col++) {
          int x = w * col / 41;
          int a = b.getPixel(x, center - span), z = b.getPixel(x, center + span);
          int delta = Math.max(Math.abs(Color.red(a) - Color.red(z)),
              Math.max(Math.abs(Color.green(a) - Color.green(z)), Math.abs(Color.blue(a) - Color.blue(z))));
          if (delta >= 6) edges++;
          if (delta >= 12) strong++;
        }
        widest = Math.max(widest, edges);
        strongestSeam = Math.max(strongestSeam, strong);
      }
      weakestSeam = Math.min(weakestSeam, widest);
    }
    // Dark title artwork can merge into part of the bottom mat. Require a
    // wider high-contrast boundary opposite it when accepting a shorter seam.
    return (weakestSeam >= 20 && strongestSeam >= 17)
        || (weakestSeam >= 12 && strongestSeam >= 25);
  }

  float sx(int x) {
    return left + viewW * x / 1280f;
  }

  float sy(int y) {
    return top + viewH * y / 720f;
  }

  // Size of a game UI unit after the visible viewport is sampled at 1280 x 720.
  float unitX() { return Math.min(1f, (1280f / 720) * viewH / viewW); }
  float unitY() { return Math.min(1f, (720f / 1280) * viewW / viewH); }

  // A control can follow the center of the scene or the nearer screen edge.
  private static int projected(int value, int extent, float unit, boolean lower) {
    int edge = value < extent / 2 ? 0 : extent;
    int pivot = lower ? Math.min(edge, extent / 2) : Math.max(edge, extent / 2);
    return Math.round(value * unit + pivot * (1 - unit));
  }

  Rect layoutArea(Rect roi) {
    if (unitX()>=.985f && unitY()>=.985f) return roi;
    return new Rect(projected(roi.left,1280,unitX(),true),projected(roi.top,720,unitY(),true),
        projected(roi.right,1280,unitX(),false),projected(roi.bottom,720,unitY(),false));
  }

  // Measure the game HUD separately from the OS crop and the centred stage.
  // A matching header replaces a previous reading, including when it moves back to zero.
  private int hudInset, rightInset=-1;
  int rightMargin(){return rightInset>=0?rightInset:hudInset;}
  void rightMargin(int pixels){rightInset=Math.max(0,Math.min(pixels,Math.round(640*(1-unitX()))));}
  void observeInset(int px) {
    if (unitX()<.985f && px>=-5 && px<=Math.round(640*(1-unitX()))+6)
      hudInset=Math.max(0,Math.min(px,Math.round(640*(1-unitX()))));
  }
  int margin() {return hudInset;}
  int leftX(int x) {return hudInset+Math.round(x*unitX());}
  int rightX(int x) {return 1280-rightMargin()-Math.round((1280-x)*unitX());}
  int middleX(int x) {return Math.round(640+(x-640)*unitX());}
  int middleY(int y) {return Math.round(360+(y-360)*unitY());}
  Point anchored(int x,int y,int pivotX,int pivotY) {
    Point p=rawAnchor(x,y,pivotX,pivotY);
    if(pivotX==0)p.x+=hudInset;
    else if(pivotX==1280)p.x-=rightMargin();
    return p;
  }
  Point rawAnchor(int x,int y,int pivotX,int pivotY) {
    return new Point(Math.round(pivotX+(x-pivotX)*unitX()),Math.round(pivotY+(y-pivotY)*unitY()));
  }

  Rect anchored(Rect roi,int pivotX,int pivotY) {
    Point a=anchored(roi.left,roi.top,pivotX,pivotY), b=anchored(roi.right,roi.bottom,pivotX,pivotY);
    return new Rect(a.x,a.y,b.x,b.y);
  }

  private static final Set<String> BUTTON_WORDS=new HashSet<>(Arrays.asList(
      "确认","确定","取消","领取","全部领取","一键领取","购买","兑换","开始","开始战斗","速通","最大","返回",
      "关闭","重试","进入","邀请","签到","完成","继续","同意","提交","派遣","扫荡","挑战","升级","突破"));
  // Page titles may be repeated. An exact label or action must identify one
  // visible control. Do not turn a clipped/negated label into an affirmative one.
  static Point wordPoint(List<Ocr.Word> words,String target,boolean exact){
    boolean button=BUTTON_WORDS.contains(target);
    if(target.isEmpty())return null;
    Point found=null;
    boolean ambiguous=false;
    for(Ocr.Word word:words){
      String label=norm(word.text);
      if(!label.equals(target)){
        if(exact||!label.contains(target))continue;
        if(!button)return new Point(word.box.centerX(),word.box.centerY());
        if(label.matches(".*(不可|未达|不足|不能|无法|已领取|已购买|已兑换|取消|禁止|暂无|未开启).*"))continue;
      }
      Point p=ScreenGeometry.inside(word.box);
      if(p==null)continue;
      // Jitter tolerance only applies across distinct frames. Two centres in
      // the same OCR result must not silently collapse into one button.
      if(found!=null&&!found.equals(p))ambiguous=true;
      found=p;
    }
    return ambiguous?null:found;
  }
  Rect controlArea(Rect roi){
    Rect result=new Rect(roi);
    result.union(layoutArea(roi));
    return ScreenGeometry.visible(result);
  }
  Point layoutText(String text, Rect roi, boolean exact) throws Exception {
    String target=norm(text);
    if(target.isEmpty())return null;
    Rect projected=layoutArea(roi);
    if(projected.equals(roi))return wordPoint(words(roi),target,exact);
    if(exact||BUTTON_WORDS.contains(target)){
      Rect region=controlArea(roi);
      if(region.isEmpty())return null;
      return wordPoint(words(region),target,exact);
    }
    Point found=wordPoint(words(roi),target,false);
    return found!=null?found:wordPoint(words(projected),target,false);
  }

  static String norm(String s) {
    return s == null
        ? ""
        : s.replaceAll("[\\s·•：:（）()，,。…｜|_—-]", "").toLowerCase(java.util.Locale.ROOT);
  }

  List<Ocr.Word> words(Rect roi) throws Exception {
    if(!ALL.contains(roi)){
      roi=ScreenGeometry.visible(roi);
      if(roi.isEmpty())return Collections.emptyList();
    }
    String key = roi.toShortString();
    if (!words.containsKey(key)) {
      words.put(key, ocr.read(image, roi, unitX(), unitY()));
      recognized();
    }
    return words.get(key);
  }

  Point text(String requested, Rect roi, boolean exact) throws Exception {
    return wordPoint(words(roi),norm(requested),exact);
  }

  static class Patch {
    int w, h, n;
    int[] x, y, r, g, b;
    float[] lum;
    float mean, variance;
    Patch[] shifted;

    Patch(Bitmap im) {
      w = im.getWidth();
      h = im.getHeight();
      int[] data = new int[w * h];
      im.getPixels(data, 0, w, 0, 0, w, h);
      ArrayList<Integer> candidates = new ArrayList<>();
      for (int j = 1; j < h - 1; j++)
        for (int i = 1; i < w - 1; i++)
          if ((data[j * w + i] >>> 24) > 168) candidates.add(j * w + i);
      Collections.shuffle(candidates, new Random(593));
      n = Math.min(88, candidates.size());
      x = new int[n];
      y = new int[n];
      r = new int[n];
      g = new int[n];
      b = new int[n];
      lum = new float[n];
      for (int i = 0; i < n; i++) {
        int at = candidates.get(i), z = data[at];
        x[i] = at % w;
        y[i] = at / w;
        r[i] = (z >> 16) & 255;
        g[i] = (z >> 8) & 255;
        b[i] = z & 255;
        lum[i] = (r[i] + 2 * g[i] + b[i]) / 4f;
        mean += lum[i];
      }
      mean /= Math.max(1, n);
      for (float a : lum) variance += (a - mean) * (a - mean);
    }

    double score(int[] frame,int X,int Y){return score(frame,X,Y,1280);}
    double score(int[] frame, int X, int Y,int stride) {
      if(n<6||X<0||Y<0||X+w>stride||Y+h>frame.length/stride)return -1;
      int off = Y * stride + X;
      float sum = 0, sq = 0, dot = 0;
      int color = 0;
      for (int i = 0; i < n; i++) {
        int z = frame[off + y[i] * stride + x[i]], R = z >> 16 & 255, G = z >> 8 & 255, B = z & 255;
        float l = (R + 2 * G + B) / 4f;
        sum += l;
        sq += l * l;
        dot += l * (lum[i] - mean);
        color += Math.abs(R - r[i]) + Math.abs(G - g[i]) + Math.abs(B - b[i]);
        if ((i == 7 || i == 19) && color > (i + 1) * 178) return -1;
      }
      float v = sq - sum * sum / n;
      double corr = variance < 20 || v < 20 ? 0 : dot / Math.sqrt(variance * v);
      return .72 * corr + .28 * (1 - color / (n * 330.0));
    }
  }

  List<Point> find(String name, Rect area, int limit) throws Exception {
    JSONObject meta = config.optJSONObject(name);
    if (meta == null) return Collections.emptyList();
    Rect roi = area;
    if (roi == null) {
      JSONArray a = meta.optJSONArray("roi");
      roi = a == null ? ALL : new Rect(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3));
    }
    if (Math.min(unitX(), unitY()) < .985f) {
      Rect search = area != null ? roi : layoutArea(roi);
      List<Point> found = search(meta, patch(name, meta, true), search, limit, meta.optDouble("threshold", .78));
      if (!found.isEmpty()) {
        if (area == null) fittedMatches.add(name);
        return found;
      }
    }
    return search(meta, patch(name, meta, false), roi, limit, meta.optDouble("threshold", .78));
  }

  Point pairedLabel(String name, Rect area) throws Exception {
    JSONObject meta = config.getJSONObject(name);
    List<Point> hits = search(meta, patch(name, meta, true), area, 1, .70);
    return hits.isEmpty() ? null : hits.get(0);
  }

  Point scaledMatchNear(String name, int x, int y, float sx, float sy) throws Exception {
    Patch ref=scaledPatch(name,sx,sy);
    int w=ref.w, h=ref.h;
    Rect around = new Rect(x-w/2-5,y-h/2-5,x+(w+1)/2+5,y+(h+1)/2+5);
    return scaledMatch(name,around,sx,sy);
  }

  Point scaledMatch(String name, Rect area, float sx, float sy) throws Exception {
    JSONObject meta=config.getJSONObject(name);
    List<Point> hits=search(meta,scaledPatch(name,sx,sy),area,1,meta.optDouble("threshold",.78));
    return hits.isEmpty()?null:hits.get(0);
  }

  private Patch scaledPatch(String name,float sx,float sy) throws Exception {
    JSONObject meta = config.getJSONObject(name);
    Patch original = patch(name, meta, false);
    int w = Math.max(1, Math.round(original.w*sx)), h = Math.max(1, Math.round(original.h*sy));
    Patch ref = original;
    if (w != original.w || h != original.h) {
      String key = name + ":" + w + "x" + h;
      ref = fittedPatches.get(key);
      if (ref == null) {
        try (InputStream in = ctx.getAssets().open("images/" + meta.optString("file", name) + ".png")) {
          Bitmap source = BitmapFactory.decodeStream(in);
          Bitmap scaled = Bitmap.createScaledBitmap(source,w,h,true);
          ref = new Patch(scaled);
          scaled.recycle();
          source.recycle();
          fittedPatches.put(key,ref);
        }
      }
    }
    return ref;
  }

  private Patch patch(String name, JSONObject meta, boolean fit) throws Exception {
    Map<String, Patch> cache = fit ? fittedPatches : patches;
    if (!cache.containsKey(name)) {
      try (InputStream s =
          ctx.getAssets().open("images/" + meta.optString("file", name) + ".png")) {
        Bitmap b = BitmapFactory.decodeStream(s);
        Bitmap sample = fit ? Bitmap.createScaledBitmap(b,
            Math.max(1, Math.round(b.getWidth() * unitX())),
            Math.max(1, Math.round(b.getHeight() * unitY())), true) : b;
        Patch ref = new Patch(sample);
        if (meta.optBoolean("subpixel")) {
          ref.shifted = new Patch[8];
          Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
          int index=0;
          for (int y=-1; y<=1; y++) for (int x=-1; x<=1; x++) {
            if (x==0 && y==0) continue;
            Bitmap shifted = Bitmap.createBitmap(ref.w,ref.h,Bitmap.Config.ARGB_8888);
            float dx=x*.5f, dy=y*.5f;
            new Canvas(shifted).drawBitmap(b,null,new RectF(dx,dy,ref.w+dx,ref.h+dy),filter);
            ref.shifted[index++] = new Patch(shifted);
            shifted.recycle();
          }
        }
        cache.put(name, ref);
        if (sample != b) sample.recycle();
        b.recycle();
      }
    }
    return cache.get(name);
  }

  private List<Point> search(JSONObject meta, Patch p, Rect roi, int limit, double th) {
    ArrayList<Point> out = new ArrayList<>();
    ArrayList<Double> scores = new ArrayList<>();
    int x0 = Math.max(0, roi.left),
        y0 = Math.max(0, roi.top),
        x1 = Math.min(1280, roi.right) - p.w,
        y1 = Math.min(720, roi.bottom) - p.h;
    int step = meta.optBoolean("dense", false) ? 1 : 2;
    for (int y = y0; y <= y1; y += step)
      for (int x = x0; x <= x1; x += step) {
        double rough = p.score(pixels, x, y);
        if (rough < th - .17) continue;
        int bx = x, by = y;
        double best = rough;
        for (int dy = 0; dy < step && y + dy <= y1; dy++)
          for (int dx = 0; dx < step && x + dx <= x1; dx++)
            if (dx + dy > 0) {
              double s = p.score(pixels, x + dx, y + dy);
              if (s > best) {
                best = s;
                bx = x + dx;
                by = y + dy;
              }
            }
        if (best < th && p.shifted != null && best >= th-.09) {
          // Small lettering can land between screenshot pixels. Keep the same acceptance threshold.
          for (Patch shifted : p.shifted) {
            double score=shifted.score(pixels,bx,by);
            if (score>best) best=score;
          }
        }
        if (best < th) continue;
        Point center = new Point(bx + p.w / 2, by + p.h / 2);
        int near = -1;
        for (int j = 0; j < out.size(); j++)
          if (Math.abs(out.get(j).x - center.x) < Math.max(6, p.w / 2)
              && Math.abs(out.get(j).y - center.y) < Math.max(6, p.h / 2)) {
            near = j;
            break;
          }
        if (near >= 0) {
          if (best > scores.get(near)) {
            out.set(near, center);
            scores.set(near, best);
          }
          continue;
        }
        if (out.size() < limit) {
          out.add(center);
          scores.add(best);
        } else {
          int worst = scores.indexOf(Collections.min(scores));
          if (best > scores.get(worst)) {
            out.set(worst, center);
            scores.set(worst, best);
          }
        }
      }
    recognized();
    return out;
  }

  Point matchLayout(String name,Rect base) throws Exception {
    Point hit=match(name,base);
    Rect area=layoutArea(base);
    return hit!=null || area.equals(base) ? hit : match(name,area);
  }

  // Single controls only. Repeated reward rows, slots and portraits have
  // separate callers that deliberately enumerate the list with find().
  private static final Set<String> SINGLE=new HashSet<>(Arrays.asList(
      "shopBuy","goumai","signClaim","signX","loginEnter","loginDropdown","bulletinClose","loginPosterClose",
      "profileUserCenter","sdkSwitchRow","sdkCloseAccount","profileMonthSign","countOk","kaishizhengji",
      "sutong","sutong_ok","sutong_plus","sutong_minus","duigou","duigou1","sweepNoticeYes","sweepNoticeNo","sweepFinish",
      "sweepPreviewNo","teaConfirmPreview","tea_yaoqing","tea_queren","tea_queren2","tea_max",
      "fieldReady","fieldCollect","fieldDispatch","querenwaiqin","catLetterOk","machineInfoConfirm",
      "dianjitoubi","quanbulingqu","recruitCountCancel","shouquziyuan","huoquganying"));
  Point match(String name, Rect area) throws Exception {
    if (area == null && matches.containsKey(name)) return matches.get(name);
    List<Point> a = find(name, area, SINGLE.contains(name)?2:1);
    Point match = a.size()==1 ? a.get(0) : null;
    if (area == null) matches.put(name, match);
    return match;
  }
}
