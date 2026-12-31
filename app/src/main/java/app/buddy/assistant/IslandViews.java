package app.buddy.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;

/** The drawn pieces of the Dynamic Island (see DynamicIsland): its black shape, the status orb and the sound bars. */
final class IslandViews {
    private IslandViews() {
    }

    /** A sound level that moves like speech, for voices that don't report their loudness. */
    static float speechLikeLevel() {
        double t = SystemClock.uptimeMillis() / 1000.0;
        return (float) (0.3 + 0.4 * Math.abs(Math.sin(t * 7.1) * Math.sin(t * 2.3 + 1)));
    }

    /** An underdamped spring from 0 to 1: a small overshoot, then it settles. */
    static final class Spring implements Interpolator {
        private final double damping;

        Spring(double damping) {
            this.damping = damping;
        }

        @Override
        public float getInterpolation(float t) {
            if (t >= 1f) return 1f;
            double w = 8.5, wd = w * Math.sqrt(1 - damping * damping);
            return (float) (1 - Math.exp(-damping * w * t) * (Math.cos(wd * t) + damping * w / wd * Math.sin(wd * t)));
        }
    }

    /**
     * The black shape behind the island's content, which it clips: a pill at expansion 0, the whole card at 1.
     * While something speaks, a light runs around its edge.
     */
    static final class Shell extends FrameLayout {
        private final float dp;
        private final float pillWidth, pillHeight;
        private float expansion;
        private boolean speaking;
        private final Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final Matrix turn = new Matrix();
        private SweepGradient light;
        private float lightX, lightY;

        Shell(Context c, int pillWidth, int pillHeight) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            this.pillWidth = pillWidth;
            this.pillHeight = pillHeight;
            black.setColor(Color.BLACK);
            rim.setStyle(Paint.Style.STROKE);
            setWillNotDraw(false);
        }

        float expansion() {
            return expansion;
        }

        void setExpansion(float v) {
            expansion = v;
            invalidate();
        }

        void setSpeaking(boolean on) {
            if (speaking == on) return;
            speaking = on;
            invalidate();
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            float pad = getPaddingLeft(), e = Math.max(0f, Math.min(1.06f, expansion));
            float cardWidth = getWidth() - 2 * pad, cardHeight = getHeight() - 2 * pad;
            float w = pillWidth + (cardWidth - pillWidth) * e, h = pillHeight + (cardHeight - pillHeight) * e;
            float left = (getWidth() - w) / 2f;
            rect.set(left, pad, left + w, pad + h);
            float radius = pillHeight / 2 + (34 * dp - pillHeight / 2) * Math.min(1f, e);
            path.rewind();
            path.addRoundRect(rect, radius, radius, Path.Direction.CW);
            canvas.drawPath(path, black);
            int save = canvas.save();
            canvas.clipPath(path);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
            if (!speaking) return;
            float x = rect.centerX(), y = rect.centerY();
            if (light == null || x != lightX || y != lightY) {
                lightX = x;
                lightY = y;
                light = new SweepGradient(x, y, new int[]{0x00FFFFFF, 0xFFFFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.2f, 0.45f, 1f});
            }
            turn.setRotate(SystemClock.uptimeMillis() % 2400 * 360f / 2400, x, y);
            light.setLocalMatrix(turn);
            float level = speechLikeLevel();
            rim.setShader(light);
            rim.setStrokeWidth((3 + 5 * level) * dp); // a soft glow
            rim.setAlpha(70 + (int) (80 * level));
            canvas.drawPath(path, rim);
            rim.setStrokeWidth((1.4f + 1.6f * level) * dp); // and a crisp edge
            rim.setAlpha(230);
            canvas.drawPath(path, rim);
            postInvalidateOnAnimation();
        }
    }

    /**
     * Jarvis's status orb: a disc that breathes, sends out rings while listening and has a thin arc turning while
     * working. DONE and FAILED draw a tick or a square instead.
     */
    static final class Orb extends View {
        enum Mode { IDLE, LISTENING, WORKING, DONE, FAILED }

        private static final int WHITE = 0xFFF2F2F2, AMBER = 0xFFD9A44A, GREEN = 0xFF5FCB7A, RED = 0xFFE5675F;
        private Mode mode = Mode.IDLE;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tick = new Path();
        private final RectF arc = new RectF();

        Orb(Context c) {
            super(c);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setMode(Mode m) {
            if (mode == m) return;
            mode = m;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float t = SystemClock.uptimeMillis() / 1000f;
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy), core = r * 0.5f;
            paint.setStyle(Paint.Style.STROKE);
            if (mode == Mode.DONE) {
                paint.setColor(GREEN);
                paint.setStrokeWidth(r * 0.22f);
                tick.rewind();
                tick.moveTo(cx - r * 0.55f, cy);
                tick.lineTo(cx - r * 0.12f, cy + r * 0.42f);
                tick.lineTo(cx + r * 0.6f, cy - r * 0.4f);
                canvas.drawPath(tick, paint);
                return;
            }
            paint.setStrokeWidth(Math.max(1.5f, r * 0.09f));
            if (mode == Mode.LISTENING) {
                for (int i = 0; i < 2; i++) {
                    float p = (t * 0.8f + i * 0.5f) % 1f;
                    paint.setColor(WHITE);
                    paint.setAlpha((int) (140 * (1 - p)));
                    canvas.drawCircle(cx, cy, core + (r * 0.92f - core) * p, paint);
                }
            } else if (mode == Mode.WORKING) {
                float ring = r * 0.74f;
                paint.setColor(AMBER);
                paint.setAlpha(50);
                canvas.drawCircle(cx, cy, ring, paint);
                paint.setAlpha(255);
                arc.set(cx - ring, cy - ring, cx + ring, cy + ring);
                canvas.drawArc(arc, t * 240 % 360, 80, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(mode == Mode.WORKING ? AMBER : mode == Mode.FAILED ? RED : WHITE);
            if (mode == Mode.FAILED) {
                canvas.drawRect(cx - core * 0.8f, cy - core * 0.8f, cx + core * 0.8f, cy + core * 0.8f, paint);
                return;
            }
            float breathe = mode == Mode.IDLE ? 1f + 0.05f * (float) Math.sin(t * 1.6) : 1f;
            canvas.drawCircle(cx, cy, core * breathe, paint);
            postInvalidateOnAnimation();
        }
    }

    /** Four bars that bounce with a sound level. */
    static final class Bars extends View {
        interface Level {
            float get();
        }

        private static final float[] SHAPE = {0.6f, 1f, 0.8f, 0.5f};
        private final float[] heights = {0.15f, 0.15f, 0.15f, 0.15f};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Level level;

        Bars(Context c) {
            super(c);
            paint.setColor(Color.WHITE);
        }

        void setLevel(Level l) {
            level = l;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float l = level == null ? 0f : level.get();
            float t = SystemClock.uptimeMillis() / 1000f;
            float slot = getWidth() / 4f, bar = slot * 0.55f, h = getHeight();
            for (int i = 0; i < 4; i++) {
                float wobble = 0.75f + 0.25f * (float) Math.sin(t * (9 + i * 2.3f) + i);
                float target = Math.max(0.15f, Math.min(1f, l * 1.6f * SHAPE[i] * wobble));
                heights[i] += (target - heights[i]) * (target > heights[i] ? 0.6f : 0.18f); // up fast, down gently
                float bh = Math.max(bar, h * heights[i]), x = slot * i + (slot - bar) / 2;
                canvas.drawRoundRect(x, (h - bh) / 2, x + bar, (h + bh) / 2, bar / 2, bar / 2, paint);
            }
            if (level != null) postInvalidateOnAnimation();
        }
    }
}
