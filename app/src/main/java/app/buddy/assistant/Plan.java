package app.buddy.assistant;

import java.util.Locale;

/**
 * The branches of a plan (do_steps): a step with "if" is done only when those words are on the screen, one with
 * "unless" only when they aren't. The screen is looked at once for steps in a row about the same words: "if Skip: tap
 * Skip, tap OK; unless Skip: tap Start" is two ways, even though the first tap makes "Skip" go. No Android classes
 * (tests/PlacesTests).
 */
final class Plan {
    static final int MAX = 40;
    /** After this long no new step is begun: the model has its say, and the caller doesn't give up on the call. */
    static final long LONGEST_MS = 240_000;

    private String asked;
    private boolean there;

    /** The words this step depends on ("" when on none), after it is said what they were found to be: {@link #saw}. */
    boolean known(String words) {
        if (words.isEmpty()) asked = null; // (a step for every case: what comes after it is looked at anew)
        return words.isEmpty() || words.equals(asked);
    }

    void saw(String words, boolean on) {
        asked = words;
        there = on;
    }

    /** To be done? After known(words) or saw(words, …). */
    boolean go(boolean unless) {
        return asked == null || there != unless;
    }

    /** Has the screen's text these words, whole ("Allow" isn't in "Allowed apps")? */
    static boolean says(String text, String words) {
        String t = text.toLowerCase(Locale.ROOT), w = words.trim().toLowerCase(Locale.ROOT);
        if (w.isEmpty()) return false;
        for (int at = t.indexOf(w); at >= 0; at = t.indexOf(w, at + 1)) {
            int end = at + w.length();
            boolean before = at == 0 || !Character.isLetterOrDigit(t.charAt(at - 1)) || !Character.isLetterOrDigit(w.charAt(0));
            boolean after = end == t.length() || !Character.isLetterOrDigit(t.charAt(end)) || !Character.isLetterOrDigit(w.charAt(w.length() - 1));
            if (before && after) return true;
        }
        return false;
    }
}
