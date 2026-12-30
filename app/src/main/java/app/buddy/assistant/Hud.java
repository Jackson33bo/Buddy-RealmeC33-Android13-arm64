package app.buddy.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.Random;

/**
 * The futuristic look of the Crystal surface in dark mode: a circuit backdrop and glowing panels with corner
 * brackets. All drawn, no pictures, so it follows the accent colour and any screen size.
 */
final class Hud {
    private Hud() {
    }

    static boolean on(Context c) {
        return Ui.DARK && "crystal".equals(Prefs.surface(c));
    }

    /** Behind a whole screen. */
    static Drawable backdrop(Context c) {
        return new Backdrop(c.getResources().getDisplayMetrics().density);
    }

    /** A card with a glowing edge; strong for what should stand out (the new chat button, the composer). */
    static Drawable panel(Context c, int radiusDp, boolean strong) {
        return new Panel(c.getResources().getDisplayMetrics().density, radiusDp, strong);
    }

    /** A glowing circle, for the agent tiles and the round buttons. */
    static Drawable ring(Context c, int color) {
        float d = c.getResources().getDisplayMetrics().density;
        return new Base() {
            @Override
            public void draw(Canvas canvas) {
                float x = getBounds().exactCenterX(), y = getBounds().exactCenterY();
                float r = Math.min(getBounds().width(), getBounds().height()) / 2f - 3 * d;
                p.setStyle(Paint.Style.FILL);
                p.setColor(Theme.withAlpha(color, 0x22));
                canvas.drawCircle(x, y, r, p);
                p.setStyle(Paint.Style.STROKE);
                for (int i = 3; i >= 1; i--) {
                    p.setStrokeWidth(i * 2 * d);
                    p.setColor(Theme.withAlpha(color, 0x18));
                    canvas.drawCircle(x, y, r, p);
                }
                p.setStrokeWidth(1.3f * d);
                p.setColor(Theme.withAlpha(color, 0xDD));
                canvas.drawCircle(x, y, r, p);
            }
        };
    }

    private abstract static class Base extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class Panel extends Base {
        private final float d, radius;
        private final boolean strong;
        private final RectF box = new RectF();

        Panel(float density, int radiusDp, boolean strong) {
            d = density;
            radius = radiusDp * density;
            this.strong = strong;
        }

        @Override
        public void draw(Canvas canvas) {
            int accent = Ui.ACCENT;
            box.set(getBounds());
            box.inset(3 * d, 3 * d);
            float r = Math.min(radius, box.height() / 2f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, box.top, 0, box.bottom,
                    Theme.blend(accent, Ui.CARD, strong ? 0.30f : 0.10f), Theme.withAlpha(Ui.CARD, 0xE6),
                    Shader.TileMode.CLAMP));
            canvas.drawRoundRect(box, r, r, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            for (int i = 3; i >= 1; i--) { // the glow: wider and fainter strokes under the edge
                p.setStrokeWidth(i * 2 * d);
                p.setColor(Theme.withAlpha(accent, strong ? 0x24 : 0x12));
                canvas.drawRoundRect(box, r, r, p);
            }
            p.setStrokeWidth(d);
            p.setColor(Theme.withAlpha(accent, strong ? 0xD0 : 0x70));
            canvas.drawRoundRect(box, r, r, p);
            // bright brackets on two opposite corners, and a short bar under the top edge
            p.setStrokeWidth(2.2f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(accent);
            float arm = Math.min(14 * d, box.height() / 4);
            corner(canvas, box.left, box.top, r, arm, 1, 1);
            corner(canvas, box.right, box.bottom, r, arm, -1, -1);
            canvas.drawLine(box.right - r - 26 * d, box.top, box.right - r - 8 * d, box.top, p);
        }

        private void corner(Canvas canvas, float x, float y, float r, float arm, int sx, int sy) {
            Path path = new Path();
            path.moveTo(x, y + sy * (r + arm));
            path.lineTo(x, y + sy * r);
            path.quadTo(x, y, x + sx * r, y);
            path.lineTo(x + sx * (r + arm), y);
            canvas.drawPath(path, p);
        }
    }

    private static final class Backdrop extends Base {
        private final float d;

        Backdrop(float density) {
            d = density;
        }

        @Override
        public void draw(Canvas canvas) {
            int w = getBounds().width(), h = getBounds().height(), accent = Ui.ACCENT;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, w, h, Theme.blend(accent, Ui.BG, 0.07f), Ui.BG, Shader.TileMode.CLAMP));
            canvas.drawRect(getBounds(), p);
            p.setShader(null);
            p.setStrokeWidth(1);
            p.setColor(Theme.withAlpha(accent, 0x0C));
            for (float x = 0; x < w; x += 28 * d) canvas.drawLine(x, 0, x, h, p);
            for (float y = 0; y < h; y += 28 * d) canvas.drawLine(0, y, w, y, p);
            // circuit traces from both sides: the same every time
            Random random = new Random(7);
            p.setStrokeWidth(1.2f * d);
            p.setColor(Theme.withAlpha(accent, 0x2A));
            for (int i = 0; i < 16; i++) {
                int side = i % 2 == 0 ? 1 : -1;
                float x = side > 0 ? 0 : w, y = random.nextFloat() * h;
                float a = x + side * (20 + random.nextInt(50)) * d, bend = (random.nextBoolean() ? 1 : -1) * 18 * d;
                float end = a + side * (18 * d + random.nextInt(40) * d);
                canvas.drawLine(x, y, a, y, p);
                canvas.drawLine(a, y, a + side * 18 * d, y + bend, p);
                canvas.drawLine(a + side * 18 * d, y + bend, end, y + bend, p);
                canvas.drawCircle(end, y + bend, 2.2f * d, p);
            }
        }
    }
}
