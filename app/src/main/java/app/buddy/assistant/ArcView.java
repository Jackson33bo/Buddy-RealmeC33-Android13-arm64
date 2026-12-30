package app.buddy.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/**
 * The liquid between the dragged bubble and the dismiss target: near enough, the two pull toward each other and join by
 * a neck of glass, as two drops do. Let go on the target, it closes in one ripple. Positions are in screen pixels. It
 * draws only when something moved, so a bubble held still costs nothing.
 */
final class ArcView extends View {
    /** How near (dp) the drops start to pull, and when they touch. */
    private static final float PULL = 260, JOIN = 170;

    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path neck = new Path();
    private final int[] origin = new int[2];
    private final float dp;
    private float ax = Float.NaN, ay, bx = Float.NaN, by;
    private boolean snapped;
    private long ripple;

    ArcView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(1.2f * dp);
    }

    void update(float bubbleX, float bubbleY, float targetX, float targetY, boolean snapped) {
        ax = bubbleX;
        ay = bubbleY;
        bx = targetX;
        by = targetY;
        this.snapped = snapped;
        ripple = 0;
        invalidate();
    }

    /** The bubble went in: one ripple from the target. */
    void explode() {
        ax = Float.NaN;
        if (!Float.isNaN(bx) && android.animation.ValueAnimator.areAnimatorsEnabled()) ripple = System.nanoTime();
        invalidate();
    }

    void stop() {
        ax = Float.NaN;
        invalidate();
    }

    boolean idle() {
        return Float.isNaN(ax) && ripple == 0;
    }

    @Override
    protected void onDraw(Canvas c) {
        getLocationOnScreen(origin);
        c.translate(-origin[0], -origin[1]);
        int ice = Theme.blend(Ui.ACCENT, 0xFFFFFFFF, .35f);
        if (ripple != 0) {
            float t = (System.nanoTime() - ripple) / 1e9f / .42f;
            if (t >= 1) {
                ripple = 0;
                return;
            }
            float out = 1 - (1 - t) * (1 - t);
            edge.setShader(null);
            edge.setColor(Theme.withAlpha(ice, (int) (220 * (1 - t))));
            edge.setStrokeWidth((1 + 5 * (1 - t)) * dp);
            c.drawCircle(bx, by, (30 + 70 * out) * dp, edge);
            edge.setStrokeWidth(1.2f * dp);
            postInvalidateOnAnimation();
            return;
        }
        if (Float.isNaN(ax) || snapped) return;
        float dx = bx - ax, dy = by - ay, d = (float) Math.hypot(dx, dy) / dp;
        if (d > PULL || d < 1) return;
        float near = 1 - d / PULL;
        float ux = dx / (d * dp), uy = dy / (d * dp), nx = -uy, ny = ux;
        neck.rewind();
        if (d < JOIN) { // one body: wide at both drops, thin in the middle
            float wide = 25 * dp, thin = 22 * dp * (1 - d / JOIN);
            float mx = (ax + bx) / 2, my = (ay + by) / 2;
            neck.moveTo(ax + nx * wide, ay + ny * wide);
            neck.quadTo(mx + nx * thin * .3f, my + ny * thin * .3f, bx + nx * wide, by + ny * wide);
            neck.lineTo(bx - nx * wide, by - ny * wide);
            neck.quadTo(mx - nx * thin * .3f, my - ny * thin * .3f, ax - nx * wide, ay - ny * wide);
            neck.close();
        } else { // not yet: each one leans toward the other
            lean(ax, ay, ux, uy, near);
            lean(bx, by, -ux, -uy, near);
        }
        body.setShader(new LinearGradient(ax, ay, bx, by, new int[]{Theme.withAlpha(ice, 0xB0), Theme.withAlpha(ice, 0x5A),
                Theme.withAlpha(ice, 0xB0)}, null, Shader.TileMode.CLAMP));
        c.drawPath(neck, body);
        edge.setColor(0xCCFFFFFF);
        c.drawPath(neck, edge);
    }

    /** A drop at x,y drawn out to a tip in the direction ux,uy. */
    private void lean(float x, float y, float ux, float uy, float near) {
        float w = 22 * dp, tip = (30 + 60 * near) * dp;
        neck.moveTo(x - uy * w, y + ux * w);
        neck.quadTo(x + ux * 34 * dp, y + uy * 34 * dp, x + ux * tip, y + uy * tip);
        neck.quadTo(x + ux * 34 * dp, y + uy * 34 * dp, x + uy * w, y - ux * w);
        neck.close();
    }
}
