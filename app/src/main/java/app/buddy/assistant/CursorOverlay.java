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
 * A mouse-like cursor overlay: a symmetric, swept arrow in cyan and violet with a glow.
 * Buddy moves it to show where it is interacting on screen.
 */
final class CursorOverlay {
    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final int SIZE = 36; // the window, in dp
    private static final int TIP = 6; // the arrow's tip from the window's left and top, in dp: room for the glow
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
        int left = Math.round(px) - dp(TIP), top = Math.round(py) - dp(TIP);
        return new android.graphics.Rect(left, top, left + dp(SIZE), top + dp(SIZE));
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
        int size = dp(SIZE);
        if (view == null) {
            view = new CursorView(ctx);
            lp = new WindowManager.LayoutParams(
                    size, size,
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
        int pad = dp(TIP); // the arrow's tip sits this far inside its window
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
            view.setPivotX(dp(TIP)); // shrink around the tip, so it stays on the point being clicked
            view.setPivotY(dp(TIP));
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
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final Path spine = new Path();

        CursorView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float u = w / (float) SIZE; // one dp
            float t = TIP * u;
            // Symmetric about the diagonal through the tip: two equal wings and a notch between them.
            arrow.reset();
            arrow.moveTo(t, t);
            arrow.lineTo(t + 6.5f * u, t + 24f * u);
            arrow.lineTo(t + 11f * u, t + 11f * u);
            arrow.lineTo(t + 24f * u, t + 6.5f * u);
            arrow.close();
            spine.reset();
            spine.moveTo(t + 3.5f * u, t + 3.5f * u);
            spine.lineTo(t + 9f * u, t + 9f * u);

            glow.setColor(0xFF00E5FF);
            glow.setShadowLayer(4.5f * u, 0, 0, 0xFF00E5FF);
            fill.setShader(new LinearGradient(t, t, t + 18f * u, t + 18f * u,
                    new int[]{0xFF18FFFF, 0xFF2979FF, 0xFFAA00FF}, null, Shader.TileMode.CLAMP));
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeJoin(Paint.Join.ROUND);
            edge.setStrokeWidth(1.4f * u);
            edge.setColor(0xFFF2FDFF); // a light rim: visible on dark screens, the glow and gradient on light ones
            core.setStyle(Paint.Style.STROKE);
            core.setStrokeCap(Paint.Cap.ROUND);
            core.setStrokeWidth(1.6f * u);
            core.setColor(0xE6FFFFFF);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawPath(arrow, glow);
            canvas.drawPath(arrow, fill);
            canvas.drawPath(arrow, edge);
            canvas.drawPath(spine, core);
        }
    }
}
