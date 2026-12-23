package app.buddy.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * A simple mouse-like cursor overlay (purple/blue gradient, no border/ornaments).
 * Buddy moves it to show where it is interacting on screen.
 */
final class CursorOverlay {
    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams lp;
    private CursorView view;
    private boolean shown;
    private final Runnable hideRunnable = this::hide;
    private volatile float px, py; // the point the arrow's tip is at, in screen pixels
    private boolean pinned; // Buddy Mouse is on: the pointer stays
    private boolean locked; // lock screen: no pointer

    CursorOverlay(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    float x() { return px; }

    float y() { return py; }

    /** Where the pointer's window is, or null when it isn't shown. */
    android.graphics.Rect bounds() {
        if (!shown) return null;
        int size = dp(28);
        return new android.graphics.Rect(Math.round(px), Math.round(py), Math.round(px) + size, Math.round(py) + size + dp(6));
    }

    /** Moves the pointer; it appears only if pinned or already shown. */
    void setPosition(float x, float y) {
        px = x;
        py = y;
        main.post(() -> {
            stopMotion();
            if (shown || pinned) place(px, py);
        });
    }

    void setPinned(boolean on) {
        main.post(() -> {
            pinned = on;
            main.removeCallbacks(hideRunnable);
            if (on) place(px, py);
            else removeNow();
        });
    }

    void setLocked(boolean on) {
        main.post(() -> {
            locked = on;
            if (on) removeNow();
            else if (pinned) place(px, py);
        });
    }

    /** Back on top of windows added after it (the panel, Vision's boxes). */
    void raise() {
        main.post(() -> {
            if (!shown || view == null) return;
            try {
                wm.removeViewImmediate(view);
                wm.addView(view, lp);
            } catch (Exception e) {
                shown = false;
            }
        });
    }

    private void removeNow() {
        main.removeCallbacks(hideRunnable);
        stopMotion();
        if (!shown || view == null) return;
        try { wm.removeView(view); } catch (Exception ignored) {}
        shown = false;
    }

    void showAt(float x, float y) {
        main.post(() -> showAtMain(x, y));
    }

    /** How long the pointer takes to slide to a new point. The touch doesn't wait for it. */
    private static final long GLIDE_MS = 150;
    private android.animation.ValueAnimator motion;

    /** Goes along with a swipe or a scroll: from its first point to its last, in the time the finger takes. */
    void follow(float fromX, float fromY, float toX, float toY, long ms) {
        main.post(() -> {
            stopMotion();
            place(fromX, fromY);
            glide(toX, toY, ms);
        });
    }

    void showAtMain(float x, float y) {
        stopMotion();
        // already on screen: slide there; else appear there
        if (shown) glide(x, y, GLIDE_MS);
        else place(x, y);
    }

    private void stopMotion() {
        if (motion != null) motion.cancel();
        motion = null;
    }

    private void glide(float x, float y, long ms) {
        if (!shown) {
            place(x, y);
            return;
        }
        final float x0 = px, y0 = py;
        motion = android.animation.ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(ms);
        motion.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            place(x0 + (x - x0) * f, y0 + (y - y0) * f);
        });
        motion.start();
    }

    private void place(float x, float y) {
        px = x;
        py = y;
        if (wm == null || locked) return;
        int size = dp(28);
        if (view == null) {
            view = new CursorView(ctx);
            lp = new WindowManager.LayoutParams(
                    size, size + dp(6),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            // screen coordinates, under the status bar and a camera cutout too
            lp.setFitInsetsTypes(0);
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        int pad = Math.round(size * 0.06f); // the arrow's tip sits this far inside its window
        lp.x = Math.round(x) - pad;
        lp.y = Math.round(y) - pad;
        try {
            if (!shown) {
                wm.addView(view, lp);
                shown = true;
            } else {
                wm.updateViewLayout(view, lp);
            }
        } catch (Exception ignored) {
            shown = false;
        }
        view.setAlpha(1f);
        main.removeCallbacks(hideRunnable);
        if (!pinned) main.postDelayed(hideRunnable, 1800);
    }

    void hide() {
        main.post(() -> {
            if (!pinned) removeNow();
        });
    }

    void pulse() {
        tapPulse();
    }

    void tapPulse() {
        main.post(() -> {
            if (view == null || !shown) return;
            view.animate().cancel();
            view.setScaleX(0.82f);
            view.setScaleY(0.82f);
            view.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
        });
    }

    private int dp(int n) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return Math.round(n * d);
    }

    static final class CursorView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        CursorView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            path.reset();
            // Normal pointer arrow shape (tip at top-left)
            float pad = w * 0.06f;
            float left = pad;
            float top = pad;
            float right = w * 0.78f;
            float bottom = h * 0.82f;
            float midX = w * 0.40f;
            float midY = h * 0.62f;
            float tailLeft = w * 0.34f;
            float tailRight = w * 0.52f;
            float tailBottom = h - pad;

            path.moveTo(left, top);
            path.lineTo(left, bottom);
            path.lineTo(midX, midY);
            path.lineTo(tailLeft, tailBottom);
            path.lineTo(tailRight, tailBottom * 0.98f);
            path.lineTo(midX + (tailRight - tailLeft) * 0.55f, midY - h * 0.03f);
            path.lineTo(right, midY - h * 0.03f);
            path.close();

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, w, h,
                    0xFF7C4DFF, 0xFF00B0FF, Shader.TileMode.CLAMP)); // purple -> blue
            // No stroke/border on purpose.
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawPath(path, paint);
        }
    }
}
