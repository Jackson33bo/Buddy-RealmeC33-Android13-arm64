package app.buddy.assistant;

/** The decisions of the automations (see Automations), without Android: the JVM tests run them. */
final class AutoRules {
    /** Between two runs of one automation: enough to stop a flapping cable or two apps opening each other. */
    static final long GAP_MS = 60_000L, ASK_GAP_MS = 10 * 60_000L;
    /** Runs a day of an automation that asks the model (each one spends the user's quota). */
    static final int ASK_PER_DAY = 10;

    private AutoRules() {
    }

    /** The battery went down to the level (prev -1: the first reading, which only sets where it stands). */
    static boolean wentDownTo(int prev, int now, int level) {
        return prev > level && now <= level && now >= 0;
    }

    /** The battery charged up to the level. */
    static boolean wentUpTo(int prev, int now, int level) {
        return prev >= 0 && prev < level && now >= level;
    }

    /** May it run now? lastAt 0: never ran. runsToday: runs already made today. */
    static boolean allowed(boolean ask, long lastAt, long now, int runsToday) {
        long since = now - lastAt;
        // (a clock set back makes "since" negative: that doesn't block it for hours)
        if (lastAt > 0 && since >= 0 && since < (ask ? ASK_GAP_MS : GAP_MS)) return false;
        return !ask || runsToday < ASK_PER_DAY;
    }

    /** "08:00" or "8:30" as minutes after midnight, or -1. */
    static int minute(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s*(\\d{1,2}):(\\d{2})\\s*").matcher(s == null ? "" : s);
        if (!m.matches()) return -1;
        int h = Integer.parseInt(m.group(1)), min = Integer.parseInt(m.group(2));
        return h < 24 && min < 60 ? h * 60 + min : -1;
    }

    /** "mon,fri" as day bits (Sunday first, as Calendar's); empty: every day; 0: unreadable. */
    static int days(String s) {
        if (s == null || s.trim().isEmpty()) return 0x7F;
        java.util.List<String> names = java.util.Arrays.asList("sun", "mon", "tue", "wed", "thu", "fri", "sat");
        int bits = 0;
        for (String d : s.toLowerCase(java.util.Locale.ROOT).split(",")) {
            int i = names.indexOf(d.trim());
            if (i < 0) return 0;
            bits |= 1 << i;
        }
        return bits;
    }

    /**
     * Which app was opened: the notification shade, the keyboard and the like come in front without the user having
     * opened anything, so they don't count, and coming back from them isn't opening the app again.
     */
    static final class Front {
        private String current;

        /** pkg is in front now; ignored: a system surface. True when the user just got to this app. */
        boolean opened(String pkg, boolean ignored) {
            if (ignored || pkg == null || pkg.equals(current)) return false;
            boolean first = current == null; // the app already there when Buddy started looking
            current = pkg;
            return !first;
        }
    }
}
