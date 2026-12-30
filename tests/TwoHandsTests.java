package app.buddy.assistant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class TwoHandsTests {
    private static int failed;

    private static void check(boolean ok, String what) {
        if (!ok || what.length() > 0) System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] args) {
        for (int[] s : new int[][]{{720, 1600}, {1600, 720}, {1920, 1080}}) {
            float d = s[0] == 1920 ? 1 : 2;
            for (double[] w : new double[][]{{2, 0}, {.5, 0}, {1.4, 0}, {4, 0}, {.25, 0}, {1, 90}, {1, -30}, {1, 180}, {1.5, 45}}) {
                for (float[] at : new float[][]{{.5f, .5f}, {.05f, .05f}, {.95f, .6f}}) {
                    List<TwoHands.Finger[]> r = TwoHands.pinch(at[0] * s[0], at[1] * s[1], w[0], w[1], s[0], s[1], d);
                    double[] got = TwoHands.comesTo(r);
                    boolean in = true, apart = true;
                    for (TwoHands.Finger[] f : r) {
                        for (TwoHands.Finger g : f) for (float[] p : g.points) in &= p[0] >= 31 * d && p[0] <= s[0] - 31 * d && p[1] >= 47 * d && p[1] <= s[1] - 47 * d;
                        float[] a = f[0].points.get(0), b = f[1].points.get(0);
                        apart &= Math.hypot(a[0] - b[0], a[1] - b[1]) >= 179 * d;
                    }
                    String what = s[0] + "x" + s[1] + " " + Arrays.toString(w) + " at " + Arrays.toString(at) + ": " + r.size() + " times, " + Arrays.toString(got);
                    boolean ok = in && apart && Math.abs(got[0] / w[0] - 1) < .02 && Math.abs(got[1] - w[1]) < 1;
                    check(ok, ok ? "" : what + (in ? "" : " off the screen") + (apart ? "" : " too near"));
                }
            }
        }
        TwoHands.Finger[] p = TwoHands.pan(360, 800, 0, -400, 720, 1600, 2);
        check(p[0].points.get(1)[1] - p[0].points.get(0)[1] == -400 && p[1].points.get(0)[0] > p[0].points.get(0)[0], "two fingers side by side");
        List<float[]> c = new ArrayList<>(Arrays.asList(new float[]{100, 500}, new float[]{300, 300}, new float[]{500, 500}));
        List<float[]> soft = TwoHands.curve(c, 720, 1600);
        boolean through = false;
        for (float[] q : soft) through |= q[0] == 300 && q[1] == 300;
        check(through && soft.size() > 20 && TwoHands.length(soft) > TwoHands.length(c), "a curve through its points");
        check(TwoHands.curve(c.subList(0, 1), 720, 1600).size() == 1, "a finger that only stays");
        System.out.println("two hands failures: " + failed);
        if (failed > 0) System.exit(1);
    }
}
