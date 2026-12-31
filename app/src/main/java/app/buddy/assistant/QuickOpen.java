package app.buddy.assistant;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * "Abre YouTube", "open WhatsApp and…": which installed app the message starts by asking for, so Buddy can open it at
 * once, before the model has been asked. Only a sure match: the app's whole name, followed by nothing or by the rest
 * of the task. No Android classes (tests/SpeedTests).
 */
final class QuickOpen {
    private static final String LIVE = "User (live voice): ";
    private static final Set<String> LEAD = words("vexa bexa buddy oye hey hola ok vale por favor porfa puedes podrias me quiero "
            + "que please can could you");
    private static final Set<String> VERBS = words("abre abreme abrir abra abrime open launch");
    private static final Set<String> FILLER = words("la el los las mi mis una un app aplicacion de the my "
            + "esta este esa ese esto programa juego icono del que se llama llamada llamado this that application called named abre open ,");
    /** Other ways to ask for an app, when it is all that is asked ("entra en YouTube"): see only. */
    private static final Set<String> GO = words("abre open launch entra metete ve vete lanza ejecuta inicia start"),
            INTO = words("en a al dentro to into");
    /** What may follow the name: the rest of the task. */
    private static final Set<String> NEXT = words(", y e para luego despues and then to por please for porfa ahora now app application");

    /** Orders that only work the phone's own switches: nothing is written, sent, bought or deleted by them. */
    private static final Set<String> SIMPLE = words("abre abreme abrir abra abrime open launch sube subeme baja bajame "
            + "activa activame desactiva enciende apaga pausa reanuda play pause mute silencia");
    /** A word that makes it more than that, so the model gets to think as usual. */
    private static final Set<String> MORE = words("manda mandale envia enviale escribe escribele responde contesta llama "
            + "compra paga borra elimina transfiere publica send write reply call buy pay delete post transfer");
    private static final int SHORT = 10;
    /** Orders that are whole with no object ("pausa"). */
    private static final Set<String> ALONE = words("pausa reanuda play pause mute silencia");
    /** Last words after which more is surely coming ("sube el…", "activa el modo…"). */
    private static final Set<String> DANGLING = words("el la los las un una mi mis tu de del al a en con y e o para por "
            + "que modo the my to of in on off and or for with mode turn");

    private QuickOpen() {}

    private static Set<String> words(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    /** Do the words break off where more is surely coming ("dile a Ana que")? */
    static boolean dangling(String message) {
        String p = plain(message);
        return DANGLING.contains(p.substring(p.lastIndexOf(' ') + 1));
    }

    static String unaccented(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[,.;:!?¡¿]+", " , ").trim().replaceAll("\\s+", " ");
    }

    private static final Set<String> LATER = new java.util.HashSet<>(Arrays.asList(
            "cuando", "when", "whenever", "cada", "every", "siempre"));

    private static final Set<String> TAIL = words("por favor porfa please gracias thanks ahora now ya vexa bexa becsa beksa vecsa buddy vale ok app application ,");

    /** The message without its case, accents, punctuation, greeting ("Buddy, por favor…") and courtesy at the end. */
    static String bare(String message) {
        if (message == null || message.length() > 200) return null;
        String[] w = Said.tidy(plain(message)).split(" ");
        int from = 0, to = w.length;
        while (from < to && (LEAD.contains(w[from]) || w[from].equals(","))) from++;
        while (to > from && TAIL.contains(w[to - 1])) to--;
        for (int k = from; k < to; k++) if (w[k].equals(",")) return null; // more than one thing said
        return Said.amount(String.join(" ", Arrays.copyOfRange(w, from, to)));
    }

    /** Does an order begin with this word? */
    static boolean orders(String w) {
        return SIMPLE.contains(w) || GO.contains(w);
    }

    /** Whether the whole message may only ask for an app: more ways of saying it than asks. */
    static boolean asksOnly(String message) {
        return message != null && order(message, new int[1], GO) != null;
    }

    /** "abre YouTube" and nothing else: the app's index, or -1. */
    static int only(String message, List<String> names) {
        int[] end = new int[1];
        int i = match(message, names, end, GO, true);
        if (i < 0) return -1;
        String[] w = order(message, new int[1], GO);
        for (int k = end[0]; k < w.length; k++) if (!TAIL.contains(w[k])) return -1;
        return i;
    }

    /** A short order to work the phone ("sube el volumen"), which needs little thought. */
    static boolean simple(String message) {
        if (message == null) return false;
        int[] from = new int[1];
        String[] w = order(message, from, SIMPLE);
        if (w == null || w.length > SHORT + 4) return false; // (some room for "buddy, por favor")
        if (w.length - from[0] > SHORT) return false;
        for (String word : w) if (MORE.contains(word)) return false;
        return true;
    }

    /** The message's words and the index of the first one after "open", or null when it doesn't start by asking. */
    private static String[] request(String message, int[] from) {
        return message == null ? null : order(message, from, VERBS);
    }

    private static String[] order(String message, int[] from, Set<String> verbs) {
        int live = message.lastIndexOf(LIVE);
        String[] w = Said.tidy(plain(live < 0 ? message : message.substring(live + LIVE.length()))).split(" ");
        int i = 0;
        // "open Spotify when I plug in headphones" is for later: nothing opens now
        for (String word : w) if (LATER.contains(word)) return null;
        while (i < w.length && (LEAD.contains(w[i]) || w[i].equals(","))) i++;
        if (i >= w.length || !verbs.contains(w[i])) return null;
        from[0] = i + 1;
        return w;
    }

    /** Whether the message starts by asking to open something: cheap, so it is asked before the apps are listed. */
    static boolean asks(String message) {
        return request(message, new int[1]) != null;
    }

    /** The index in names of the app to open, or -1. */
    static int match(String message, List<String> names) {
        return match(message, names, new int[1], VERBS, true);
    }

    /**
     * The app to open while the user is still talking, or -1. stood: the words haven't changed for a moment. Without
     * it the name must be followed by the rest of the task ("abre YouTube y…"), and never while the name could still
     * become a longer one ("YouTube" with "YouTube Music" installed).
     */
    static int early(String partial, List<String> names, boolean stood) {
        int[] end = new int[1];
        int i = match(partial, names, end, VERBS, false);
        if (i < 0) return -1;
        String name = plain(names.get(i)) + " ";
        for (String other : names) if (plain(other).startsWith(name)) return -1;
        if (stood) return i;
        String[] w = request(partial, new int[1]);
        for (int k = end[0]; k < w.length; k++) if (!w[k].equals(",")) return i;
        return -1;
    }

    /**
     * A short order that is already whole ("sube el volumen"), so it needn't wait for a long pause. Not "abre X": the
     * app is open by then, and what to do in it often comes after a breath.
     */
    static boolean whole(String partial) {
        if (!simple(partial) || asks(partial)) return false;
        int[] from = new int[1];
        String[] w = order(partial, from, SIMPLE);
        int last = w.length - 1;
        while (last >= from[0] && (w[last].equals(",") || LEAD.contains(w[last]))) last--;
        if (last < from[0]) return ALONE.contains(w[from[0] - 1]);
        return !DANGLING.contains(w[w.length - 1]) && !DANGLING.contains(w[last]);
    }

    /**
     * end: the index of the first word after the app's name. near: a name that is nearly one app's will do ("you tube");
     * not while the user is still talking.
     */
    private static int match(String message, List<String> names, int[] end, Set<String> verbs, boolean near) {
        if (message == null) return -1;
        int[] from = new int[1];
        String[] w = order(message, from, verbs);
        if (w == null) return -1;
        boolean opens = VERBS.contains(w[from[0] - 1]);
        while (!opens && from[0] < w.length && INTO.contains(w[from[0]])) from[0]++;
        String[] plain = new String[names.size()];
        for (int k = 0; k < plain.length; k++) plain[k] = plain(names.get(k));
        for (int i = from[0]; i < w.length; i++) { // as written first ("El País"), then without "la app de"
            for (int n = Math.min(6, w.length - i); n > 0; n--) {
                if (i + n < w.length && !NEXT.contains(w[i + n])) continue;
                String name = String.join(" ", Arrays.copyOfRange(w, i, i + n));
                int found = -1;
                for (int k = 0; k < plain.length; k++) {
                    if (!plain[k].equals(name)) continue;
                    if (found >= 0) return -1; // two apps of that name: the model asks which
                    found = k;
                }
                if (found >= 0) {
                    end[0] = i + n;
                    return found;
                }
            }
            if (FILLER.contains(w[i])) continue;
            if (!near) return -1;
            int to = i + 1;
            while (to < w.length && !NEXT.contains(w[to]) && !TAIL.contains(w[to])) to++;
            if (to < w.length && w[to].equals("app") && Said.same(String.join(" ", Arrays.copyOfRange(w, i, to + 1)), names) >= 0) to++; // "whats app"
            String said = String.join(" ", Arrays.copyOfRange(w, i, to));
            end[0] = to;
            // ("ve a casa" isn't an app that has "casa" in its name)
            return opens ? Said.app(said, names) : Math.max(-1, Said.same(said, names));
        }
        return -1;
    }
}
