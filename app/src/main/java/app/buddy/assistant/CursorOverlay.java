package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.graphics.Rect;
import android.util.Base64;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.os.Handler;
import android.os.Looper;

/**
 * BUDDY AI CURSOR: an original crystalline navigation marker, not a stock mouse arrow.
 * The hotspot is the small apex at the upper-left (local coordinate 2,2), so screen
 * actions remain aligned with the visible point. The overlay never consumes touches.
 */
final class CursorOverlay {
    // Compressed WebP artwork cropped from the cursor reference supplied by the user.
    private static final String CURSOR_WEBP = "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";
    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams lp;
    private CursorView view;
    private boolean shown;
    private volatile float px, py;
    private boolean pinned, locked;
    private final Runnable settle = () -> {
        if (view != null && shown) view.setState(CursorView.NORMAL);
    };

    CursorOverlay(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    float x() { return px; }

    float y() { return py; }

    /** Screen-space bounds used to avoid detecting Buddy's own cursor as an icon. */
    Rect bounds() {
        int left = Math.round(px) - dp(2);
        int top = Math.round(py) - dp(2);
        return new Rect(left, top, left + dp(35), top + dp(39));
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

    void follow(float fromX, float fromY, float toX, float toY, long ms) {
        main.post(() -> {
            if (locked) return;
            if (view == null || !shown) showAtMain(fromX, fromY);
            else {
                px = fromX;
                py = fromY;
            }
            if (motion != null) motion.cancel();
            motion = ValueAnimator.ofFloat(0f, 1f);
            final float sx = fromX, sy = fromY;
            motion.setDuration(Math.max(80, ms));
            motion.setInterpolator(new LinearInterpolator());
            motion.addUpdateListener(a -> {
                float t = (Float) a.getAnimatedValue();
                showAtMain(sx + (toX - sx) * t, sy + (toY - sy) * t);
            });
            motion.start();
        });
    }

    void pulse() { tapPulse(); }

    private ValueAnimator motion;

    private void removeNow() {
        main.removeCallbacks(settle);
        if (motion != null) motion.cancel();
        if (shown && view != null) {
            try { wm.removeView(view); } catch (Exception ignored) {}
        }
        shown = false;
    }

    void showAt(float x, float y) {
        main.post(() -> showAtMain(x, y));
    }

    void showAtMain(float x, float y) {
        if (wm == null || locked) return;
        px = x;
        py = y;
        int width = dp(35), height = dp(39);
        if (view == null) {
            view = new CursorView(ctx);
            lp = new WindowManager.LayoutParams(
                    width, height,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
        }
        // The image's apex is at (2dp,2dp); compensate so the apex, not the view's
        // top-left corner, marks the exact target coordinate.
        lp.x = Math.max(0, Math.round(x) - dp(2));
        lp.y = Math.max(0, Math.round(y) - dp(2));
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
        view.setState(CursorView.MOVING);
        main.removeCallbacks(settle);
        main.postDelayed(settle, 170);
    }

    void hide() {
        main.post(this::removeNow);
    }

    void tapPulse() {
        main.post(() -> {
            if (view == null || !shown) return;
            main.removeCallbacks(settle);
            view.setState(CursorView.CLICK);
            view.animate().cancel();
            view.setScaleX(0.92f);
            view.setScaleY(0.92f);
            view.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
            main.postDelayed(settle, 300);
        });
    }

    /** Optional visual states for callers that know the current interaction phase. */
    void setThinking(boolean active) {
        main.post(() -> { if (view != null && shown) view.setState(active ? CursorView.THINKING : CursorView.NORMAL); });
    }

    void setSelecting(boolean active) {
        main.post(() -> { if (view != null && shown) view.setState(active ? CursorView.SELECTING : CursorView.NORMAL); });
    }

    void setDragging(boolean active) {
        main.post(() -> { if (view != null && shown) view.setState(active ? CursorView.DRAGGING : CursorView.NORMAL); });
    }

    private int dp(int n) {
        return Math.round(n * ctx.getResources().getDisplayMetrics().density);
    }

    static final class CursorView extends View {
        static final int NORMAL = 0, MOVING = 1, CLICK = 2, SELECTING = 3, THINKING = 4, DRAGGING = 5;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path silhouette = new Path();
        private final Path facetA = new Path();
        private final Path facetB = new Path();
        private final Path facetC = new Path();
        private final Path core = new Path();
        private final Path node = new Path();
        private final Path orbit = new Path();
        private final float density;
        private final Bitmap cursorBitmap;
        private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private int state = NORMAL;
        private float phase;
        private ValueAnimator animator;

        CursorView(Context context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            byte[] imageBytes = Base64.decode(CURSOR_WEBP, Base64.DEFAULT);
            cursorBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length);
            setWillNotDraw(false);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        void setState(int next) {
            if (state == next) return;
            state = next;
            if (animator != null) animator.cancel();
            if (next == THINKING || next == SELECTING || next == DRAGGING || next == CLICK) {
                animator = ValueAnimator.ofFloat(0f, 1f);
                animator.setDuration(next == CLICK ? 260 : 1100);
                animator.setRepeatCount(ValueAnimator.INFINITE);
                animator.setInterpolator(new LinearInterpolator());
                animator.addUpdateListener(a -> {
                    phase = (Float) a.getAnimatedValue();
                    invalidate();
                });
                animator.start();
            } else {
                phase = 0f;
                invalidate();
            }
        }

        private float d(float v) { return v * density; }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float sx = w / 46f, sy = h / 52f;
            silhouette.reset();
            // Four-faceted asymmetric crystal shard. Its apex is the actual action hotspot.
            silhouette.moveTo(2*sx, 2*sy);
            silhouette.lineTo(39*sx, 20*sy);
            silhouette.lineTo(29*sx, 27*sy);
            silhouette.lineTo(34*sx, 44*sy);
            silhouette.lineTo(27*sx, 48*sy);
            silhouette.lineTo(17*sx, 33*sy);
            silhouette.lineTo(8*sx, 41*sy);
            silhouette.lineTo(2*sx, 2*sy);
            silhouette.close();

            facetA.reset(); facetA.moveTo(2*sx,2*sy); facetA.lineTo(29*sx,27*sy);
            facetA.lineTo(17*sx,33*sy); facetA.close();
            facetB.reset(); facetB.moveTo(2*sx,2*sy); facetB.lineTo(39*sx,20*sy);
            facetB.lineTo(29*sx,27*sy); facetB.close();
            facetC.reset(); facetC.moveTo(17*sx,33*sy); facetC.lineTo(29*sx,27*sy);
            facetC.lineTo(34*sx,44*sy); facetC.lineTo(27*sx,48*sy); facetC.close();

            core.reset();
            core.moveTo(21*sx,20*sy); core.lineTo(28*sx,24*sy);
            core.lineTo(23*sx,31*sy); core.lineTo(16*sx,27*sy); core.close();

            node.reset();
            node.moveTo(35*sx,12*sy); node.lineTo(41*sx,15*sy);
            node.lineTo(38*sx,21*sy); node.lineTo(32*sx,18*sy); node.close();

            orbit.reset();
            orbit.moveTo(8*sx,8*sy);
            orbit.cubicTo(17*sx,-1*sy,37*sx,2*sy,41*sx,17*sy);
            orbit.cubicTo(45*sx,30*sy,32*sx,40*sy,20*sx,37*sy);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float pulse = (float)(0.5 + 0.5 * Math.sin(phase * Math.PI * 2));
            float cx = getWidth() * 0.5f, cy = getHeight() * 0.5f;
            p.clearShadowLayer();
            p.setShader(new RadialGradient(cx, cy, d(28),
                    new int[]{0x5575F7FF, 0x2270DFFF, 0x0000BFFF}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, d(28), p);
            p.setShader(null);
            c.save();
            float rotation = state == MOVING ? -2f : (state == THINKING ? (float)Math.sin(phase * Math.PI * 2) * 2f : 0f);
            float scale = state == CLICK ? 0.91f + pulse * 0.05f : 1f;
            c.rotate(rotation, cx, cy);
            c.scale(scale, scale, cx, cy);
            imagePaint.setAlpha(255);
            imagePaint.setShadowLayer(d(3.5f), 0, 0, 0xAA54DFFF);
            if (cursorBitmap != null) c.drawBitmap(cursorBitmap, null, new RectF(0, 0, getWidth(), getHeight()), imagePaint);
            imagePaint.clearShadowLayer();
            c.restore();
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d(1.3f));
            if (state == CLICK) {
                p.setColor((int)(0x3377EFFF + 0x5577EFFF * pulse));
                c.drawCircle(d(5), d(5), d(8 + 10 * pulse), p);
            } else if (state == SELECTING) {
                p.setColor(0xAA48E9FF);
                float r = d(5 + 2 * pulse);
                c.drawRoundRect(d(0), d(0), getWidth() - d(1), getHeight() - d(1), r, r, p);
            } else if (state == THINKING) {
                p.setColor(0x9975EFFF);
                c.drawCircle(cx, cy, d(23 + pulse * 5), p);
                c.drawCircle(cx, cy, d(28 + pulse * 4), p);
            } else if (state == DRAGGING) {
                p.setColor(0xCC45E7FF);
                c.drawLine(d(28), d(30), getWidth() - d(2), getHeight() - d(4), p);
                c.drawCircle(getWidth() - d(2), getHeight() - d(4), d(2 + pulse * 1.5f), p);
            } else if (state == MOVING) {
                p.setColor(0x8856E8FF);
                c.drawLine(d(9), d(39), d(1), d(48), p);
                c.drawLine(d(14), d(43), d(7), d(50), p);
            }
            p.setStyle(Paint.Style.FILL);
        }
    }
}
