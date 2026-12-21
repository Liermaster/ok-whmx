package cn.wuhua.daybook;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** A dispatch receipt alone does not establish that Android delivered the touch on this display. */
final class TouchCheck {
  enum Result { RECEIVED, MISSING, UNAVAILABLE }

  static final class Failure extends Exception {
    Failure(String message) { super(message); }
  }

  static Result run(DailyService svc, long token, float x, float y) throws Exception {
    int display = svc.shotDisplay;
    long epoch = svc.frameEpoch;
    Result first = probe(svc, token, x, y, display, epoch, false);
    if (first != Result.MISSING || display <= 0) return first;
    // On secondary displays an interrupted gesture can leave the second
    // pointer down. Finish both strokes entirely on the assistant's pad.
    // The gesture callback is NOT proof of delivery. Require a new single tap.
    svc.check(token);
    if (probe(svc, token, x, y, display, epoch, true) == Result.UNAVAILABLE)
      return Result.MISSING;
    svc.pause(token, 200);
    return probe(svc, token, x, y, display, epoch, false);
  }

  private static Result probe(DailyService svc, long token, float x, float y,
      int display, long epoch, boolean pair) throws Exception {
    CompletableFuture<Result> result = new CompletableFuture<>();
    svc.main.post(() -> {
      if (!current(svc, token, display, epoch) || result.isDone()) {
        result.complete(Result.UNAVAILABLE);
        return;
      }
      try {
        View pad = svc.hud.touchTestPad(display, x, y);
        if (pad == null) { result.complete(Result.UNAVAILABLE); return; }
        result.whenComplete((v, e) -> svc.main.post(() -> {
          if (pad.isAttachedToWindow())
            pad.getContext().getSystemService(WindowManager.class).removeViewImmediate(pad);
        }));
        pad.postDelayed(() -> send(svc, pad, token, display, epoch, pair, result), 160);
      } catch (RuntimeException ex) {
        result.complete(Result.UNAVAILABLE);
      }
    });
    long end = SystemClock.elapsedRealtime() + 2800;
    try {
      while (SystemClock.elapsedRealtime() < end) {
        svc.check(token);
        try { return result.get(120, TimeUnit.MILLISECONDS); }
        catch (TimeoutException pending) { /* Allow Stop to cancel a pending probe. */ }
      }
      return Result.UNAVAILABLE;
    } finally {
      result.cancel(false);
    }
  }

  private static boolean current(DailyService svc, long token, int display, long epoch) {
    DailyService.GameWindow game = svc.window(svc.game);
    return svc.generation.get() == token && epoch == svc.focusEpoch
        && game != null && game.display == display && game.id == svc.shotWindowId
        && game.bounds.equals(svc.shotWindow)&&epoch==svc.frameEpoch;
  }

  static GestureDescription testGesture(int display, float x, float y, boolean pair) {
    GestureDescription.Builder builder = new GestureDescription.Builder().setDisplayId(display);
    Path path = new Path();
    path.moveTo(x, y);
    builder.addStroke(new GestureDescription.StrokeDescription(path, 0, pair ? 140 : 48));
    if (pair) {
      Path second = new Path();
      second.moveTo(x + 10, y);
      builder.addStroke(new GestureDescription.StrokeDescription(second, 30, 70));
    }
    return builder.build();
  }

  private static void send(DailyService svc, View pad, long token, int display, long epoch,
      boolean pair, CompletableFuture<Result> result) {
    if (result.isDone()) return;
    if (!current(svc, token, display, epoch) || !pad.isShown() || pad.getDisplay() == null
        || pad.getDisplay().getDisplayId() != display || pad.getWidth() < 32
        || pad.getHeight() < 12) { result.complete(Result.UNAVAILABLE); return; }
    int[] pos = new int[2];
    pad.getLocationOnScreen(pos);
    float cx = pad.getWidth() / 2f, cy = pad.getHeight() / 2f;
    android.graphics.Rect visible = new android.graphics.Rect();
    if (!pad.getLocalVisibleRect(visible) || !visible.contains((int)cx, (int)cy)
        || (pair && !visible.contains((int)cx + 10, (int)cy))) {
      result.complete(Result.UNAVAILABLE);
      return;
    }
    long issued = SystemClock.uptimeMillis();
    pad.setOnTouchListener(new View.OnTouchListener() {
      long down = -1;
      public boolean onTouch(View view, MotionEvent event) {
        if (pair) return true;
        boolean center = Math.abs(cx - event.getX()) <= 5 && Math.abs(cy - event.getY()) <= 5;
        switch (event.getActionMasked()) {
          case MotionEvent.ACTION_DOWN:
            down = center && event.getDownTime() >= issued ? event.getDownTime() : -1;
            break;
          case MotionEvent.ACTION_CANCEL: down = -1; break;
          case MotionEvent.ACTION_UP:
            if (center && down == event.getDownTime() && current(svc,token,display,epoch))
              result.complete(Result.RECEIVED);
            down = -1;
            break;
        }
        return true;
      }
    });
    GestureDescription tap = testGesture(display, pos[0] + cx, pos[1] + cy, pair);
    Runnable missing = () -> result.complete(current(svc,token,display,epoch) && pad.isShown()
        ? Result.MISSING : Result.UNAVAILABLE);
    try {
      if (!svc.dispatchGesture(tap, new AccessibilityService.GestureResultCallback() {
        public void onCompleted(GestureDescription gesture) { svc.main.postDelayed(missing, 300); }
        public void onCancelled(GestureDescription gesture) { svc.main.postDelayed(missing, 300); }
      }, svc.main)) { missing.run(); return; }
      svc.main.postDelayed(missing, 1500);
    } catch (RuntimeException ex) {
      result.complete(Result.UNAVAILABLE);
    }
  }
}
