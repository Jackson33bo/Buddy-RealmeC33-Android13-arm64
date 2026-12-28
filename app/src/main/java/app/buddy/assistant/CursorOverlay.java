package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;

/**
 * Buddy's pointer: the user's crystal artwork, drawn in its own proportions over a soft dark edge (so it shows on white
 * screens) and a cyan glow. The three are composed into one bitmap once: a still pointer costs nothing and a moving one
 * only moves its window. The apex of the artwork is the exact point that is touched. It never consumes touches.
 */
final class CursorOverlay {
    // Compressed WebP artwork cropped from the cursor reference supplied by the user.
    private static final String CURSOR_WEBP = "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";
    /** The artwork's size in its own pixels, and where its apex (the hotspot) is in them. */
    private static final float ART_W = 64, ART_H = 67, APEX_X = 5, APEX_Y = 2.5f;
    /** On screen: the artwork's width, and the room around it for the glow and the click ring (dp). */
    private static final int WIDTH_DP = 35, PAD_DP = 14;

    /** Where each hidden screen's agent last touched it (by chat), for its miniature. */
    private static final java.util.Map<String, float[]> HIDDEN = new java.util.concurrent.ConcurrentHashMap<>();
    private static Bitmap miniArt;

    static void hiddenAt(String chat, float x, float y) {
        if (chat != null) HIDDEN.put(chat, new float[]{x, y});
    }

    /** The miniature with the mouse where the agent last touched; screenWidth: the hidden screen's, in pixels. */
    static Bitmap onMiniature(Bitmap picture, String chat, int screenWidth) {
        float[] at = HIDDEN.get(chat);
        if (at == null || screenWidth <= 0) return picture;
        if (miniArt == null) {
            byte[] bytes = Base64.decode(CURSOR_WEBP, Base64.DEFAULT);
            miniArt = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        }
        Bitmap out = picture.copy(Bitmap.Config.ARGB_8888, true);
        if (out == null || miniArt == null) return picture;
        float scale = out.getWidth() / (float) screenWidth;
        float w = out.getWidth() * 0.14f, h = w * ART_H / ART_W; // (large enough to see on a small tile)
        float left = at[0] * scale - w * APEX_X / ART_W, top = at[1] * scale - h * APEX_Y / ART_H;
        new Canvas(out).drawBitmap(miniArt, null, new RectF(left, top, left + w, top + h),
                new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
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

    CursorOverlay(Context ctx) {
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
            composed = compose(pad, w, h);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(dp(2));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // TalkBack has nothing to read here
        }

        private Bitmap compose(int pad, int w, int h) {
            byte[] bytes = Base64.decode(CURSOR_WEBP, Base64.DEFAULT);
            Bitmap art = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            if (art == null) return out;
            Bitmap scaled = Bitmap.createScaledBitmap(art, w, h, true);
            Canvas c = new Canvas(out);
            Bitmap shape = scaled.extractAlpha();
            halo(c, shape, pad, dp(6), 0x8854DFFF); // cyan glow
            halo(c, shape, pad, dp(2), 0xE6000000); // dark edge: contrast on light screens
            c.drawBitmap(art, null, new RectF(pad, pad, pad + w, pad + h), imagePaint);
            shape.recycle();
            if (scaled != art) scaled.recycle();
            art.recycle();
            return out;
        }

        private void halo(Canvas c, Bitmap shape, int pad, int radius, int color) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            p.setMaskFilter(new BlurMaskFilter(Math.max(1, radius), BlurMaskFilter.Blur.NORMAL));
            c.drawBitmap(shape, pad, pad, p);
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
            ringPaint.setColor(0xFF12A9D6);
            ringPaint.setAlpha(Math.round(255 * (1 - ring)));
            c.drawCircle(hotX, hotY, dp(4) + dp(10) * ring, ringPaint);
        }
    }
}
