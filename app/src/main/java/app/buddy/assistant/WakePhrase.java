package app.buddy.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The user's wake word in the keyword model's word pieces (the model's own unigram split, see wake-pieces.txt). */
final class WakePhrase {
    private WakePhrase() {
    }

    /** A wake-word string (written with "Buddy") with the user's word in it. */
    static String named(android.content.Context c, int text) {
        return c.getString(text).replace("Buddy", Prefs.wakeName(c));
    }

    /** Capitals A to Z and single spaces, accents dropped: what the English model can spell. */
    static String clean(String word) {
        return java.text.Normalizer.normalize(word, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT).replaceAll("[^A-Z ]", " ").trim().replaceAll(" +", " ");
    }

    /** Long enough not to go off at any sound. */
    static boolean usable(String word) {
        int letters = clean(word).replace(" ", "").length();
        return letters >= 3 && letters <= 20;
    }

    /** The likeliest split of the word into pieces, or null when it can't be spelled. */
    static List<String> pieces(String word, Map<String, Double> scores) {
        String s = "\u2581" + clean(word).replace(" ", "\u2581");
        double[] best = new double[s.length() + 1];
        int[] from = new int[s.length() + 1];
        java.util.Arrays.fill(best, Double.NEGATIVE_INFINITY);
        best[0] = 0;
        for (int end = 1; end <= s.length(); end++) {
            for (int start = 0; start < end; start++) {
                Double score = scores.get(s.substring(start, end));
                if (score != null && best[start] + score > best[end]) {
                    best[end] = best[start] + score;
                    from[end] = start;
                }
            }
        }
        if (best[s.length()] == Double.NEGATIVE_INFINITY) return null;
        List<String> out = new ArrayList<>();
        for (int end = s.length(); end > 0; end = from[end]) out.add(0, s.substring(from[end], end));
        return out;
    }
}
