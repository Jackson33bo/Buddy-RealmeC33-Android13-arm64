package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;

/**
 * Buddy's pointer: a computer's plain black arrow with a white edge (so it shows on dark screens too) and a light
 * shadow. It is drawn into one bitmap once: a still pointer costs nothing and a moving one only moves its window. Its
 * tip is the exact point that is touched. It never consumes touches.
 */
final class CursorOverlay {
    /** The arrow in its own units: its outline from the tip, its size with the edge, and where the tip is in that. */
    private static final float[] ARROW = {0, 0, 0, 16.6f, 3.9f, 12.9f, 6.5f, 18.9f, 9.1f, 17.8f, 6.6f, 11.9f, 11.9f, 11.9f};
    private static final float EDGE = 1.1f, ART_W = 14.4f, ART_H = 22, APEX_X = 1.2f, APEX_Y = 2;
    /** On screen: its width, and the room around it for the shadow and the click ring (dp). */
    private static final int WIDTH_DP = 21, PAD_DP = 14;

    /** The arrow, its box at left, top and w wide. */
    private static void arrow(Canvas c, float left, float top, float w, boolean shadow, boolean white) {
        Path path = new Path();
        for (int i = 0; i < ARROW.length; i += 2) {
            if (i == 0) path.moveTo(ARROW[0], ARROW[1]);
            else path.lineTo(ARROW[i], ARROW[i + 1]);
        }
        path.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.save();
        c.translate(left, top);
        c.scale(w / ART_W, w / ART_W);
        c.translate(APEX_X, APEX_Y);
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(2 * EDGE);
        if (shadow) {
            p.setColor(0x73000000);
            p.setMaskFilter(new BlurMaskFilter(1.5f, BlurMaskFilter.Blur.NORMAL));
            c.save();
            c.translate(.5f, 1.1f);
            c.drawPath(path, p);
            c.restore();
            p.setMaskFilter(null);
        }
        p.setColor(white ? 0xFF000000 : 0xFFFFFFFF);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(white ? 0xFFFFFFFF : 0xFF000000);
        c.drawPath(path, p);
        c.restore();
    }

    /** Where each hidden screen's agent last touched it (by chat), for its miniature. */
    private static final java.util.Map<String, float[]> HIDDEN = new java.util.concurrent.ConcurrentHashMap<>();

    static void hiddenAt(String chat, float x, float y) {
        if (chat != null) HIDDEN.put(chat, new float[]{x, y});
    }

    /** The miniature with the mouse where the agent last touched; screenWidth: the hidden screen's, in pixels. */
    static Bitmap onMiniature(Bitmap picture, String chat, int screenWidth) {
        float[] at = HIDDEN.get(chat);
        if (at == null || screenWidth <= 0) return picture;
        Bitmap out = picture.copy(Bitmap.Config.ARGB_8888, true);
        if (out == null) return picture;
        float scale = out.getWidth() / (float) screenWidth;
        float w = out.getWidth() * 0.09f, h = w * ART_H / ART_W; // (large enough to see on a small tile)
        float left = at[0] * scale - w * APEX_X / ART_W, top = at[1] * scale - h * APEX_Y / ART_H;
        arrow(new Canvas(out), left, top, w, false, false);
        return out;
    }

    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams lp;
    private CursorView view;
    private ValueAnimator motion;
    private boolean shown;
    private volatile float px, py;
    private boolean pinned, locked;

    /** The second hand's: white with a black edge. */
    private final boolean white;

    CursorOverlay(Context ctx) {
        this(ctx, false);
    }

    boolean locked() { return locked; }

    CursorOverlay(Context ctx, boolean white) {
        this.white = white;
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    float x() { return px; }

    float y() { return py; }

    /** Screen-space bounds of the artwork, used to avoid detecting Buddy's own cursor as an icon. */
    Rect bounds() {
        float w = dp(WIDTH_DP), h = w * ART_H / ART_W;
        int left = (int) Math.floor(px - w * APEX_X / ART_W), top = (int) Math.floor(py - h * APEX_Y / ART_H);
        return new Rect(left, top, left + (int) Math.ceil(w) + 1, top + (int) Math.ceil(h) + 1);
    }

    /** Keep the image cursor at the current pointer coordinate. */
    void setPosition(float x, float y) {
        px = x;
        py = y;
        main.post(() -> {
            if (shown || pinned) showAtMain(px, py);
        });
    }

    void setPinned(boolean on) {
        main.post(() -> {
            pinned = on;
            if (on && !locked) showAtMain(px, py);
            else if (!on) removeNow();
        });
    }

    void setLocked(boolean on) {
        main.post(() -> {
            locked = on;
            if (on) removeNow();
            else if (pinned) showAtMain(px, py);
        });
    }

    /** Restore the cursor above overlays added later. */
    void raise() {
        main.post(() -> {
            if (!shown || view == null || wm == null) return;
            try {
                wm.removeViewImmediate(view);
                wm.addView(view, lp);
            } catch (Exception e) {
                shown = false;
            }
        });
    }

    /** Glides along a stroke. With the phone's animations switched off, Android jumps straight to the end. */
    void follow(float fromX, float fromY, float toX, float toY, long ms) {
        main.post(() -> {
            if (locked) return;
            stopMotion();
            showAtMain(fromX, fromY);
            motion = ValueAnimator.ofFloat(0f, 1f);
            motion.setDuration(Math.max(80, ms));
            motion.setInterpolator(new LinearInterpolator());
            motion.addUpdateListener(a -> {
                float t = (Float) a.getAnimatedValue();
                showAtMain(fromX + (toX - fromX) * t, fromY + (toY - fromY) * t);
            });
            motion.start();
        });
    }

    /** Along all of a finger's path, from when it comes down. */
    void follow(java.util.List<float[]> path, long at, long ms) {
        main.post(() -> {
            if (locked || path.isEmpty()) return;
            stopMotion();
            int n = path.size();
            float[] far = new float[n];
            for (int i = 1; i < n; i++) far[i] = far[i - 1] + (float) Math.hypot(path.get(i)[0] - path.get(i - 1)[0], path.get(i)[1] - path.get(i - 1)[1]);
            showAtMain(path.get(0)[0], path.get(0)[1]);
            if (n < 2 || far[n - 1] <= 0) {
                main.postDelayed(this::pulse, at);
                return;
            }
            motion = ValueAnimator.ofFloat(0f, far[n - 1]);
            motion.setStartDelay(at);
            motion.setDuration(Math.max(80, ms));
            motion.setInterpolator(new LinearInterpolator());
            motion.addUpdateListener(a -> {
                float d = (Float) a.getAnimatedValue();
                int i = 1;
                while (i < n - 1 && far[i] < d) i++;
                float t = far[i] > far[i - 1] ? (d - far[i - 1]) / (far[i] - far[i - 1]) : 1;
                float[] p = path.get(i - 1), q = path.get(i);
                showAtMain(p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t);
            });
            motion.start();
        });
    }

    void pulse() { tapPulse(); }

    private void stopMotion() {
        if (motion != null) motion.cancel();
        motion = null;
    }

    private void removeNow() {
        stopMotion();
        if (view != null) view.stopRing();
        if (shown && view != null) {
            try { wm.removeView(view); } catch (Exception ignored) {}
        }
        shown = false;
    }

    void showAt(float x, float y) {
        main.post(() -> {
            stopMotion();
            showAtMain(x, y);
        });
    }

    private void showAtMain(float x, float y) {
        if (wm == null || locked) return;
        px = x;
        py = y;
        if (view == null) {
            view = new CursorView(ctx);
            lp = new WindowManager.LayoutParams(
                    view.width, view.height,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
        }
        // the apex, not the window's corner, marks the point (the window may hang off the screen's edge)
        int left = Math.round(x - view.hotX), top = Math.round(y - view.hotY);
        if (shown && left == lp.x && top == lp.y) return; // nothing moved: no call to the window manager
        lp.x = left;
        lp.y = top;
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
    }

    void hide() {
        main.post(this::removeNow);
    }

    void tapPulse() {
        main.post(() -> {
            if (view != null && shown) view.ring();
        });
    }

    private int dp(int n) {
        return Math.round(n * ctx.getResources().getDisplayMetrics().density);
    }

    private final class CursorView extends View {
        final int width, height;
        final float hotX, hotY;
        private final Bitmap composed;
        private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float ring = -1; // 0..1 while a click's ring is showing
        private ValueAnimator ringAnimator;

        CursorView(Context context) {
            super(context);
            int pad = dp(PAD_DP), w = dp(WIDTH_DP), h = Math.round(w * ART_H / ART_W);
            width = w + 2 * pad;
            height = h + 2 * pad;
            hotX = pad + w * APEX_X / ART_W;
            hotY = pad + h * APEX_Y / ART_H;
            composed = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            arrow(new Canvas(composed), pad, pad, w, true, white);
            ringPaint.setStyle(Paint.Style.STROKE);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // TalkBack has nothing to read here
        }

        /** One short ring at the apex; nothing keeps running afterwards. */
        void ring() {
            stopRing();
            ringAnimator = ValueAnimator.ofFloat(0f, 1f);
            ringAnimator.setDuration(260);
            ringAnimator.addUpdateListener(a -> {
                float t = (Float) a.getAnimatedValue();
                ring = t < 1 ? t : -1;
                invalidate();
            });
            ringAnimator.start();
        }

        void stopRing() {
            if (ringAnimator != null) ringAnimator.cancel();
            ring = -1;
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawBitmap(composed, 0, 0, imagePaint);
            if (ring < 0) return;
            for (int edge = 1; edge >= 0; edge--) { // (black with a white edge, as the arrow)
                ringPaint.setColor(edge == 1 ? 0xFFFFFFFF : 0xFF000000);
                ringPaint.setStrokeWidth(dp(edge == 1 ? 3 : 1));
                ringPaint.setAlpha(Math.round(255 * (1 - ring)));
                c.drawCircle(hotX, hotY, dp(3) + dp(9) * ring, ringPaint);
            }
        }
    }
}
