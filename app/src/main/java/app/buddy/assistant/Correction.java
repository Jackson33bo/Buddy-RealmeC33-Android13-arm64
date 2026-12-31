package app.buddy.assistant;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the user says while Buddy works: "no, no te metas ahí, métete en Ana". Is it meant for Buddy, does it stop the
 * task, and is there an order in it that Buddy can do at once? No Android classes (tests/PlacesTests).
 */
final class Correction {
    private Correction() {
    }

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(",")));
    }

    /** Talk near the phone (the television, someone else) isn't for Buddy: it has to begin like this, or with an order. */
    private static final Set<String> STARTS = set("no,nono,para,parate,espera,esperate,alto,quieto,basta,detente,stop,wait,cancela,dejalo,deja,"
            + "mejor,don t,dont,not,instead,corrige,cambia,ve,vete,ponlo,quita,quitalo,borra,borralo,sal,salte"),
            LEAD = set("oye,vale,ok,ay,eh,hey,vexa,bexa,buddy,jarvis,pero,que,uy");
    private static final Pattern STOPS = Pattern.compile("(?:no )*(?:para|parate|para ya|stop|cancela|cancelalo|cancela eso|dejalo|dejalo ya|detente|basta|basta ya|quieto)"
            + "(?: (?:ya|vexa|buddy|jarvis|por favor|please))*"),
            WAITS = Pattern.compile("(?:no )*(?:espera|esperate|alto|wait|un momento)(?: (?:un momento|un poco|un segundo|vexa|buddy|jarvis|por favor))*");

    private static String[] norms(String said) {
        String[] w = LiveOrder.words(said);
        for (int i = 0; i < w.length; i++) w[i] = LiveOrder.norm(w[i]);
        return w;
    }

    private static int first(String[] w, String name) {
        int i = 0;
        while (i < w.length && (w[i].isEmpty() || LEAD.contains(w[i]) || w[i].equals(LiveOrder.norm(name)))) i++;
        return i;
    }

    /** Is this (so far) said to Buddy? name: what the user calls it. */
    static boolean begins(String said, String name) {
        String[] w = norms(said);
        int i = first(w, name);
        if (i >= w.length) return false;
        boolean called = false;
        for (int k = 0; k < i; k++) called |= !name.isEmpty() && w[k].equals(LiveOrder.norm(name)) || w[k].equals("vexa") || w[k].equals("bexa") || w[k].equals("buddy") || w[k].equals("jarvis");
        return called || STARTS.contains(w[i]) || LiveOrder.verb(w[i]);
    }

    private static String bare(String said, String name) {
        String[] w = norms(said);
        return String.join(" ", Arrays.copyOfRange(w, first(w, name), w.length)).replaceAll("\\s+", " ").trim();
    }

    /** "para", "no, para ya": the task ends. */
    static boolean stops(String said, String name) {
        return STOPS.matcher(bare(said, name)).matches();
    }

    /** "espera": the rest is still to come. */
    static boolean waits(String said, String name) {
        return WAITS.matcher(bare(said, name)).matches() || bare(said, name).matches("(?:no ?)+");
    }

    /**
     * The one order in it, when Buddy can do it itself: what comes after the "no", if that is all there is. null: the
     * agent has to understand it.
     */
    static LiveOrder order(String said, String name, List<String> apps) {
        String[] raw = LiveOrder.words(said), w = norms(said);
        int k = first(w, name);
        while (k < w.length && (!LiveOrder.verb(w[k]) || k > 0 && w[k - 1].matches("don t|dont|not|never|te|lo|la"))) k++;
        if (k >= w.length) return null;
        // ("no, eso no era lo que quería, busca…": more than a no before it is for the agent, unless it is about where not to go)
        String before = String.join(" ", Arrays.copyOfRange(w, 0, k));
        if (k - first(w, name) > 9) return null;
        String rest = String.join(" ", Arrays.copyOfRange(raw, k, raw.length));
        LiveOrder o = LiveOrder.next(rest, 0, LiveOrder.END, apps, false);
        if (o == null || o.to < raw.length - k || o.kind == LiveOrder.Kind.MODEL || o.kind == LiveOrder.Kind.STOP) return null;
        // (a condition or a reason changes what the order means)
        return before.matches(".*\\b(?:si|cuando|if|when|despues|luego|antes)\\b.*") ? null : o;
    }
}
