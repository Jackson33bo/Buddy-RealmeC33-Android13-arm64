package app.buddy.assistant;

import java.util.ArrayList;
import java.util.List;

/**
 * What two fingers draw on the glass at the same time: spreading, closing and turning around a point, moving side by
 * side, and curves. Only numbers, so tests/TwoHandsTests.java checks them on a computer.
 */
final class TwoHands {
    /** One finger: its points {x, y}, when it comes down and how long it takes (ms). */
    static final class Finger {
        final List<float[]> points;
        final long at, ms;

        Finger(List<float[]> points, long at, long ms) {
            this.points = points;
            this.at = at;
            this.ms = ms;
        }
    }

    /** Android's own pinches begin with the fingers this far apart (27 mm); nearer ones aren't seen as one. In dp, from the middle. */
    private static final float NEAR = 90;
    /** Room kept to the sides (the back gesture begins there), and to the top and bottom bars. */
    private static final float SIDE = 32, ENDS = 48;
    static final int MAX_ROUNDS = 6;

    private TwoHands() {
    }

    /**
     * As many pinches as it takes, one after another: scale (2: twice as large, 0.5: half) and degrees (clockwise) in
     * all. A middle too near an edge is moved in, so both fingers fit.
     */
    static List<Finger[]> pinch(float x, float y, double scale, double degrees, int width, int height, float density) {
        double s = Math.max(1 / 16.0, Math.min(16, scale)), turn = Math.max(-720, Math.min(720, degrees));
        float side = SIDE * density, ends = ENDS * density, near = NEAR * density, room = near * 1.25f;
        float cx = inside(x, side + room, width - side - room), cy = inside(y, ends + room, height - ends - room);
        double each = Math.abs(turn) > 0 ? turn / Math.ceil(Math.abs(turn) / 90) : 0, best = 0, from = 0;
        double big = near * Math.max(s, 1 / s);
        for (int a = 0; a < 180; a += 15) { // (the way across the screen with the most room for it)
            double start = Math.toRadians(100 + a), r = Double.MAX_VALUE;
            for (int k = 0; k <= 6; k++) r = Math.min(r, reach(cx, cy, start + Math.toRadians(each) * k / 6, side, ends, width, height));
            if (r > best + 1) {
                best = r;
                from = start;
            }
            if (r >= big) break;
        }
        double most = Math.max(1.05, best / near), log = Math.abs(Math.log(s));
        int rounds = Math.max(1, Math.min(MAX_ROUNDS, Math.max((int) Math.ceil(log / Math.log(most) - 1e-6), (int) Math.ceil(Math.abs(turn) / 90))));
        double part = Math.exp(Math.log(s) / rounds), angle = Math.toRadians(turn / rounds);
        part = Math.max(1 / most, Math.min(most, part)); // (more than so many can do)
        double r0 = part >= 1 ? near : near / part, r1 = r0 * part;
        if (log < 0.01) r0 = r1 = Math.min(best, near * 1.3);
        List<Finger[]> out = new ArrayList<>();
        long ms = Math.round(Math.max(350, Math.min(900, 350 + 250 * Math.abs(Math.log(part)) + 5 * Math.abs(Math.toDegrees(angle)))));
        for (int i = 0; i < rounds; i++) {
            List<float[]> one = new ArrayList<>(), two = new ArrayList<>();
            for (int k = 0; k <= 24; k++) {
                double t = k / 24.0, r = r0 + (r1 - r0) * t, a = from + angle * t;
                float dx = (float) (Math.cos(a) * r), dy = (float) (Math.sin(a) * r);
                one.add(new float[]{cx + dx, cy + dy});
                two.add(new float[]{cx - dx, cy - dy});
            }
            out.add(new Finger[]{new Finger(one, 0, ms), new Finger(two, 0, ms)});
        }
        return out;
    }

    /** What the pinches of a list come to: {scale, degrees}. */
    static double[] comesTo(List<Finger[]> rounds) {
        double s = 1, d = 0;
        for (Finger[] f : rounds) {
            float[] a = f[0].points.get(0), b = f[1].points.get(0);
            float[] c = f[0].points.get(f[0].points.size() - 1), e = f[1].points.get(f[1].points.size() - 1);
            s *= Math.hypot(c[0] - e[0], c[1] - e[1]) / Math.hypot(a[0] - b[0], a[1] - b[1]);
            double t = Math.toDegrees(Math.atan2(c[1] - e[1], c[0] - e[0]) - Math.atan2(a[1] - b[1], a[0] - b[0]));
            d += t > 180 ? t - 360 : t < -180 ? t + 360 : t;
        }
        return new double[]{s, d};
    }

    /** Both fingers side by side, moving what is under them by dx, dy (less when the screen ends before). */
    static Finger[] pan(float x, float y, float dx, float dy, int width, int height, float density) {
        float side = SIDE * density, ends = ENDS * density, half = 45 * density;
        float lo = side + half, hi = width - side - half;
        dx = Math.max(lo - hi, Math.min(hi - lo, dx));
        dy = Math.max(2 * ends - height, Math.min(height - 2 * ends, dy));
        float cx = inside(x, lo - Math.min(0, dx), hi - Math.max(0, dx)), cy = inside(y, ends - Math.min(0, dy), height - ends - Math.max(0, dy));
        Finger[] f = new Finger[2];
        for (int i = 0; i < 2; i++) {
            float ox = i == 0 ? -half : half;
            List<float[]> p = new ArrayList<>();
            p.add(new float[]{cx + ox, cy});
            p.add(new float[]{cx + ox + dx, cy + dy});
            f[i] = new Finger(p, 0, 500);
        }
        return f;
    }

    /** A soft line through all the points given (Catmull-Rom), kept on the screen. Fewer than three stay as they are. */
    static List<float[]> curve(List<float[]> p, int width, int height) {
        List<float[]> out = new ArrayList<>();
        int n = p.size();
        for (int i = 0; n > 2 && i < n - 1; i++) {
            float[] a = p.get(Math.max(0, i - 1)), b = p.get(i), c = p.get(i + 1), d = p.get(Math.min(n - 1, i + 2));
            for (int k = 0; k < 12; k++) {
                float t = k / 12f, u = t * t, v = u * t;
                float[] q = new float[2];
                for (int j = 0; j < 2; j++) q[j] = .5f * (2 * b[j] + (c[j] - a[j]) * t + (2 * a[j] - 5 * b[j] + 4 * c[j] - d[j]) * u
                        + (3 * b[j] - a[j] - 3 * c[j] + d[j]) * v);
                out.add(q);
            }
        }
        if (n > 2) out.add(p.get(n - 1));
        else out.addAll(p);
        List<float[]> kept = new ArrayList<>();
        for (float[] q : out) kept.add(new float[]{inside(q[0], 0, width - 1), inside(q[1], 0, height - 1)});
        return kept;
    }

    static float length(List<float[]> p) {
        float d = 0;
        for (int i = 1; i < p.size(); i++) d += (float) Math.hypot(p.get(i)[0] - p.get(i - 1)[0], p.get(i)[1] - p.get(i - 1)[1]);
        return d;
    }

    /** How far from the middle both fingers can go along this line. */
    private static double reach(float x, float y, double a, float side, float ends, int width, int height) {
        double c = Math.abs(Math.cos(a)), s = Math.abs(Math.sin(a));
        double h = Math.min(x - side, width - side - x), v = Math.min(y - ends, height - ends - y);
        return Math.min(c < 1e-6 ? Double.MAX_VALUE : h / c, s < 1e-6 ? Double.MAX_VALUE : v / s);
    }

    private static float inside(float v, float lo, float hi) {
        return lo > hi ? (lo + hi) / 2 : Math.max(lo, Math.min(hi, v));
    }
}
