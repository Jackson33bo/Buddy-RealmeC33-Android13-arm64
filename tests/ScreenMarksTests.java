package app.buddy.assistant;

import java.util.Arrays;

public final class ScreenMarksTests {
    private static int failed;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] args) {
        int[] all = ScreenMarks.region(720, 1600, 0, 0, 0, 0);
        check(Arrays.equals(all, new int[]{0, 0, 720, 1600}), "whole screen");
        check(Arrays.equals(ScreenMarks.region(720, 1600, 700, -5, 360, 400), new int[]{360, 0, 360, 400}), "kept inside");
        check(ScreenMarks.region(720, 1600, 10, 10, 5, 5)[2] == 180, "zoom limited to 4x");
        check(ScreenMarks.scale(all, false, 720) == 1f, "whole screen not enlarged");
        check(ScreenMarks.scale(new int[]{0, 0, 360, 400}, true, 720) == 2f, "zoom enlarges");
        check(ScreenMarks.scale(new int[]{0, 0, 720, 180}, true, 720) == 2f, "thin strip bounded");
        ScreenMarks m = new ScreenMarks(new int[]{100, 100, 200, 200});
        m.add(50, 150, "out");
        m.add(150, 150, "Play\n game");
        m.add(155, 152, "same");
        m.add(250, 250, null);
        check(m.list.size() == 2 && "Play game".equals(m.get(1).what), "outside and doubles left out");
        check(m.get(0) == null && m.get(3) == null && m.get(2).x == 250, "numbers from 1");
        ScreenMarks r = new ScreenMarks(ScreenMarks.region(720, 1500, 0, 0, 0, 0));
        r.add(600, 40, "Run");
        r.add(100, 50, "File");
        r.add(300, 1400, "Output");
        r.sort();
        check(r.get(1).what.equals("File") && r.get(2).what.equals("Run"), "numbered as one reads");
        check(r.layout().equals("Top:\n  1 File (100,50) | 2 Run (600,40)\nBottom:\n  3 Output (300,1400)"), "laid out by zone and row");
        ScreenMarks s = new ScreenMarks(ScreenMarks.region(720, 1500, 0, 0, 0, 0));
        s.add(100, 50, "File");
        s.add(600, 40, "Run");
        s.add(300, 1400, "Error");
        s.sort();
        check(r.changes(r) == null, "no change");
        check("Appeared: Error. Gone: Output.".equals(s.changes(r)), "what appeared and what is gone");
        if (failed > 0) System.exit(1);
    }
}
