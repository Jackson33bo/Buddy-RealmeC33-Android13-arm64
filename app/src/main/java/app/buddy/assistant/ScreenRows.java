package app.buddy.assistant;

import java.util.ArrayList;
import java.util.List;

/**
 * The screen as the agents read it: a line for each element. Every line is read again by the model at every step, so what
 * says nothing new is left out: a row that can be tapped and the plain texts inside it are one line, with the row's id, and
 * a layout is a "View" whatever its class. Ids stay as they were given (a gap is an element told in another line). Only the JDK.
 */
final class ScreenRows {
    static final class Row {
        int id, depth, x, y;
        String type = "View", text = "", desc = "";
        /** " hint=…", " error=…" and the like, as they are written; "" when it has none. */
        String more = "";
        /** "click scroll", without braces. */
        String flags = "";
        /** What lies over it, or null. */
        String covered;
    }

    /** More texts than this in one row: a page that happens to be clickable, not a row. */
    static final int MOST = 5;

    private ScreenRows() {
    }

    /** The rows as they were always written, all of them: to compare. */
    static String full(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        for (Row r : rows) line(sb, r, r.type, r.text.isEmpty() ? "" : quoted(r.text), r.depth);
        return sb.toString();
    }

    /** rows: in reading order, a child after its parent and one deeper. */
    static String write(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int end = i + 1;
            while (end < rows.size() && rows.get(end).depth > r.depth) end++;
            List<String> said = end > i + 1 ? folded(r, rows.subList(i + 1, end)) : null;
            StringBuilder words = new StringBuilder(r.text.isEmpty() ? "" : quoted(r.text));
            if (said != null) {
                for (String s : said) words.append(quoted(s));
                i = end - 1;
            }
            line(sb, r, layout(r.type) ? "View" : r.type, words.toString(), r.depth);
        }
        return sb.toString();
    }

    /**
     * What the elements inside a row add to its words, or null when they need lines of their own: one of them does
     * something by itself, says more than its text, or is covered. A row that can be held (a chat's messages) stays
     * whole too: where its text stands tells who wrote it.
     */
    private static List<String> folded(Row r, List<Row> in) {
        if (!has(r.flags, "click") || has(r.flags, "longclick") || has(r.flags, "scroll") || has(r.flags, "edit") || r.covered != null) return null;
        List<String> out = new ArrayList<>();
        for (Row c : in) {
            if (!c.more.isEmpty() || c.covered != null || !(c.flags.isEmpty() || c.flags.equals("disabled") && has(r.flags, "disabled"))) return null;
            for (String s : new String[]{c.text, c.desc}) {
                if (s.isEmpty() || out.contains(s) || s.equals(r.text) || s.equals(r.desc)) continue;
                out.add(s);
            }
        }
        return out.size() > MOST ? null : out;
    }

    private static boolean has(String flags, String one) {
        return (" " + flags + " ").contains(" " + one + " ");
    }

    private static boolean layout(String type) {
        return type.endsWith("Layout") || type.equals("ViewGroup");
    }

    private static String quoted(String s) {
        return " \"" + s + '"';
    }

    private static void line(StringBuilder sb, Row r, String type, String words, int depth) {
        for (int i = 0; i < Math.min(depth, 8); i++) sb.append("  ");
        sb.append('[').append(r.id).append("] ").append(type).append(words);
        if (!r.desc.isEmpty() && !r.desc.equals(r.text)) sb.append(" desc=\"").append(r.desc).append('"');
        sb.append(r.more).append(" @").append(r.x).append(',').append(r.y);
        if (!r.flags.isEmpty()) sb.append(" {").append(r.flags).append('}');
        if (r.covered != null) sb.append(" (covered by ").append(r.covered).append(')');
        sb.append('\n');
    }
}
