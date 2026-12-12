package cn.wuhua.daybook;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import java.nio.ByteBuffer;

// Holds only the most recent shared frame in memory. Conversion happens on request by the cat
// finder.
public final class FastCapture extends Service {
  static volatile FastCapture live;
  private MediaProjection projection;
  private VirtualDisplay screen;
  private ImageReader reader;
  private HandlerThread thread;
  private Handler handler;
  private Image latest;
  private long stamp;
  private int sourceW = -1, sourceH = -1;
  String game;

  static final class Frame {
    final Bitmap bitmap;
    final long uptime;

    Frame(Bitmap b, long t) {
      bitmap = b;
      uptime = t;
    }
  }

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int id) {
    if (intent == null || intent.getParcelableExtra("grant") == null) {
      stopSelf();
      return START_NOT_STICKY;
    }
    if (projection != null) return START_NOT_STICKY;
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel("fastCats", "抓猫高速取帧", NotificationManager.IMPORTANCE_LOW));
    Intent open = new Intent(this, Main.class);
    Notification notice =
        new Notification.Builder(this, "fastCats")
            .setSmallIcon(R.drawable.ic_daybook)
            .setContentTitle(getString(R.string.app_name) + " · 抓猫高速取帧")
            .setContentText("可在账号管理结束共享")
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .build();
    startForeground(42, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
    try {
      game = intent.getStringExtra("game");
      projection =
          getSystemService(MediaProjectionManager.class)
              .getMediaProjection(Activity.RESULT_OK, intent.getParcelableExtra("grant"));
      if (projection == null) throw new IllegalStateException("共享未建立");
      thread = new HandlerThread("daybook-fast-capture");
      thread.start();
      handler = new Handler(thread.getLooper());
      projection.registerCallback(
          new MediaProjection.Callback() {
            @Override
            public void onStop() {
              stopSelf();
            }

            @Override
            public void onCapturedContentResize(int w, int h) {
              resize(w, h);
            }
          },
          handler);
      synchronized (this) {
        reader = newReader(1280, 720);
        screen =
            projection.createVirtualDisplay(
                getString(R.string.app_name),
                1280,
                720,
                getResources().getDisplayMetrics().densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(),
                null,
                handler);
        live = this;
      }
    } catch (RuntimeException e) {
      android.util.Log.w("DAYBOOK_CAPTURE", "共享启动失败", e);
      stopSelf();
    }
    return START_NOT_STICKY;
  }

  private ImageReader newReader(int w, int h) {
    ImageReader r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
    r.setOnImageAvailableListener(
        src -> {
          synchronized (this) {
            if (src != reader) return;
            Image image = src.acquireLatestImage();
            if (image == null) return;
            if (latest != null) latest.close();
            latest = image;
            long receipt = SystemClock.uptimeMillis();
            long age = System.nanoTime() / 1000000 - image.getTimestamp() / 1000000;
            stamp = receipt - Math.max(0, Math.min(60000, age));
            notifyAll();
          }
        },
        handler);
    return r;
  }

  private synchronized void resize(int w, int h) {
    if (screen == null || w <= 0 || h <= 0 || (sourceW == w && sourceH == h)) return;
    sourceW = w;
    sourceH = h;
    float scale = Math.min(1280f / w, 720f / h);
    int nw = Math.max(1, Math.round(w * scale)), nh = Math.max(1, Math.round(h * scale));
    if (reader.getWidth() == nw && reader.getHeight() == nh) return;
    ImageReader old = reader;
    if (latest != null) {
      latest.close();
      latest = null;
    }
    reader = newReader(nw, nh);
    screen.resize(nw, nh, getResources().getDisplayMetrics().densityDpi);
    screen.setSurface(reader.getSurface());
    old.close();
  }

  synchronized Frame next(long after, long waitMs) throws InterruptedException {
    long end = SystemClock.uptimeMillis() + waitMs;
    while (live == this
        && (latest == null || stamp <= after || SystemClock.uptimeMillis() - stamp > 140)) {
      long t = end - SystemClock.uptimeMillis();
      if (t <= 0) return null;
      wait(t);
    }
    if (live != this || latest == null || latest.getWidth() < latest.getHeight()) return null;
    Image.Plane plane = latest.getPlanes()[0];
    if (plane.getPixelStride() != 4) return null;
    int w = latest.getWidth(), h = latest.getHeight(), stride = plane.getRowStride();
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    ByteBuffer raw = plane.getBuffer().duplicate();
    raw.rewind();
    if (stride == w * 4) b.copyPixelsFromBuffer(raw);
    else {
      ByteBuffer tight = ByteBuffer.allocateDirect(w * h * 4);
      for (int y = 0; y < h; y++) {
        raw.limit(raw.capacity());
        raw.position(y * stride);
        raw.limit(y * stride + w * 4);
        tight.put(raw);
      }
      tight.flip();
      b.copyPixelsFromBuffer(tight);
    }
    return new Frame(b, stamp);
  }

  // Compare the shared app against a trusted game capture before using its coordinates.
  static Rect sharedViewport(Vision v, Bitmap frame) {
    Rect bounds = Vision.viewport(frame);
    double difference = Math.abs((double) v.viewW / v.viewH - (double) bounds.width() / bounds.height());
    return difference <= .025 ? bounds : null;
  }

  static boolean sameView(Vision v, Bitmap b) {
    Rect bounds = sharedViewport(v, b);
    if (bounds == null) return false;
    Bitmap a = v.image;
    int agree = 0, textured = 0, prior = 0;
    for (int j = 1; j <= 8; j++)
      for (int i = 1; i <= 12; i++) {
        int x = a.getPixel(a.getWidth() * i / 13, a.getHeight() * j / 9),
            y = b.getPixel(bounds.left + bounds.width() * i / 13, bounds.top + bounds.height() * j / 9);
        if (colorDiff(x, y) < 77) agree++;
        if (colorDiff(x, prior) > 75) textured++;
        prior = x;
      }
    return agree >= 67 && textured >= 12;
  }

  private static int colorDiff(int a, int b) {
    return Math.abs(Color.red(a) - Color.red(b))
        + Math.abs(Color.green(a) - Color.green(b))
        + Math.abs(Color.blue(a) - Color.blue(b));
  }

  @Override
  public synchronized void onDestroy() {
    if (live == this) live = null;
    notifyAll();
    if (screen != null) {
      screen.release();
      screen = null;
    }
    if (latest != null) {
      latest.close();
      latest = null;
    }
    if (reader != null) {
      ImageReader old = reader;
      reader = null;
      old.close();
    }
    if (projection != null) {
      projection.stop();
      projection = null;
    }
    if (thread != null) thread.quitSafely();
    stopForeground(STOP_FOREGROUND_REMOVE);
    super.onDestroy();
  }
}
