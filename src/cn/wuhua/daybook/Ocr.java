package cn.wuhua.daybook;

import ai.onnxruntime.*;
import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

final class Ocr implements AutoCloseable {
  static final class Word {
    final String text;
    final Rect box;

    Word(String t, Rect b) {
      text = t;
      box = b;
    }
  }

  final OrtEnvironment env = OrtEnvironment.getEnvironment();
  final OrtSession det, rec;
  final String[] keys;

  Ocr(Context ctx) throws Exception {
    try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
      opts.setIntraOpNumThreads(2);
      opts.setInterOpNumThreads(1);
      det = env.createSession(model(ctx, "det.onnx"), opts);
      try{rec = env.createSession(model(ctx, "rec.onnx"), opts);}
      catch(Exception e){det.close();throw e;}
    }
    String raw = Store.read(ctx.getAssets().open("ocr/keys.txt"));
    keys = raw.replace("\r", "").split("\n");
  }

  // The queue owns the two sessions. No frame, account or OCR result is kept in the pool.
  static final class Batch implements AutoCloseable {
    private Ocr session;
    Ocr get(Context ctx)throws Exception{
      if(session==null)session=new Ocr(ctx);
      return session;
    }
    public void close(){if(session!=null){session.close();session=null;}}
  }

  static boolean validCache(File file,long length,long expected){
    if(!file.isFile()||file.length()!=length)return false;
    java.util.zip.CRC32 crc=new java.util.zip.CRC32();
    try(InputStream in=new BufferedInputStream(new FileInputStream(file))){
      byte[] block=new byte[65536];int n;
      while((n=in.read(block))!=-1)crc.update(block,0,n);
      return crc.getValue()==expected;
    }catch(IOException e){return false;}
  }
  static synchronized String model(Context c,String name)throws IOException{
    // Key the cached asset by the APK entry, so an in-place upgrade can change models.
    String asset="ocr/"+name;
    long bytes,crc;
    try(java.util.zip.ZipFile apk=new java.util.zip.ZipFile(c.getApplicationInfo().sourceDir)){
      java.util.zip.ZipEntry entry=apk.getEntry("assets/"+asset);
      if(entry==null)throw new IOException("未找到文字识别模型");
      bytes=entry.getSize();crc=entry.getCrc();
    }
    File target=new File(c.getCacheDir(),"ocr-"+Long.toHexString(crc)+"-"+name);
    if(validCache(target,bytes,crc))return target.getPath();
    File tmp=File.createTempFile("ocr-",".tmp",c.getCacheDir());
    try{
      java.util.zip.CRC32 sum=new java.util.zip.CRC32();
      try(InputStream in=c.getAssets().open(asset);OutputStream out=new FileOutputStream(tmp)){
        byte[] buf=new byte[65536];int n;
        while((n=in.read(buf))!=-1){out.write(buf,0,n);sum.update(buf,0,n);}
      }
      if(tmp.length()!=bytes||sum.getValue()!=crc||!tmp.renameTo(target))
        throw new IOException("识别模型初始化失败");
      return target.getPath();
    }finally{if(tmp.exists())tmp.delete();}
  }

  // Detection owns its input until the text boxes have all been visited.
  // Recognition uses a second buffer so that nested line() never changes that input.
  private static final class Input {
    int[] pixels=new int[0];
    FloatBuffer values;
    final float[][] lookup=new float[3][256];
    Input(boolean detection){
      float[] mean={.485f,.456f,.406f},std={.229f,.224f,.225f};
      for(int i=0;i<256;i++)for(int c=0;c<3;c++){
        float z=i/255f;
        lookup[c][i]=detection?(z-mean[c])/std[c]:(z-.5f)*2;
      }
    }
    FloatBuffer fill(Bitmap b,int w,int h){
      int n=w*h;
      if(pixels.length<n){
        pixels=new int[n];
        values=ByteBuffer.allocateDirect(n*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
      }
      Bitmap scaled=Bitmap.createScaledBitmap(b,w,h,true);
      try{scaled.getPixels(pixels,0,w,0,0,w,h);}finally{if(scaled!=b)scaled.recycle();}
      values.clear();values.limit(3*n);
      for(int c=0;c<3;c++){
        int shift=16-8*c;float[] channel=lookup[c];
        for(int i=0;i<n;i++)values.put(channel[(pixels[i]>>>shift)&255]);
      }
      values.flip();return values;
    }
  }
  private final Input detectionInput=new Input(true), recognitionInput=new Input(false);
  private byte[] mask=new byte[0];
  private int[] flood=new int[0];
  int detectorCalls,recognizerCalls;
  OnnxTensor input(Bitmap b,int w,int h,boolean detection)throws Exception{
    if(detection)detectorCalls++;else recognizerCalls++;
    FloatBuffer buffer=(detection?detectionInput:recognitionInput).fill(b,w,h);
    return OnnxTensor.createTensor(env,buffer,new long[]{1,3,h,w});
  }

  String line(Bitmap b) throws Exception {
    return line(b, .32f);
  }

  String line(Bitmap b, float minimum) throws Exception {
    return line(b, minimum, 1f);
  }

  String line(Bitmap b, float minimum, float aspect) throws Exception {
    int w = Math.max(16, Math.min(960, Math.round(b.getWidth() * 48f * aspect / b.getHeight())));
    try (OnnxTensor t = input(b, w, 48, false);
        OrtSession.Result result = rec.run(Collections.singletonMap("x", t))) {
      float[][] seq = ((float[][][]) result.get(0).getValue())[0];
      StringBuilder s = new StringBuilder();
      int previous = -1;
      for (float[] step : seq) {
        int best = 0;
        for (int i = 1; i < step.length; i++) if (step[i] > step[best]) best = i;
        if (minimum > .32f && best != 0 && best != previous && step[best] < minimum) return "";
        if (best != 0 && best != previous && step[best] > .32f) {
          if (best - 1 < keys.length) s.append(keys[best - 1]);
          else s.append(' ');
        }
        previous = best;
      }
      return s.toString();
    }
  }

  List<Word> read(Bitmap frame, Rect area) throws Exception {
    return read(frame, area, 1f, 1f);
  }

  List<Word> read(Bitmap frame, Rect area, float unitX, float unitY) throws Exception {
    Bitmap part = Bitmap.createBitmap(frame, area.left, area.top, area.width(), area.height());
    try {
      float width = part.getWidth() / unitX, height = part.getHeight() / unitY;
      float scale = Math.min(1.45f, 1024f / Math.max(width, height));
      int w = Math.max(32, Math.round(width * scale / 32) * 32),
          h = Math.max(32, Math.round(height * scale / 32) * 32);
      try (OnnxTensor t = input(part, w, h, true);
          OrtSession.Result result = det.run(Collections.singletonMap("x", t))) {
        float[][] map = ((float[][][][]) result.get(0).getValue())[0][0];
        int mh = map.length, mw = map[0].length;
        int count=mw*mh;
        if(mask.length<count){mask=new byte[count];flood=new int[count];}
        byte[] bits=mask;
        Arrays.fill(bits,0,count,(byte)0);
        for (int y = 0; y < mh; y++)
          for (int x = 0; x < mw; x++) if (map[y][x] > .30f) bits[y * mw + x] = 1;
        List<Word> found = new ArrayList<>();
        int[] queue = flood;
        for (int i = 0; i < count; i++) {
          if (bits[i] == 0) continue;
          int head = 0, tail = 1;
          queue[0] = i;
          bits[i] = 0;
          int minX = mw, minY = mh, maxX = 0, maxY = 0;
          while (head < tail) {
            int at = queue[head++], x = at % mw, y = at / mw;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            if (x > 0 && bits[at - 1] != 0) {
              bits[at - 1] = 0;
              queue[tail++] = at - 1;
            }
            if (x + 1 < mw && bits[at + 1] != 0) {
              bits[at + 1] = 0;
              queue[tail++] = at + 1;
            }
            if (y > 0 && bits[at - mw] != 0) {
              bits[at - mw] = 0;
              queue[tail++] = at - mw;
            }
            if (y + 1 < mh && bits[at + mw] != 0) {
              bits[at + mw] = 0;
              queue[tail++] = at + mw;
            }
          }
          int bw = maxX - minX + 1, bh = maxY - minY + 1;
          if (tail < 8 || bw < 2 || bh < 2) continue;
          int pad = Math.max(2, Math.round(.52f * Math.min(bw, bh)));
          int l = Math.max(0, (minX - pad) * part.getWidth() / mw),
              r = Math.min(part.getWidth(), (maxX + pad + 1) * part.getWidth() / mw);
          int u = Math.max(0, (minY - pad) * part.getHeight() / mh),
              d = Math.min(part.getHeight(), (maxY + pad + 1) * part.getHeight() / mh);
          if (r - l < 4 || d - u < 4) continue;
          Bitmap crop = Bitmap.createBitmap(part, l, u, r - l, d - u);
          String value;
          try {
              value = line(crop, .32f, unitY / unitX);
          } finally {
            if (crop != part) crop.recycle();
          }
          if (!value.isEmpty())
            found.add(
                new Word(
                    value, new Rect(l + area.left, u + area.top, r + area.left, d + area.top)));
        }
        return found;
      }
    } finally {
      if (part != frame) part.recycle();
    }
  }

  public void close() {
    try{det.close();}catch(Exception ignored){}
    try{rec.close();}catch(Exception ignored){}
  }
}
