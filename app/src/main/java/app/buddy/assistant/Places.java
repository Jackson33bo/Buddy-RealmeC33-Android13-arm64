package app.buddy.assistant;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Places one gets to in one go instead of through menus: a page of Android's Settings, an app's own search with the
 * words in it. For open_app's page and search, and for whole messages that ask for just that ("abre los ajustes de
 * bluetooth", "busca gatos en YouTube"), which need no model. Opening one changes, sends and buys nothing. No Android
 * classes (tests/PlacesTests).
 */
final class Places {
    private Places() {
    }

    /** A Settings page by its short name: Android's action for it. */
    private static final Map<String, String> PAGES = new LinkedHashMap<>();
    /** What people call it: the page's short name. */
    private static final Map<String, String> NAMES = new HashMap<>();
    /** The pages that are understood without "ajustes de" before them ("abre el bluetooth"). */
    private static final Pattern ALONE = Pattern.compile("wifi|bluetooth|battery|storage|location|hotspot|airplane");

    private static void page(String name, String action, String names) {
        PAGES.put(name, action);
        NAMES.put(name, name);
        for (String n : names.split(",")) NAMES.put(n, name);
    }

    static {
        page("wifi", "android.settings.WIFI_SETTINGS", "wi fi,red wifi,redes wifi");
        page("bluetooth", "android.settings.BLUETOOTH_SETTINGS", "bluetooh,blutu,dispositivos conectados,connected devices");
        page("network", "android.settings.WIRELESS_SETTINGS", "red,redes,red e internet,internet,conexiones,network and internet,sim,tarjeta sim");
        page("data", "android.settings.DATA_USAGE_SETTINGS", "datos,datos moviles,uso de datos,mobile data,data usage");
        page("hotspot", "android.settings.TETHER_SETTINGS", "zona wifi,punto de acceso,compartir internet,tethering");
        page("airplane", "android.settings.AIRPLANE_MODE_SETTINGS", "modo avion,airplane mode");
        page("display", "android.settings.DISPLAY_SETTINGS", "pantalla,brillo,brightness,screen,pantalla y brillo");
        page("dark", "android.settings.DARK_THEME_SETTINGS", "modo oscuro,tema oscuro,dark mode,dark theme");
        page("night_light", "android.settings.NIGHT_DISPLAY_SETTINGS", "luz nocturna,modo nocturno,night light");
        page("sound", "android.settings.SOUND_SETTINGS", "sonido,sonidos,volumen,sonido y vibracion,vibracion,tono,tono de llamada,volume,ringtone");
        page("do_not_disturb", "android.settings.ZEN_MODE_SETTINGS", "no molestar,modo no molestar,do not disturb");
        page("notifications", "android.settings.NOTIFICATION_SETTINGS", "notificaciones");
        page("battery", "android.intent.action.POWER_USAGE_SUMMARY", "bateria,uso de bateria");
        page("battery_saver", "android.settings.BATTERY_SAVER_SETTINGS", "ahorro de bateria,ahorro de energia,battery saver");
        page("storage", "android.settings.INTERNAL_STORAGE_SETTINGS", "almacenamiento,memoria,espacio");
        page("apps", "android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS", "aplicaciones,applications");
        page("location", "android.settings.LOCATION_SOURCE_SETTINGS", "ubicacion,localizacion,gps");
        page("security", "android.settings.SECURITY_SETTINGS", "seguridad");
        page("privacy", "android.settings.PRIVACY_SETTINGS", "privacidad");
        page("accessibility", "android.settings.ACCESSIBILITY_SETTINGS", "accesibilidad");
        page("language", "android.settings.LOCALE_SETTINGS", "idioma,idiomas,languages");
        page("keyboard", "android.settings.INPUT_METHOD_SETTINGS", "teclado,teclados");
        page("date", "android.settings.DATE_SETTINGS", "fecha,hora,fecha y hora,date and time,time");
        page("nfc", "android.settings.NFC_SETTINGS", "pagos sin contacto");
        page("vpn", "android.settings.VPN_SETTINGS", "vpn");
        page("cast", "android.settings.CAST_SETTINGS", "enviar pantalla,duplicar pantalla,screen cast");
        page("accounts", "android.settings.SYNC_SETTINGS", "cuentas");
        page("about", "android.settings.DEVICE_INFO_SETTINGS", "acerca del telefono,informacion del telefono,about phone,modelo");
    }

    /** The short names, for the tool's list. */
    static String[] pages() {
        return PAGES.keySet().toArray(new String[0]);
    }

    /** Android's action for a Settings page, by its short name or what people call it; null: none is known. */
    static String action(String page) {
        String name = NAMES.get(plain(page).replace('_', ' '));
        if (name == null) name = NAMES.get(plain(page));
        return name == null ? null : PAGES.get(name);
    }

    private static final Map<String, String> SEARCH = new HashMap<>();

    static {
        SEARCH.put("com.google.android.youtube", "https://www.youtube.com/results?search_query=%s");
        SEARCH.put("com.google.android.apps.youtube.music", "https://music.youtube.com/search?q=%s");
        SEARCH.put("com.spotify.music", "spotify:search:%s");
        SEARCH.put("com.google.android.apps.maps", "geo:0,0?q=%s");
        SEARCH.put("com.android.vending", "market://search?q=%s");
        SEARCH.put("com.netflix.mediaclient", "https://www.netflix.com/search?q=%s");
        SEARCH.put("com.twitter.android", "https://twitter.com/search?q=%s");
        SEARCH.put("com.pinterest", "https://www.pinterest.com/search/pins/?q=%s");
        for (String browser : new String[]{"com.android.chrome", "org.mozilla.firefox", "com.brave.browser", "com.microsoft.emmx", "com.opera.browser",
                "com.opera.mini.native", "com.sec.android.app.sbrowser", "com.heytap.browser", "com.duckduckgo.mobile.android"})
            SEARCH.put(browser, "https://www.google.com/search?q=%s");
    }

    /** The link that opens this app at its results for these words; null: none is known for it. */
    static String search(String pkg, String words) {
        String s = SEARCH.get(pkg);
        if (s == null || words == null || words.trim().isEmpty()) return null;
        try {
            // (%20 and not +, which some take for a plus; and in the web's own way for the web's own pages)
            return s.replace("%s", URLEncoder.encode(words.trim(), "UTF-8").replace("+", "%20"));
        } catch (UnsupportedEncodingException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- whole messages

    private static final String ASK = "(?:(?:oye|hey|vale|ok|por favor|please)[, ]+)?";
    private static final Pattern PAGE = Pattern.compile("(?:abre(?:me)?|abrir|ve a|vete a|entra en|llevame a|muestrame|open|go to|show me) "
            + "(?:(?:los|las|la|el|mis|the|my) )?(?:(?:ajustes|configuracion|opciones|settings)(?: (?:del|de|of|for))? (?:(?:la|el|los|las|the) )?(.+)|(.+) settings|(.+))");
    private static final Pattern FIND = Pattern.compile("(?iu)^" + ASK + "(?:b[uú]sca(?:me)?|buscar|search(?: for)?|look up)\\s+(.+)\\s+(?:en|in|on)\\s+"
            + "(?:(?:la app de|la aplicaci[oó]n de|el|la|the)\\s+)?([\\p{L}\\d][\\p{L}\\d .+'’&-]{1,40}?)[.!]?(?:[, ]+(?:por favor|please)[.!]?)?$");
    /** More is wanted than the results, or the words don't say by themselves what to look for. */
    private static final Pattern MORE = Pattern.compile("(?iu)[,;?¿\"\\n]|\\b(?:luego|despu[eé]s|then|cuando|when)\\b|\\b(?:y|e|and)\\s+(?:luego\\s+)?(?:p[oó]n|abre|dime|di|"
            + "reprod\\p{L}*|entra|elige|selec\\p{L}*|manda|env[ií]a|haz|compra|mira|ve|dale|toca|pulsa|resume|play|open|tell|send|pick|choose|buy|tap|show|get)\\p{L}*"
            + "|^(?:algo|alg[uú]n\\p{L}*|eso|esto|est[ea]s?|es[ea]s?|lo|la|lo mismo|otr[oa]s?|something|some|this|that|it|another|the same)\\b");

    /**
     * A message that asks for one of these places and nothing else: {"page", the page's action, its name as it was said}
     * or {"search", the words, the app's name as it was said}. null: it is for the agent.
     */
    static String[] order(String said) {
        if (said == null || said.length() > 160) return null;
        said = said.trim();
        for (int sp; (sp = said.indexOf(' ')) > 0 && Said.name(plain(said.substring(0, sp))); ) said = said.substring(sp + 1).trim();
        Matcher m = FIND.matcher(said);
        if (m.matches()) {
            String words = m.group(1).trim();
            return MORE.matcher(words).find() || MORE.matcher(m.group(2)).find() ? null : new String[]{"search", words, m.group(2).trim()};
        }
        String s = Said.tidy(plain(said));
        m = PAGE.matcher(s);
        if (!m.matches()) return null;
        String of = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3), name = NAMES.get(of);
        if (name == null || m.group(3) != null && !ALONE.matcher(name).matches()) return null;
        return new String[]{"page", PAGES.get(name), of};
    }

    /** Small letters, no accents, only words with one space between them. */
    static String plain(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\d_]+", " ").trim();
    }
}
