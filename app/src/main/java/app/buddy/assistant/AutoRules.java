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
