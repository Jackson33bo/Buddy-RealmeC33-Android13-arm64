package app.buddy.assistant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The orders in what the user is still saying, one after another: "abre WhatsApp… entra en Ana… escribe ya voy". Each
 * is given as soon as it is whole: the next order has begun, or the words have stood still for a moment. What isn't one
 * of these is left for the model, whole, once the user has stopped. No Android classes (tests/LiveOrderTests).
 */
final class LiveOrder {
    enum Kind { OPEN, TAP, SCROLL, PINCH, LOCAL, TYPE, STOP, MODEL }

    /** How long the words have stood still: they're still coming, a breath, a pause, the end of what's said. */
    static final int COMING = 0, BREATH = 1, PAUSE = 2, END = 3;

    final Kind kind;
    /** The app's name, what to tap, "down"/"up", "scale degrees" for two fingers, the whole order, the text to type, the words for the model. */
    final String arg;
    /** The words up to here are dealt with. */
    final int to;

    private LiveOrder(Kind kind, String arg, int to) {
        this.kind = kind;
        this.arg = arg;
        this.to = to;
    }

    @Override
    public String toString() {
        return kind + (arg.isEmpty() ? "" : " " + arg);
    }

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    /** Where the pointer is. */
    static final Set<String> HERE = set("aqui ahi alli here there");

    private static final Set<String> OPENS = set("abre abreme abrir open launch"),
            ENTERS = set("entra entrar metete pulsa pulsame toca tocame dale selecciona elige tap press select"),
            TYPES = set("escribe escribeme teclea type"),
            /** They begin another order (or a task for the model) after one that is whole. */
            VERBS = set("abre abreme open launch entra metete pulsa pulsame toca tocame dale selecciona elige tap press select "
                    + "escribe escribeme teclea type baja sube desliza scroll vuelve cierra busca manda mandale envia enviale "
                    + "llama dile apaga enciende silencia pausa acerca aleja agranda encoge achica gira rota"),
            /** Said between orders, or before one. */
            BETWEEN = set("y luego despues ahora entonces vexa bexa becsa beksa vecsa veksa buddy eh em bueno pues mira vale ok oye venga and then now please porfa tambien"),
            COURTESY = set("por favor porfa please gracias"),
            POINTS = set("aqui ahi alli esto eso este esta ese esa here this that"),
            /** An order can't end in these: more is coming. */
            OPENENDED = set("el la los las un una mi mis tu de del al a en con y e o para por que the my to of in on and");
    private static final String MUCH = "( un poco| mucho| a bit| a lot)?(?: mas)?(?: (?:la imagen|la foto|el mapa|la pagina|la pantalla|el diseno))?";
    private static final Pattern SCROLL = Pattern.compile("(baja|sube|desliza|desplaza|scroll)(?:te|lo|la)?(?: (?:hacia|para))?"
            + "( abajo| arriba| down| up)?(?: (?:un poco|mas|mucho|la pantalla|la pagina|la lista))*"),
            STOPS = Pattern.compile("para|para ya|ya|ya esta|eso es todo|nada mas|deja de escuchar|termina|stop|that s all"),
            LARGER = Pattern.compile("(?:(?:acerca|agranda|amplia)(?:te|lo|la)?|haz zoom|zoom|zoom in|(?:haz(?:lo|la) )?(?:mas )?grande|make it bigger|bigger)" + MUCH),
            SMALLER = Pattern.compile("(?:(?:aleja|encoge|achica)(?:te|lo|la)?|zoom out|(?:haz(?:lo|la) )?(?:mas )?pequen[oa]|make it smaller|smaller)" + MUCH),
            TURNS = Pattern.compile("(?:gira|rota|turn|rotate)(?:lo|la| it)?(?: (?:a|hacia|to) (?:la |the )?| )?(derecha|izquierda|right|left)?(?: ?(\\d{1,3}) (?:grados|degrees))?" + MUCH),
            BACKS = Pattern.compile("vuelve|sal|sal de aqui|vete atras");

    /** Does an order begin with this word (as norm gives it)? */
    static boolean verb(String w) {
        return VERBS.contains(w) || OPENS.contains(w) || ENTERS.contains(w);
    }

    /** Without case, accents or punctuation, one space between words. */
    static String norm(CharSequence s) {
        return QuickOpen.unaccented(String.valueOf(s)).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}@]+", " ").trim();
    }

    /** As norm, without the "and" a voice says where the screen has "&" or a comma. */
    static String loose(CharSequence s) {
        return (" " + norm(s) + " ").replaceAll(" (?:y|e|and) ", " ").trim();
    }

    static String[] words(String said) {
        String t = said == null ? "" : said.trim();
        return t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    /**
     * The next order in the words from "from" on, or null while none is whole. still: see COMING… typing: the last
     * order typed something, a moment ago: what follows that is no order is more of the text.
     */
    static LiveOrder next(String said, int from, int still, List<String> apps, boolean typing) {
        String[] raw = words(said), w = new String[raw.length];
        for (int i = 0; i < w.length; i++) w[i] = norm(raw[i]);
        int n = w.length, i = Math.max(0, from);
        while (i < n && (w[i].isEmpty() || BETWEEN.contains(w[i]) || w[i].equals("mas") || COURTESY.contains(w[i])
                || w[i].equals("un") && i + 1 < n && w[i + 1].equals("poco") || w[i].equals("poco"))) i++;
        if (i >= n) return null;
        String verb = w[i];
        boolean known = VERBS.contains(verb) || OPENS.contains(verb) || ENTERS.contains(verb);
        if (TYPES.contains(verb) || typing && !known && !STOPS.matcher(join(w, i, n)).matches()) {
            int at = TYPES.contains(verb) ? i + 1 : Math.max(0, from);
            // (any word can be part of the text: only a pause ends it)
            return still < PAUSE || at >= n ? null : new LiveOrder(Kind.TYPE, String.join(" ", Arrays.copyOfRange(raw, at, n)), n);
        }
        int end = n;
        for (int k = i + 2; k < n && end == n; k++) if (begins(w, k)) end = k;
        // (a one-word order before another: "vuelve, abre…")
        if (end > i + 1 && i + 1 < n && VERBS.contains(w[i + 1]) && !OPENS.contains(verb) && !ENTERS.contains(verb)) end = i + 1;
        int last = end;
        while (last > i + 1 && (w[last - 1].isEmpty() || BETWEEN.contains(w[last - 1]) || COURTESY.contains(w[last - 1])
                && (last - 2 <= i || !w[last - 1].equals("favor") || w[last - 2].equals("por")))) last--;
        if (last - 1 > i && w[last - 1].equals("por") && last < n) last--;
        boolean whole = end < n || still >= BREATH;
        String all = join(w, i, last);
        LiveOrder o = null;
        if (STOPS.matcher(all).matches()) o = new LiveOrder(Kind.STOP, "", end);
        else if (LocalOrder.of(all) != null) o = new LiveOrder(Kind.LOCAL, all, end);
        else if (BACKS.matcher(all).matches()) o = new LiveOrder(Kind.LOCAL, "atras", end);
        else if (SCROLL.matcher(all).matches()) {
            java.util.regex.Matcher m = SCROLL.matcher(all);
            String dir = m.matches() && m.group(2) != null ? m.group(2).trim() : m.group(1);
            o = new LiveOrder(Kind.SCROLL, dir.equals("sube") || dir.equals("arriba") || dir.equals("up") ? "up" : "down", end);
        } else if (pinch(all) != null) {
            // ("turn" may still be told which way)
            if (still < PAUSE && end == n && TURNS.matcher(all).matches()) return null;
            o = new LiveOrder(Kind.PINCH, pinch(all), end);
        } else if (OPENS.contains(verb) || ENTERS.contains(verb)) {
            String what = target(w, i + 1, last);
            if (what.isEmpty() || !whole || end == n && OPENENDED.contains(w[last - 1])) return null;
            // ("here" is where the user has put Buddy's pointer, if they have: see Tools.tapHeard)
            if (HERE.contains(what) && ENTERS.contains(verb)) o = new LiveOrder(Kind.TAP, what, end);
            else if (!POINTS.contains(what.split(" ")[0])) {
                String app = OPENS.contains(verb) ? app(what, apps) : null;
                o = app != null ? new LiveOrder(Kind.OPEN, app, end) : new LiveOrder(Kind.TAP, what, end);
            }
        }
        if (o != null) return whole ? o : null;
        // a task for the model: all of it, as it was said
        return still < END ? null : new LiveOrder(Kind.MODEL, String.join(" ", Arrays.copyOfRange(raw, i, n)), n);
    }

    /** "scale degrees" of an order for two fingers, or null. */
    private static String pinch(String all) {
        java.util.regex.Matcher m;
        if ((m = LARGER.matcher(all)).matches()) return much(m.group(1), "1.2", "1.6", "3") + " 0";
        if ((m = SMALLER.matcher(all)).matches()) return much(m.group(1), "0.83", "0.625", "0.33") + " 0";
        if (!(m = TURNS.matcher(all)).matches()) return null;
        int d = m.group(2) != null ? Integer.parseInt(m.group(2)) : Integer.parseInt(much(m.group(3), "15", "45", "90"));
        return d == 0 ? null : "1 " + ("izquierda".equals(m.group(1)) || "left".equals(m.group(1)) ? -d : d);
    }

    private static String much(String said, String little, String usual, String lot) {
        return said == null ? usual : said.contains("poco") || said.contains("bit") ? little : lot;
    }

    /** "atrás" and "go back" have no verb of their own to tell them from the name before ("entra en Ana, atrás"). */
    private static boolean begins(String[] w, int k) {
        return VERBS.contains(w[k]) || w[k].equals("atras") && !BEFORE_BACK.contains(w[k - 1])
                || w[k].equals("go") && k + 1 < w.length && w[k + 1].equals("back");
    }

    private static final Set<String> BEFORE_BACK = set("vuelve volver ve vete ir para hacia mas de");

    private static String join(String[] w, int from, int to) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) if (!w[i].isEmpty()) b.append(b.length() > 0 ? " " : "").append(w[i]);
        return b.toString();
    }

    private static final Set<String> TO = set("en a al sobre clic click on in"), ARTICLES = set("el la los las lo the mi mis my");

    /** What is named after the verb, without "en", "a", "clic en", "la app de". */
    private static String target(String[] w, int from, int to) {
        while (from < to && TO.contains(w[from])) from++;
        String t = join(w, from, to);
        return t.replaceFirst("^(?:(?:la|the|esta|esa|this|that) )?(?:app|aplicacion)(?: de| del| esta| que se llama| llamada| called)? ", "");
    }

    private static String app(String what, List<String> apps) {
        String found = null, bare = what.replaceFirst("^(?:el|la|los|las|mi|mis|the|my) ", "");
        for (String a : apps) {
            String n = norm(a);
            if (n.equals(what)) return a;
            if (n.equals(bare) || (n + " app").equals(bare)) found = a; // ("the Settings app")
        }
        int same = found == null ? Said.same(bare, apps) : -1;
        return same >= 0 ? apps.get(same) : found;
    }

    /** The ways the thing named may be written on the screen, likeliest first ("el chat de Ana": that, then "ana"). */
    static List<String> names(String what) {
        List<String> out = new ArrayList<>();
        out.add(what);
        int sp = what.indexOf(' ');
        String t = sp > 0 && ARTICLES.contains(what.substring(0, sp)) ? what.substring(sp + 1) : what;
        if (!out.contains(t)) out.add(t);
        String u = t.replaceFirst("^(?:boton|chat|conversacion|pestana|opcion|icono|grupo|carpeta|menu|contacto|button|tab)(?: de| del| con)?(?: la| el)? ", "");
        if (!u.isEmpty() && !out.contains(u)) out.add(u);
        return out;
    }
}
