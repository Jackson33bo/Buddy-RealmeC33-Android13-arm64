package app.buddy.assistant;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Orders Buddy does itself, at once, without asking any model: "sube el volumen", "enciende la linterna", "pause". Only
 * when the whole message is one of these; anything more ("sube el volumen y…") goes to the agent as before. Nothing here
 * writes, sends, buys or deletes. No Android classes (tests/LocalOrderTests); LocalActions carries them out.
 */
final class LocalOrder {
    enum Kind { VOLUME_STEP, VOLUME_SET, PLAY, PAUSE, NEXT, PREVIOUS, TORCH, HOME, BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS,
        SCREENSHOT, TIMER }

    final Kind kind;
    /** VOLUME_STEP: percent to add; VOLUME_SET: percent; TORCH: 1 on, 0 off; TIMER: seconds. */
    final int value;

    private LocalOrder(Kind kind, int value) {
        this.kind = kind;
        this.value = value;
    }

    private static final String VOL = "(?:(?:el|the) )?(?:volumen|volume|sonido|sound)(?: (?:de la musica|del movil|del telefono))?";
    private static final String TRACK = "(?:(?:la|el|the|a) )?(?:cancion|tema|pista|song|track)";
    private static final String PLAYING = "(?: (?:(?:la|el|the) )?(?:musica|video|cancion|reproduccion|music|song))?";
    private static final String TORCH_NAME = "(?:(?:la|the) )?(?:linterna|flashlight|torch)(?: del (?:movil|telefono|celular))?";
    private static final Pattern
            UP = p("(?:sube|subeme|subir|aumenta) " + VOL + "( un poco| mucho| mas)?|turn up " + VOL + "|turn " + VOL + " up|volume up"),
            DOWN = p("(?:baja|bajame|bajar|reduce) " + VOL + "( un poco| mucho| mas)?|turn down " + VOL + "|turn " + VOL + " down|volume down"),
            SET = p("(?:sube|subeme|baja|bajame|pon|ponme|subir|bajar|poner|set|turn) " + VOL + " (?:al?|to|en) (?:el )?"
                    + "(\\d{1,3}|maximo|minimo|max|tope|mitad|la mitad) ?(?:%|por ciento|percent)?"),
            MUTE = p("(?:silencia|silenciar|mute|quita|quitar)(?: " + VOL + ")|silencia(?: la musica)?|mute"),
            PAUSE = p("(?:pausa|pausar|pause|para la musica|para el video|deten la musica|stop the music)" + PLAYING),
            PLAY = p("(?:reanuda|reanudar|resume|play|continua la musica|sigue con la musica)" + PLAYING),
            NEXT = p("(?:(?:pon|pasa a|pasa|salta a|play) )?(?:(?:la |the )?(?:siguiente|next) (?:cancion|tema|pista|song|track)"
                    + "|" + TRACK + " siguiente)|(?:pasa|salta|cambia|skip)(?: de)? " + TRACK),
            PREVIOUS = p("(?:(?:pon|vuelve a|play) )?(?:(?:la )?cancion anterior|(?:the )?previous (?:song|track))"),
            TORCH_ON = p("(?:enciende|encender|activa|activar|prende|prender|pon) " + TORCH_NAME + "|turn on " + TORCH_NAME
                    + "|turn " + TORCH_NAME + " on"),
            TORCH_OFF = p("(?:apaga|apagar|desactiva|desactivar|quita) " + TORCH_NAME + "|turn off " + TORCH_NAME
                    + "|turn " + TORCH_NAME + " off"),
            HOME = p("(?:ve|vete|ir|vuelve|volver) (?:al|a la|a) (?:pantalla de )?inicio|(?:pantalla de )?inicio|go home|go to the home screen"),
            BACK = p("(?:ve |vete |ir |vuelve |volver )?(?:para |hacia )?atras|go back"),
            RECENTS = p("(?:(?:abre|muestra|muestrame|ensename) )?(?:las )?(?:aplicaciones|apps) recientes|(?:show |open )?(?:the )?recent apps"),
            NOTIFICATIONS = p("(?:abre|muestra|muestrame|ensename|baja) (?:el panel de |las |mis )notificaciones"
                    + "|(?:show|open) (?:the |my )?notifications"),
            QUICK = p("(?:abre|muestra|muestrame) (?:los )?ajustes rapidos|(?:show|open) (?:the )?quick settings"),
            SHOT = p("(?:haz|hazme|toma|saca|hacer) (?:una )?captura(?: de(?: la)? pantalla)?|take a screenshot"),
            TIMER = p("(?:pon|ponme|inicia|crea|programa|set|start) (?:un |a )?(?:temporizador|timer) (?:de|para|for|of) "
                    + "(\\d{1,4}|un|una|one|a) (segundos?|minutos?|horas?|seconds?|minutes?|hours?)");

    private static Pattern p(String s) {
        return Pattern.compile(s);
    }

    /** The order this message is, whole, or null. */
    static LocalOrder of(String message) {
        String s = QuickOpen.bare(message);
        if (s == null || s.isEmpty() || s.length() > 80) return null;
        Matcher m = UP.matcher(s);
        if (m.matches()) return new LocalOrder(Kind.VOLUME_STEP, step(m.group(1)));
        m = DOWN.matcher(s);
        if (m.matches()) return new LocalOrder(Kind.VOLUME_STEP, -step(m.group(1)));
        m = SET.matcher(s);
        if (m.matches()) {
            String v = m.group(1);
            int n = v.startsWith("max") || v.equals("tope") ? 100 : v.equals("minimo") ? 0 : v.endsWith("mitad") ? 50 : Integer.parseInt(v);
            return n > 100 ? null : new LocalOrder(Kind.VOLUME_SET, n);
        }
        if (MUTE.matcher(s).matches()) return new LocalOrder(Kind.VOLUME_SET, 0);
        m = TIMER.matcher(s);
        if (m.matches()) {
            int n = Character.isDigit(m.group(1).charAt(0)) ? Integer.parseInt(m.group(1)) : 1;
            char u = m.group(2).charAt(0);
            long seconds = (long) n * (u == 's' ? 1 : u == 'm' ? 60 : 3600);
            return seconds < 1 || seconds > 86400 ? null : new LocalOrder(Kind.TIMER, (int) seconds);
        }
        if (TORCH_ON.matcher(s).matches()) return new LocalOrder(Kind.TORCH, 1);
        if (TORCH_OFF.matcher(s).matches()) return new LocalOrder(Kind.TORCH, 0);
        Pattern[] ps = {PAUSE, PLAY, NEXT, PREVIOUS, HOME, BACK, RECENTS, NOTIFICATIONS, QUICK, SHOT};
        Kind[] ks = {Kind.PAUSE, Kind.PLAY, Kind.NEXT, Kind.PREVIOUS, Kind.HOME, Kind.BACK, Kind.RECENTS, Kind.NOTIFICATIONS,
                Kind.QUICK_SETTINGS, Kind.SCREENSHOT};
        for (int i = 0; i < ps.length; i++) if (ps[i].matcher(s).matches()) return new LocalOrder(ks[i], 0);
        return null;
    }

    private static int step(String how) {
        return how == null ? 15 : how.contains("poco") ? 7 : how.contains("mucho") ? 40 : 15;
    }

    @Override
    public String toString() {
        return kind + " " + value;
    }
}
