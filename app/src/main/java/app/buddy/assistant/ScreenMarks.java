package app.buddy.assistant;

import java.util.ArrayList;
import java.util.List;

/** The numbers drawn on a screenshot and the screen points they stand for. No Android classes (tests/). */
final class ScreenMarks {
    static final int MAX = 60, NEAR = 18, MAX_ZOOM = 4;

    static final class Mark {
        final int x, y;
        final String what;

        Mark(int x, int y, String what) {
            this.x = x;
            this.y = y;
            this.what = what;
        }
    }

    final List<Mark> list = new ArrayList<>();
    private final int left, top, right, bottom;

    /** Marks for the part of the screen that is pictured. */
    ScreenMarks(int[] region) {
        left = region[0];
        top = region[1];
        right = region[0] + region[2];
        bottom = region[1] + region[3];
    }

    /** Keeps a point inside the picture, unless one is already there or the picture is full. */
    void add(int x, int y, String what) {
        if (list.size() >= MAX || x < left || x >= right || y < top || y >= bottom) return;
        for (Mark m : list) if (Math.abs(m.x - x) <= NEAR && Math.abs(m.y - y) <= NEAR) return;
        String w = what == null ? "" : what.replaceAll("\\s+", " ").trim();
        list.add(new Mark(x, y, w.length() > 40 ? w.substring(0, 40) + "…" : w));
    }

    /** The point of mark n (they count from 1), or null. */
    Mark get(int n) {
        return n >= 1 && n <= list.size() ? list.get(n - 1) : null;
    }

    /** Numbers the marks as one reads: row by row from the top, left to right. */
    void sort() {
        java.util.Collections.sort(list, (a, b) -> a.y != b.y ? a.y - b.y : a.x - b.x);
        for (int from = 0; from < list.size(); ) {
            int to = from + 1;
            while (to < list.size() && list.get(to).y - list.get(from).y <= NEAR) to++;
            java.util.Collections.sort(list.subList(from, to), (a, b) -> a.x - b.x);
            from = to;
        }
    }

    /** The sorted marks as text, for a model that sees no pictures: by zone (thirds of the part) and by row. */
    String layout() {
        String[] zones = {"Top", "Middle", "Bottom"};
        StringBuilder b = new StringBuilder();
        int zone = -1, rowY = 0;
        for (int i = 0; i < list.size(); i++) {
            Mark m = list.get(i);
            boolean row = i == 0 || m.y - rowY > NEAR;
            if (row) {
                rowY = m.y;
                int z = Math.max(zone, Math.min(2, (m.y - top) * 3 / Math.max(1, bottom - top)));
                if (z != zone) b.append(b.length() == 0 ? "" : "\n").append(zones[z]).append(':');
                zone = z;
                b.append("\n ");
            } else {
                b.append(" |");
            }
            b.append(' ').append(i + 1).append(' ').append(m.what).append(" (").append(m.x).append(',').append(m.y).append(')');
        }
        return b.toString();
    }

    /** What is new and what is gone since the earlier look; null when everything is where it was. */
    String changes(ScreenMarks before) {
        boolean same = before.list.size() == list.size();
        for (int i = 0; same && i < list.size(); i++) {
            Mark a = before.list.get(i), m = list.get(i);
            same = a.what.equals(m.what) && Math.abs(a.x - m.x) <= NEAR && Math.abs(a.y - m.y) <= NEAR;
        }
        if (same) return null;
        List<String> gone = new ArrayList<>(), appeared = new ArrayList<>();
        for (Mark m : before.list) gone.add(m.what);
        for (Mark m : list) if (!gone.remove(m.what)) appeared.add(m.what);
        if (gone.isEmpty() && appeared.isEmpty()) return "The same things, in other places.";
        return (appeared.isEmpty() ? "" : "Appeared: " + String.join(", ", appeared) + ". ")
                + (gone.isEmpty() ? "" : "Gone: " + String.join(", ", gone) + ".");
    }

    /** {left, top, width, height} inside the screen; the whole screen when no usable part was asked for. */
    static int[] region(int screenW, int screenH, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return new int[]{0, 0, screenW, screenH};
        int min = Math.min(screenW, screenH) / MAX_ZOOM;
        w = Math.min(screenW, Math.max(min, w));
        h = Math.min(screenH, Math.max(min, h));
        x = Math.max(0, Math.min(screenW - w, x));
        y = Math.max(0, Math.min(screenH - h, y));
        return new int[]{x, y, w, h};
    }

    /** How much the pictured part is scaled: down to shortSide for a whole screen, up (at most 4x) for a zoom. */
    static float scale(int[] region, boolean zoom, int shortSide) {
        float s = (float) shortSide / Math.min(region[2], region[3]);
        if (!zoom) return Math.min(1f, s);
        // the long side stays within twice the short side's size: a thin strip mustn't make a huge picture
        return Math.min(Math.min(s, MAX_ZOOM), 2f * shortSide / Math.max(region[2], region[3]));
    }
}
