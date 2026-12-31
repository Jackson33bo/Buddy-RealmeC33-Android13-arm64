package app.buddy.assistant;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What an order is without the words it doesn't need: "Becsa, a ver, quiero que me abras, eh, YouTube, por favor" is
 * "abre youtube". And which app a name as it was heard means ("you tube", "guasap", "crome"). Used to understand orders
 * without a model; the message itself is never changed. Words it doesn't know stay, so "no abras YouTube" is no order to
 * open it. No Android classes (tests/QuickOpenTests).
 */
final class Said {
    private Said() {}

    /** What the user calls the assistant (Settings), as QuickOpen.plain gives it. */
    private static volatile String called = "vexa";

    static void called(String name) {
        called = QuickOpen.plain(name == null ? "" : name);
    }

    /** Vexa, as recognizers write it. */
    private static final Set<String> HEARD = set("vexa bexa becsa beksa vecsa veksa becksa wexa vexsa bexsa besa texas tecsa "
            + "devexa debexa medexa convexa convecsa buddy badi baddy");

    /** Dropped wherever they are. */
    private static final Pattern COURTESY = Pattern.compile(" (?:(?:por favor|porfavor|porfa|porfis|please|muchas gracias|gracias|thank you|thanks"
            + "|cuando puedas|si puedes|si no te importa|when you can|if you can|un momentito|un momento|de una vez|eh+|ehm+|em+|mm+|uh+|um+)(?= ))+");
    /** Dropped before the order. */
    private static final Pattern BEFORE = Pattern.compile("^(?:,|a ver si|a ver|mira|oye|oiga|hey|hola|buenas|ok|okay|vale|venga|anda|bueno|pues|entonces"
            + "|ahora|necesito|quisiera|me gustaria|te pido|intenta|(?:me )?(?:puedes|puede|podrias|podria)|(?:me )?(?:haces|haz|hazme) (?:el )?favor de"
            + "|(?:can|could|would|will) you|i (?:want|need)(?: you)? to|let s|quiero|que|me) ");
    private static final Pattern PHONE = Pattern.compile(" (?:en|on) (?:el|mi|the|my) (?:movil|telefono|celular|phone)(?= (?:, )*$)");
    private static final Pattern HOW_MUCH = Pattern.compile("^(sube|baja) (?:al? )?((?:un )?(?:poco|poquito)(?: mas)?|mucho|bastante|mas) (.+)$");

    /** "quiero que abras", "me abres", "abrirme": abre. */
    private static final Map<String, String> VERB = new HashMap<>();

    private static void verb(String order, String forms) {
        for (String f : forms.split(" ")) VERB.put(f, order);
    }

    static {
        verb("abre", "abres abras abra abrir abrirme abreme abrime abrirnos abrenos abrete habre habreme");
        verb("sube", "subes subas suba subir subirme subeme subele subirle");
        verb("baja", "bajas bajes baje bajar bajarme bajame bajale bajarle");
        verb("pon", "pones pongas ponga poner ponerme ponme");
        verb("enciende", "enciendes enciendas encienda encender encenderme enciendeme prende prendes prendas prender prendeme");
        verb("apaga", "apagas apagues apague apagar apagarme apagame");
        verb("activa", "activas actives active activar activarme activame");
        verb("desactiva", "desactivas desactives desactive desactivar desactivarme desactivame");
        verb("quita", "quitas quites quite quitar quitarme quitame");
        verb("pausa", "pausas pauses pausar pausame");
        verb("reanuda", "reanudas reanudes reanudar");
        verb("silencia", "silencias silencies silenciar silenciame");
        verb("haz", "haces hagas haga hacer hacerme hazme");
        verb("saca", "sacas saques saque sacar sacarme sacame");
    }

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    /** Is this word the assistant's name, or nearly? An order's own verb never is. */
    static boolean name(String w) {
        if (HEARD.contains(w) || w.equals(called)) return true;
        return called.length() >= 4 && w.length() >= 4 && !QuickOpen.orders(w) && !VERB.containsKey(w) && distance(w, called) <= 1;
    }

    /** The order in a message (as QuickOpen.plain gives it), without what is said around it. */
    static String tidy(String plain) {
        // (a doubt between commas parts nothing: "baja, eh, el volumen")
        String s = (" " + plain + " ").replaceAll(" , (?:eh+|ehm+|em+|mm+|uh+|um+) ,(?= )", "");
        s = COURTESY.matcher(s).replaceAll("").trim() + " ";
        for (String was = ""; !was.equals(s); ) {
            was = s;
            s = BEFORE.matcher(s).replaceFirst("");
            int sp = s.indexOf(' ');
            if (sp > 0 && sp < s.length() - 1 && name(s.substring(0, sp))) s = s.substring(sp + 1);
            // ("de Vexa", "a Vexa": how a call begins when its first sound is cut)
            else if (s.matches("(?:de|a|con) \\S+ .+") && name(s.split(" ")[1])) s = s.substring(s.indexOf(' ') + 1);
        }
        s = PHONE.matcher(s).replaceFirst("").trim();
        int sp = s.indexOf(' ');
        String first = sp < 0 ? s : s.substring(0, sp), order = VERB.get(first);
        if (order != null) s = order + (sp < 0 ? "" : s.substring(sp));
        return s;
    }

    /** "sube un poco el volumen", "súbele al volumen": how much goes last, as LocalOrder has it. */
    static String amount(String s) {
        java.util.regex.Matcher m = HOW_MUCH.matcher(s);
        String how = "";
        if (m.matches()) {
            how = m.group(2).contains("poc") || m.group(2).contains("poq") ? " un poco" : m.group(2).equals("mas") ? " mas" : " mucho";
            s = m.group(1) + " " + m.group(3);
        }
        return s.replaceFirst("^(sube|baja) al volumen", "$1 el volumen").replaceFirst(" (?:un )?(?:poquito|poco)(?: mas)?$", " un poco")
                .replaceFirst(" bastante$", " mucho") + how;
    }

    /** What people say, or a recognizer writes, for an app whose name is another. */
    private static final Map<String, String> ALIAS = new HashMap<>();

    private static void alias(String app, String said) {
        for (String s : said.split(" ")) ALIAS.put(s, app);
    }

    static {
        alias("whatsapp", "guasap wasap wassap whasap watsap whatsap guatsap guasapp wasapp wasa guasa wpp whatsup");
        alias("facebook", "feisbuk feisbuc feisbook face fb");
        alias("instagram", "insta instagran");
        alias("youtube", "yutub yutube iutub youtu yutu");
        alias("spotify", "espotify espotifai spotifai");
        alias("chrome", "crom crome cromo googlechrome");
        alias("tiktok", "tictoc tictac tiktoc");
        alias("telegram", "telegran");
        alias("maps", "googlemaps mapas");
        alias("settings", "ajustes configuracion ajuste configuraciones");
        alias("camera", "camara camaradefotos");
    }

    /** Too common to mean the one app that has them in its name. */
    private static final Set<String> GENERIC = set("chat chats grupo mensaje mensajes foto fotos video videos archivo archivos carpeta "
            + "documento enlace link pagina pestana ventana menu puerta google mobile movil android lite free gratis photo photos file files "
            + "message messages page folder door game juego juegos music musica world home casa cuenta banco");

    private static String key(String s) {
        String k = QuickOpen.plain(s).replaceAll("[^\\p{L}\\p{N}]+", "");
        String a = ALIAS.get(k);
        return a == null ? k : a;
    }

    /** The app whose name is this but for spaces and spelling: its index, -1 none, -2 more than one. */
    static int same(String said, List<String> names) {
        String k = key(said);
        int found = -1;
        for (int i = 0; i < names.size() && !k.isEmpty(); i++) if (key(names.get(i)).equals(k)) {
            if (found >= 0) return -2;
            found = i;
        }
        return found;
    }

    /** The one app this name can mean: as same, else part of its name ("Chrome", "Google Chrome"), else a letter or two off. */
    static int app(String said, List<String> names) {
        int i = same(said, names);
        if (i != -1) return Math.max(i, -1);
        String s = QuickOpen.plain(said), k = key(said);
        if (k.length() < 4 || GENERIC.contains(s)) return -1;
        int found = -1;
        for (int n = 0; n < names.size(); n++) if ((" " + QuickOpen.plain(names.get(n)) + " ").contains(" " + s + " ")) {
            if (found >= 0) return -1;
            found = n;
        }
        if (found >= 0 || k.length() < 5) return found;
        int off = k.length() >= 8 ? 2 : 1;
        for (int n = 0; n < names.size(); n++) {
            String other = key(names.get(n));
            if (other.length() < 4 || distance(k, other) > off) continue;
            if (found >= 0) return -1;
            found = n;
        }
        return found;
    }

    /** Letters to change, add or drop to make one word the other. */
    static int distance(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 2) return 3;
        int[] row = new int[b.length() + 1];
        for (int j = 0; j < row.length; j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int corner = row[0];
            row[0] = i;
            for (int j = 1; j < row.length; j++) {
                int up = row[j];
                row[j] = Math.min(Math.min(up, row[j - 1]) + 1, corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                corner = up;
            }
        }
        return row[b.length()];
    }
}
