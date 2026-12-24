package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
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
    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams lp;
    private CursorView view;
    private boolean shown;
    private final Runnable settle = () -> {
        if (view != null && shown) view.setState(CursorView.NORMAL);
    };

    CursorOverlay(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    void showAt(float x, float y) {
        main.post(() -> showAtMain(x, y));
    }

    void showAtMain(float x, float y) {
        if (wm == null) return;
        int width = dp(46), height = dp(52);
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
        main.post(() -> {
            main.removeCallbacks(settle);
            if (!shown || view == null) return;
            try { wm.removeView(view); } catch (Exception ignored) {}
            shown = false;
        });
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
        private int state = NORMAL;
        private float phase;
        private ValueAnimator animator;

        CursorView(Context context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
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
            float glow = state == THINKING ? 0.45f + pulse * 0.45f : 0.62f;

            // Soft cyan aura and a precise luminous apex.
            p.clearShadowLayer();
            p.setShader(new RadialGradient(d(19), d(24), d(29),
                    new int[]{0x6675F7FF, 0x2270DFFF, 0x0000BFFF}, null, Shader.TileMode.CLAMP));
            c.drawCircle(d(21), d(25), d(27), p);

            // Thin glass edge, white-cyan body and internal crystal facets.
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(0xEAF5FFFF); p.setShadowLayer(d(5), 0, 0, 0xAA53DFFFFF);
            c.drawPath(silhouette, p); p.clearShadowLayer();
            p.setShader(new LinearGradient(0, 0, d(39), d(48),
                    new int[]{0xFFFFFFFF, 0xFFB9F4FF, 0xFF8278E8},
                    null, Shader.TileMode.CLAMP));
            c.drawPath(silhouette, p);
            p.setShader(null); p.setColor(0xBFFFFFFF); c.drawPath(facetA, p);
            p.setColor(0x8866DFFF); c.drawPath(facetB, p);
            p.setColor(0xAA7D8BFF); c.drawPath(facetC, p);

            // Glowing central AI crystal.
            p.setShader(new RadialGradient(d(22), d(25), d(10),
                    new int[]{0xFFFFFFFF, 0xFF38E8FF, 0xFF2868E8}, null, Shader.TileMode.CLAMP));
            c.drawPath(core, p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(0.8f)); p.setColor(0xDDFFFFFF);
            c.drawPath(silhouette, p); p.setStyle(Paint.Style.FILL);

            // Floating orbital crystal node.
            p.setColor(0xFFBDFBFF); p.setShadowLayer(d(4), 0, 0, 0xFF35DFFF);
            c.drawPath(node, p); p.clearShadowLayer();

            if (state == MOVING) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(1.3f)); p.setColor(0x8856E8FF);
                c.drawLine(d(9), d(39), d(1), d(48), p);
                c.drawLine(d(14), d(43), d(7), d(50), p);
                p.setStyle(Paint.Style.FILL);
            } else if (state == CLICK) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(1.5f));
                p.setColor((int)(0x5577EFFF + (0x5577EFFF * pulse)));
                c.drawCircle(d(5), d(5), d(7 + 7*pulse), p);
                p.setStyle(Paint.Style.FILL);
            } else if (state == SELECTING) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(1.2f)); p.setColor(0xAA48E9FF);
                float r=d(5 + 2*pulse);
                c.drawRoundRect(d(0),d(0),d(45),d(50),r,r,p);
                p.setStyle(Paint.Style.FILL);
            } else if (state == THINKING) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(1.4f));
                p.setColor((int)(0x6675EFFF + 0x6675EFFF*pulse));
                c.drawCircle(d(22),d(25),d(15 + pulse*3),p);
                p.setStyle(Paint.Style.FILL);
            } else if (state == DRAGGING) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(1.3f)); p.setColor(0xCC45E7FF);
                c.drawLine(d(28),d(28),d(44),d(39),p);
                c.drawCircle(d(44),d(39),d(2 + pulse*1.5f),p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }
}
