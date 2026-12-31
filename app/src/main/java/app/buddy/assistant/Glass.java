package app.buddy.assistant;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;

/**
 * Buddy's surfaces: liquid glass. Every card, button, field and sheet is a pane lit from the top left: a clear body,
 * brighter where its edge bends the light, and a thin rim that goes from cool to warm, as real glass splits it.
 *
 * Nothing here blurs live. What's behind a screen is soft already (see backdrop), so a clear pane over it looks the
 * same as a blurred one, for two draw calls instead of the full-screen passes a modest phone can't spare.
 *
 * The proportions of the rim and the glide of the drop follow GlassKit (MIT, © 2026 Jungherz GmbH).
 */
final class Glass extends GradientDrawable {
    /** What a surface is for. FLAT: a plain colour, with the rim if it's big enough to be a pane. */
    static final int FLAT = 0,
            PANE = 1,    // a card, the nav bar
            RAISED = 2,  // a button or chip on a pane
            WELL = 3,    // pressed into the pane: fields, the track of a choice
            TINT = 4,    // coloured glass: the main button, what the user said
            SHEET = 5,   // solid, for what floats over other content (sheets, the bubble's panel)
            DROP = 6;    // the drop that marks what's chosen

    private static final int WARM = 0xFFFFD2B8;

    private final float density;
    private final boolean dark = Ui.DARK;
    private final int ice = Theme.blend(Ui.ACCENT, 0xFFFFFFFF, 0.34f), ink = Ui.TEXT, card = Ui.CARD;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    private int role, color, strokeColor, alpha = 255;
    private float strokeWidth, radius;
    private float[] radii;
    private boolean oval, dirty = true, small, dashed;

    private Glass(Context c, int role, int color) {
        density = c.getResources().getDisplayMetrics().density;
        this.role = role;
        this.color = color;
        super.setColor(color); // (its outline and opacity)
        rim.setStyle(Paint.Style.STROKE);
    }

    // ---------------------------------------------------------------- making one

    /** A surface of one of the palette's colours: the colour says what it is for. */
    static Glass of(Context c, int color) {
        int role = color == Ui.CARD || color == Ui.NAV ? PANE : color == Ui.CARD2 ? RAISED : color == Ui.BG ? WELL
                : color == Ui.ACCENT || color == Ui.USER ? TINT : FLAT;
        return new Glass(c, role, color);
    }

    static Glass of(Context c, int role, int color, float radiusDp) {
        Glass g = new Glass(c, role, color);
        g.setCornerRadius(radiusDp * g.density);
        return g;
    }

    static Glass sheet(Context c, float radiusDp) {
        return of(c, SHEET, Ui.CARD, radiusDp);
    }

    // ---------------------------------------------------------------- the shape (as GradientDrawable's)

    @Override
    public void setCornerRadius(float r) {
        super.setCornerRadius(r);
        radius = r;
        radii = null;
        dirty = true;
    }

    @Override
    public void setCornerRadii(float[] r) {
        super.setCornerRadii(r);
        radii = r;
        dirty = true;
    }

    @Override
    public void setShape(int shape) {
        super.setShape(shape);
        oval = shape == OVAL;
        dirty = true;
    }

    @Override
    public void setColor(int c) {
        super.setColor(c);
        color = c;
        role = FLAT;
        dirty = true;
    }

    /** An edge in a colour that says something (an error, the choice made); the palette's own outlines are the rim. */
    @Override
    public void setStroke(int width, int c, float dash, float gap) {
        super.setStroke(width, c, dash, gap);
        dashed = dash > 0;
        strokeWidth = c == Ui.OUTLINE || c == Ui.LINE ? 0 : width;
        strokeColor = c;
        dirty = true;
    }

    @Override
    public void setAlpha(int a) {
        super.setAlpha(a);
        alpha = a;
        invalidateSelf();
    }

    /** Clear glass throws no shadow: Android would show it through the pane. */
    @Override
    public void getOutline(Outline o) {
        super.getOutline(o);
        if (role != SHEET && role != TINT) o.setAlpha(0);
    }

    @Override
    protected void onBoundsChange(Rect r) {
        super.onBoundsChange(r);
        dirty = true;
    }

    // ---------------------------------------------------------------- drawing

    private static int a(int color, float alpha) {
        return Theme.withAlpha(color, Math.round(255 * alpha));
    }

    private void light(int top, int upper, int lower, int bottom) {
        float h = Math.max(1, box.height());
        float edge = Math.min(0.42f, 18 * density / h); // the bend is as deep on a tall pane as on a button
        fill.setShader(new LinearGradient(0, box.top, 0, box.bottom, new int[]{top, upper, lower, bottom},
                new float[]{0, edge, 1 - edge * 0.6f, 1}, Shader.TileMode.CLAMP));
    }

    private void build() {
        dirty = false;
        box.set(getBounds());
        small = Math.min(box.width(), box.height()) < 22 * density;
        float line = Math.max(1, strokeWidth > 0 ? strokeWidth : density);
        box.inset(line / 2, line / 2);
        fill.setShader(null);
        rim.setShader(null);
        rim.setStrokeWidth(line);
        fill.setColor(color);
        float edge = 0.8f; // how much light the rim catches
        switch (role) {
            case PANE:
                if (dark) light(a(ice, .16f), a(ice, .075f), a(ice, .06f), a(ice, .10f));
                else light(a(0xFFFFFFFF, .92f), a(0xFFFFFFFF, .64f), a(0xFFFFFFFF, .58f), a(0xFFFFFFFF, .78f));
                break;
            case RAISED:
                if (dark) light(a(ice, .24f), a(ice, .13f), a(ice, .11f), a(ice, .17f));
                else light(a(ink, .04f), a(ink, .07f), a(ink, .08f), a(ink, .05f));
                break;
            case WELL:
                if (dark) light(a(0xFF000814, .46f), a(0xFF000814, .34f), a(0xFF000814, .30f), a(0xFF000814, .22f));
                else light(a(ink, .12f), a(ink, .075f), a(ink, .065f), a(ink, .04f));
                edge = 0.34f;
                break;
            case TINT:
                light(Theme.blend(0xFFFFFFFF, color, dark ? .30f : .38f), Theme.blend(0xFFFFFFFF, color, .05f), color,
                        Theme.blend(0xFFFFFFFF, color, .14f));
                break;
            case SHEET: {
                int body = dark ? Theme.blend(Ui.ACCENT, card, .055f) : card;
                light(Theme.blend(ice, body, dark ? .15f : .5f), Theme.blend(ice, body, dark ? .035f : .25f), body,
                        Theme.blend(ice, body, .05f));
                break;
            }
            case DROP:
                if (dark) light(a(ice, .38f), a(ice, .19f), a(ice, .15f), a(ice, .30f));
                else light(0xFFFFFFFF, 0xFFFFFFFF, a(0xFFFFFFFF, .92f), 0xFFFFFFFF);
                edge = 1f;
                break;
            default:
                edge = (color >>> 24) == 0 ? 0 : 0.45f;
        }
        if (small && role != TINT && role != DROP && role != SHEET) edge = 0;
        if (strokeWidth > 0) {
            rim.setColor(strokeColor);
        } else if (edge > 0) {
            float reach = Math.min(box.width() + box.height(), 420 * density) / 2; // the light comes from the top left
            int cool = dark ? ice : 0xFFFFFFFF, far = dark ? ice : ink;
            rim.setShader(new LinearGradient(box.left, box.top, box.left + reach, box.top + reach,
                    new int[]{a(cool, dark ? .78f * edge : .95f), a(far, dark ? .20f * edge : .10f),
                            a(far, dark ? .13f * edge : .09f), a(dark ? WARM : ink, dark ? .46f * edge : .16f)},
                    new float[]{0, .34f, .7f, 1}, Shader.TileMode.CLAMP));
        } else rim.setColor(0);
        path.rewind();
        if (radii != null) path.addRoundRect(box, radii, Path.Direction.CW);
    }

    @Override
    public void draw(Canvas canvas) {
        if (dashed) {
            super.draw(canvas);
            return;
        }
        if (dirty) build();
        if (box.width() <= 0 || box.height() <= 0) return;
        if (role != FLAT) fill.setAlpha(alpha);
        else fill.setAlpha((color >>> 24) * alpha / 255);
        shape(canvas, fill);
        if (rim.getShader() == null && (rim.getColor() >>> 24) == 0) return;
        if (rim.getShader() != null) rim.setAlpha(alpha);
        shape(canvas, rim);
    }

    private void shape(Canvas canvas, Paint p) {
        if (oval) canvas.drawOval(box, p);
        else if (radii != null) canvas.drawPath(path, p);
        else {
            float r = Math.min(radius, Math.min(box.width(), box.height()) / 2);
            canvas.drawRoundRect(box, r, r, p);
        }
    }

    // ---------------------------------------------------------------- behind a screen

    private static Bitmap behind;
    private static String behindKey = "";

    /** Light through water, in the surface's colours: made once per look and size, then a single picture to draw. */
    static Drawable backdrop(Context c) {
        final Context app = c.getApplicationContext() == null ? c : c.getApplicationContext();
        return new Drawable() {
            private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);

            @Override
            public void draw(Canvas canvas) {
                Rect to = getBounds();
                if (to.isEmpty()) return;
                String key = Theme.key() + to.width() + "x" + to.height();
                if (behind == null || !key.equals(behindKey)) {
                    behind = paint(app, Math.max(1, to.width() / 2), Math.max(1, to.height() / 2));
                    behindKey = key;
                }
                canvas.drawBitmap(behind, null, to, p);
            }

            @Override
            public void setAlpha(int alpha) {
            }

            @Override
            public void setColorFilter(android.graphics.ColorFilter f) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.OPAQUE;
            }
        };
    }

    private static Bitmap paint(Context c, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        boolean black = (Ui.BG & 0xFFFFFF) == 0; // the surface for screens that turn black pixels off
        canvas.drawColor(Ui.BG);
        if (black) return b;
        int top = Ui.DARK ? Theme.blend(Ui.ACCENT, Ui.BG, .17f) : Theme.blend(Ui.ACCENT, Ui.BG, .30f);
        p.setShader(new LinearGradient(w * .2f, 0, w * .6f, h, new int[]{top, Theme.blend(Ui.ACCENT, Ui.BG, .08f), Ui.BG},
                new float[]{0, .45f, 1}, Shader.TileMode.CLAMP));
        canvas.drawPaint(p);
        p.setShader(null);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        Bitmap light = BitmapFactory.decodeResource(c.getResources(), R.drawable.glass_light, o);
        if (light == null) return b;
        float scale = Math.max((float) w / light.getWidth(), (float) h / light.getHeight());
        RectF to = new RectF(0, 0, light.getWidth() * scale, light.getHeight() * scale);
        to.offset((w - to.width()) / 2, 0);
        // the same light twice, a little apart: warm under cool, the way an edge of glass splits it
        to.offset(w * .012f, w * .016f);
        p.setColorFilter(new PorterDuffColorFilter(Ui.DARK ? WARM : 0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
        p.setAlpha(Ui.DARK ? 16 : 150);
        canvas.drawBitmap(light, null, to, p);
        to.offset(-w * .012f, -w * .016f);
        p.setColorFilter(new PorterDuffColorFilter(Ui.DARK ? Theme.blend(Ui.ACCENT, 0xFFFFFFFF, .7f) : 0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
        p.setAlpha(Ui.DARK ? 30 : 190); // (kept low: the quietest text still has 4.5:1 on the brightest spot)
        canvas.drawBitmap(light, null, to, p);
        return b;
    }

    /** A screen's own background: none, the backdrop is the window's. */
    static void page(View v) {
        v.setBackground(null);
    }

    /** What scrolls melts into the backdrop at its ends instead of being cut by the bars above and below. */
    static void melt(android.widget.ScrollView v) {
        v.setVerticalFadingEdgeEnabled(true);
        v.setFadingEdgeLength(Ui.dp(v.getContext(), 22));
    }

    // ---------------------------------------------------------------- answering a touch

    /** Gives a little under the finger. */
    static <T extends View> T press(T v) {
        StateListAnimator s = new StateListAnimator();
        s.addState(new int[]{android.R.attr.state_pressed}, scale(v, 0.965f, 90));
        s.addState(new int[]{}, scale(v, 1f, 220));
        v.setStateListAnimator(s);
        return v;
    }

    private static ObjectAnimator scale(View v, float to, int ms) {
        ObjectAnimator o = ObjectAnimator.ofPropertyValuesHolder(v,
                PropertyValuesHolder.ofFloat(View.SCALE_X, to), PropertyValuesHolder.ofFloat(View.SCALE_Y, to));
        o.setDuration(ms);
        return o;
    }

    /**
     * A row where a drop of glass sits on the chosen child. Moved, it runs there: the front edge goes first and the
     * back one follows, so it stretches on the way and closes up when it arrives.
     */
    static final class DropRow extends LinearLayout {
        private final Glass drop;
        private int to = -1, from = -1;
        private float t = 1;

        DropRow(Context c, float radiusDp) {
            super(c);
            setOrientation(HORIZONTAL);
            setWillNotDraw(false);
            drop = Glass.of(c, DROP, Ui.CARD2, radiusDp);
        }

        /** The chosen child; from another one (or -1: it's just there). */
        void choose(int index, int before) {
            to = index;
            from = before;
            if (before < 0 || before == index || !ValueAnimator.areAnimatorsEnabled()) {
                t = 1;
                invalidate();
                return;
            }
            ValueAnimator run = ValueAnimator.ofFloat(0, 1);
            run.setDuration(340);
            run.setInterpolator(null);
            run.addUpdateListener(v -> {
                t = (Float) v.getAnimatedValue();
                invalidate();
            });
            t = 0;
            run.start();
        }

        private static final PathInterpolator LEAD = new PathInterpolator(0.1f, 0.9f, 0.2f, 1f), TRAIL = new PathInterpolator(0.5f, 0f, 0.15f, 1f);

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            View b = getChildAt(to);
            if (b == null) return;
            View a = t >= 1 ? b : getChildAt(from);
            if (a == null) a = b;
            boolean right = b.getLeft() >= a.getLeft();
            float lead = LEAD.getInterpolation(t), trail = TRAIL.getInterpolation(t);
            float l = a.getLeft() + (b.getLeft() - a.getLeft()) * (right ? trail : lead);
            float r = a.getRight() + (b.getRight() - a.getRight()) * (right ? lead : trail);
            float thin = (r - l - b.getWidth()) * 0.05f; // stretched, it's thinner
            drop.setBounds(Math.round(l), Math.round(b.getTop() + thin), Math.round(r), Math.round(b.getBottom() - thin));
            drop.draw(canvas);
        }
    }

    /** A switch: a channel in the glass, and a drop that runs along it. */
    static final class Switch extends View {
        private final Glass track, lit, knob;
        private float at;
        private ValueAnimator run;

        Switch(Context c, boolean on) {
            super(c);
            track = Glass.of(c, WELL, Ui.BG, 16);
            lit = Glass.of(c, TINT, Ui.ACCENT, 16);
            knob = Glass.of(c, FLAT, Theme.blend(Ui.ACCENT, 0xFFFFFFFF, .10f), 12);
            at = on ? 1 : 0;
        }

        void set(boolean on) {
            if (run != null) run.cancel();
            float end = on ? 1 : 0;
            if (!ValueAnimator.areAnimatorsEnabled()) {
                at = end;
                invalidate();
                return;
            }
            run = ValueAnimator.ofFloat(at, end);
            run.setDuration(240);
            run.setInterpolator(new PathInterpolator(0.3f, 0f, 0.1f, 1f));
            run.addUpdateListener(v -> {
                at = (Float) v.getAnimatedValue();
                invalidate();
            });
            run.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight(), gap = Math.round(track.density * 3);
            track.setBounds(0, 0, w, h);
            if (at < 1) track.draw(canvas);
            if (at > 0) {
                lit.setBounds(0, 0, w, h);
                lit.setAlpha(Math.round(255 * at));
                lit.draw(canvas);
            }
            float x = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 1 - at : at;
            float stretch = (0.5f - Math.abs(at - 0.5f)) * 12 * track.density; // longer half way
            float kw = (h - 2 * gap) * 1.3f + stretch, left = gap + (w - 2 * gap - kw) * x;
            knob.setAlpha(Math.round(255 * (Ui.DARK ? 0.78f + 0.22f * at : 1)));
            knob.setBounds(Math.round(left), gap, Math.round(left + kw), h - gap);
            knob.draw(canvas);
        }
    }
}
