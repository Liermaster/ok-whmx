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

  static Result run(DailyService svc, long token, float x, float y) throws Exception {
    int display = svc.shotDisplay;
    long epoch = svc.frameEpoch;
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
        pad.postDelayed(() -> send(svc, pad, token, display, epoch, result), 160);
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
        && game != null && game.display == display;
  }

  private static void send(DailyService svc, View pad, long token, int display, long epoch,
      CompletableFuture<Result> result) {
    if (result.isDone()) return;
    if (!current(svc, token, display, epoch) || !pad.isShown() || pad.getWidth() == 0
        || pad.getHeight() == 0) { result.complete(Result.UNAVAILABLE); return; }
    int[] pos = new int[2];
    pad.getLocationOnScreen(pos);
    float cx = pad.getWidth() / 2f, cy = pad.getHeight() / 2f;
    long issued = SystemClock.uptimeMillis();
    pad.setOnTouchListener(new View.OnTouchListener() {
      long down = -1;
      public boolean onTouch(View view, MotionEvent event) {
        boolean center = Math.abs(cx - event.getX()) <= 5 && Math.abs(cy - event.getY()) <= 5;
        switch (event.getActionMasked()) {
          case MotionEvent.ACTION_DOWN:
            down = center && event.getDownTime() >= issued ? event.getDownTime() : -1;
            break;
          case MotionEvent.ACTION_CANCEL: down = -1; break;
          case MotionEvent.ACTION_UP:
            if (center && down == event.getDownTime()) result.complete(Result.RECEIVED);
            down = -1;
            break;
        }
        return true;
      }
    });
    Path path = new Path();
    path.moveTo(pos[0] + cx, pos[1] + cy);
    GestureDescription tap = new GestureDescription.Builder().setDisplayId(display)
        .addStroke(new GestureDescription.StrokeDescription(path, 0, 48)).build();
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
