package app.buddy.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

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

    /** Behind a whole screen: the circuit picture, filling it without stretching. */
    static Drawable backdrop(Context c) {
        Bitmap picture = BitmapFactory.decodeResource(c.getResources(), R.drawable.hud_background);
        return new Base() {
            @Override
            public void draw(Canvas canvas) {
                Rect to = getBounds();
                float scale = Math.max((float) to.width() / picture.getWidth(), (float) to.height() / picture.getHeight());
                int w = Math.round(to.width() / scale), h = Math.round(to.height() / scale);
                int x = (picture.getWidth() - w) / 2;
                p.setFilterBitmap(true);
                canvas.drawBitmap(picture, new Rect(x, 0, x + w, h), to, p);
            }
        };
    }

    /** A screen's own background: none over the backdrop, else the plain colour. */
    static void page(View v) {
        if (on(v.getContext())) v.setBackground(null);
        else v.setBackgroundColor(Ui.BG);
    }

    /** A plain card, glowing with the new look. */
    static Drawable card(Context c, int radiusDp) {
        return on(c) ? panel(c, radiusDp, false) : Ui.rounded(c, Ui.CARD, radiusDp);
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
}
