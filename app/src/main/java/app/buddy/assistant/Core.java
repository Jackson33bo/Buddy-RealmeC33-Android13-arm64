package app.buddy.assistant;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * Buddy: a dark lens with a light at its centre and the rings of an instrument around it, in the accent colour. No
 * face: what it's doing shows in the rings (turning while it works, open while it's dragged) and in the light.
 * The launcher icon (ic_launcher_foreground) is the same drawing in the default colour.
 */
final class Core extends Drawable {
    static final int IDLE = 0, THINKING = 1, PAUSED = 2,
            LIFTED = 3,  // held by the finger
            CLOSING = 4; // over the dismiss target

    private static final int AMBER = 0xFFFFC46B, RED = 0xFFFF8A75;
    /** The outer ring's three arcs: where each starts and how long it is, in degrees (uneven, as a dial's). */
    private static final float[][] ARCS = {{-68, 112}, {62, 74}, {158, 104}};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), body = new Paint(Paint.ANTI_ALIAS_FLAG),
            rim = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG), light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int state, color;
    private final boolean detail;
    private int alpha = 255;

    /** detail: room for the fine marks (not in a 24 dp avatar). */
    Core(int state, boolean detail) {
        this.state = state;
        this.detail = detail;
        color = state == PAUSED ? AMBER : state == CLOSING ? RED : Ui.ACCENT;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(.9f);
        // drawn in a space of its own, 56 across with 0,0 in the middle
        body.setShader(new RadialGradient(-7, -10, 38, new int[]{Theme.blend(color, 0xFF0B1726, .30f),
                Theme.blend(color, 0xFF081120, .09f), 0xFF040912}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(-19, -19, 19, 19, new int[]{0xE6FFFFFF, Theme.withAlpha(color, 0x55),
                Theme.withAlpha(color, 0x33), 0x80FFD2B8}, new float[]{0, .35f, .7f, 1}, Shader.TileMode.CLAMP));
        glow.setShader(new RadialGradient(0, 0, 17, new int[]{Theme.withAlpha(color, 0xB0), Theme.withAlpha(color, 0x38),
                Theme.withAlpha(color, 0)}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
        light.setShader(new RadialGradient(0, 0, 6.4f, new int[]{0xFFFFFFFF, Theme.blend(0xFFFFFFFF, color, .72f), color},
                new float[]{0, .45f, 1}, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 56f;
        if (s <= 0) return;
        boolean turning = state == THINKING && ValueAnimator.areAnimatorsEnabled();
        float t = turning ? SystemClock.uptimeMillis() % 3600000 / 1000f : 0;
        int saved = alpha < 255 ? c.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha) : c.save();
        c.translate(b.exactCenterX(), b.exactCenterY());
        c.scale(s, s);
        c.drawCircle(0, 0, 26.4f, body);
        c.drawCircle(0, 0, 26.4f, rim);
        c.drawCircle(0, 0, 17, glow);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        float out = state == LIFTED ? 22.6f : state == CLOSING ? 19.4f : 21.2f; // open in the hand, drawn in to close
        c.save();
        c.rotate(t * 46);
        ring(c, out, detail ? 2.3f : 3.2f, state == PAUSED ? 0x99 : 0xFF);
        c.restore();
        if (detail) {
            c.save();
            c.rotate(-t * 24);
            p.setStrokeWidth(.8f);
            for (int i = 0; i < 40; i++) {
                boolean mark = i % 10 == 0;
                p.setColor(Theme.withAlpha(color, mark ? 0xE0 : 0x66));
                c.drawLine(0, -17.4f, 0, mark ? -14.2f : -15.8f, p);
                c.rotate(9);
            }
            c.restore();
        }
        p.setStrokeWidth(detail ? 1.1f : 1.8f);
        p.setColor(Theme.withAlpha(color, 0xA8));
        c.drawCircle(0, 0, detail ? 11.2f : 12.6f, p);

        if (state == PAUSED) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Theme.blend(0xFFFFFFFF, color, .55f));
            c.drawRoundRect(-4.6f, -5.4f, -1.5f, 5.4f, 1.2f, 1.2f, p);
            c.drawRoundRect(1.5f, -5.4f, 4.6f, 5.4f, 1.2f, 1.2f, p);
        } else {
            float beat = turning ? 1 + .13f * (float) Math.sin(t * 4.2f) : state == LIFTED ? 1.15f : state == CLOSING ? .62f : 1;
            c.scale(beat, beat);
            c.drawCircle(0, 0, 6.4f, light);
        }
        c.restoreToCount(saved);
        if (turning) invalidateSelf();
    }

    private void ring(Canvas c, float r, float width, int a) {
        box.set(-r, -r, r, r);
        p.setStrokeWidth(width);
        p.setColor(Theme.withAlpha(color, a));
        for (float[] arc : ARCS) c.drawArc(box, arc[0], arc[1], false, p);
    }

    @Override
    public int getIntrinsicWidth() {
        return 168;
    }

    @Override
    public int getIntrinsicHeight() {
        return 168;
    }

    @Override
    public void setAlpha(int a) {
        alpha = a;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter f) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
