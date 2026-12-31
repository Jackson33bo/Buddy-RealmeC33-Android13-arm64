package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * The voice under the bubble while you talk to it with the chat closed (Tap the bubble to talk): on the same dark lens
 * as Buddy's (see Core), a voiceprint in the accent colour. What the microphone hears comes in at the middle and
 * travels outwards, so its shape is what you have just said. Draws itself every frame while shown.
 */
final class VoiceWaves extends View {
    private final Print print = new Print();
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float d;

    VoiceWaves(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(d);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Microphone loudness, 0..1. */
    void level(float v) {
        print.level(v);
    }

    /** false: starting or transcribing: a faint beat goes outwards. */
    void setLive(boolean on) {
        print.live = on;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        body.setShader(new LinearGradient(0, 0, 0, h, Theme.blend(Ui.ACCENT, 0xFF0B1726, .16f), 0xFF050A14, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(0, 0, w, h, new int[]{0xB3FFFFFF, Theme.withAlpha(Ui.ACCENT, 0x40), 0x59FFD2B8},
                new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        box.set(d, d, w - d, h - d);
        c.drawRoundRect(box, h / 2, h / 2, body);
        c.drawRoundRect(box, h / 2, h / 2, rim);
        print.draw(c, h * .42f, h * .2f, w - h * .42f, h * .8f, d);
        if (getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    /** The bars: each is as loud as it was a moment before the one nearer the middle. */
    private static final class Print {
        private static final long STEP_MS = 34;
        private final float[] past = new float[40];
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float target, level;
        private long at;
        boolean live;

        void level(float v) {
            target = Math.max(target, Math.min(1, v));
        }

        void draw(Canvas c, float left, float top, float right, float bottom, float d) {
            long now = SystemClock.uptimeMillis();
            if (at == 0 || now - at > 500) at = now;
            for (; now - at >= STEP_MS; at += STEP_MS) {
                System.arraycopy(past, 0, past, 1, past.length - 1);
                level += ((live ? target : 0) - level) * (target > level ? .8f : .5f); // (quick to rise, slower to fall)
                target *= .55f;
                past[0] = level;
            }
            float into = (now - at) / (float) STEP_MS, pitch = 4.6f * d, mid = (left + right) / 2, y = (top + bottom) / 2,
                    max = (bottom - top) / 2, thin = 1.1f * d;
            int n = Math.min(past.length - 2, (int) ((right - left) / 2 / pitch));
            boolean moves = ValueAnimator.areAnimatorsEnabled();
            for (int i = 0; i <= n; i++) {
                float out = i / (float) Math.max(1, n), v = i == 0 ? past[0] : past[i] + (past[i - 1] - past[i]) * into;
                v = (float) Math.pow(Math.min(1, v * 1.25f), .7) * (1 - .55f * out * out); // (a quiet voice shows too)
                float beat = live || !moves ? 0 : Math.max(0, 1 - Math.abs(out * 1.4f - now % 1300 / 1300f * 1.8f) * 5);
                float half = Math.max(thin, v * max + beat * 2.2f * d);
                p.setColor(Theme.withAlpha(Theme.blend(0xFFFFFFFF, Ui.ACCENT, .45f * (1 - out) * Math.min(1, v * 1.4f)),
                        Math.round(255 * (1 - .72f * out) * (v > .03f || beat > 0 ? 1 : .6f))));
                c.drawRoundRect(mid + i * pitch - thin, y - half, mid + i * pitch + thin, y + half, thin, thin, p);
                if (i > 0) c.drawRoundRect(mid - i * pitch - thin, y - half, mid - i * pitch + thin, y + half, thin, thin, p);
            }
        }
    }
}
