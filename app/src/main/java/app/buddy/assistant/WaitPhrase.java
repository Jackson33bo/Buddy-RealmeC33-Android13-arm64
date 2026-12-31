package app.buddy.assistant;

import java.text.Normalizer;
import java.util.Locale;

/**
 * What Buddy says while it works, chosen from what it is doing: before the agent's first step, from the user's order
 * (read on the phone, at once); afterwards, from the step the agent is on. Nothing here says a thing is done.
 * No Android classes (tests/WaitPhraseTests).
 */
final class WaitPhrase {
    enum Topic { MESSAGE, WRITE, CALL, ALARM, MUSIC, PHOTO, SHOP, SEARCH, ROUTE, CALENDAR, SETTINGS, OPEN, READ,
        CREATE, QUESTION, GENERIC, SCREEN, TYPING, PAGE, NOTIFICATIONS, LOCATION, FILES, APP }

    private static final String LIVE = "User (live voice): ";

    /** Words (without accents) and what they ask for. The earliest in the order wins; "open" only if nothing else does. */
    private static final Object[][] WORDS = {
            {Topic.MESSAGE, "manda mandale mandar envia enviale enviar responde respondele contesta contestale escribele "
                    + "mensaje correo email send reply text message"},
            {Topic.WRITE, "escribe escribir apunta anota write type"},
            {Topic.CALL, "llama llamale llamar llamada call dial"},
            {Topic.ALARM, "alarma alarm temporizador timer despiertame recuerdame remind"},
            {Topic.MUSIC, "musica cancion canciones reproduce video videos play music song"},
            {Topic.PHOTO, "foto fotos captura selfie photo picture screenshot"},
            {Topic.SHOP, "compra comprar comprame pide pideme carrito buy order cart"},
            {Topic.SEARCH, "busca buscar buscame encuentra investiga compara search find compare google"},
            {Topic.ROUTE, "llegar ruta navega navigate directions"},
            {Topic.CALENDAR, "calendario evento cita reunion agenda calendar event meeting"},
            {Topic.SETTINGS, "activa desactiva enciende apaga ajustes wifi bluetooth volumen brillo linterna "
                    + "settings volume brightness flashlight"},
            {Topic.READ, "lee leeme leer resume resumen read summarize summarise"},
            {Topic.CREATE, "crea creame programa genera create build"},
    };
    private static final String OPEN_WORDS = " abre abreme abrir abra open launch ";
    private static final String QUESTION_STARTS = " que como cuanto cuanta cuando donde quien cual por what how when "
            + "where who which why ";

    private WaitPhrase() {}

    static Topic ofOrder(String message) {
        if (message == null) return Topic.GENERIC;
        int live = message.lastIndexOf(LIVE);
        String plain = Normalizer.normalize(live < 0 ? message : message.substring(live + LIVE.length()),
                Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        if (plain.isEmpty()) return Topic.GENERIC;
        String[] w = plain.split(" ");
        if (QUESTION_STARTS.contains(" " + w[0] + " ")) return Topic.QUESTION;
        boolean open = false;
        for (int i = 0; i < w.length; i++) {
            if (OPEN_WORDS.contains(" " + w[i] + " ")) open = true;
            // "escribe a Ana": that is a message
            if (w[i].equals("escribe") && i + 1 < w.length && w[i + 1].equals("a")) return Topic.MESSAGE;
            for (Object[] e : WORDS) {
                if ((" " + e[1] + " ").contains(" " + w[i] + " ")) return (Topic) e[0];
            }
        }
        return open ? Topic.OPEN : Topic.GENERIC;
    }

    /** What a step is about, or null when it says nothing of its own (a tap, a scroll): the last phrase stays. */
    static Topic ofTool(String name) {
        if (name == null) return null;
        String n = name.substring(name.lastIndexOf("__") < 0 ? 0 : name.lastIndexOf("__") + 2);
        switch (n) {
            case "open_app": return Topic.APP;
            case "read_screen": case "screenshot": case "find": case "wait_for": return Topic.SCREEN;
            case "type_text": case "browser_type": return Topic.TYPING;
            case "WebSearch": return Topic.SEARCH;
            case "WebFetch": case "open_url": case "browser_open": case "browser_read": case "browser_click":
            case "browser_scroll": case "browser_screenshot": case "browser_back": case "browser_tabs": return Topic.PAGE;
            case "set_alarm": case "set_timer": return Topic.ALARM;
            case "take_photo": return Topic.PHOTO;
            case "media": return Topic.MUSIC;
            case "calendar_events": case "add_calendar_event": return Topic.CALENDAR;
            case "notifications": case "sms_list": case "call_log": return Topic.NOTIFICATIONS;
            case "reply_notification": return Topic.MESSAGE;
            case "location": return Topic.LOCATION;
            case "Bash": case "Read": case "Write": case "Edit": case "save_project": case "save_to_downloads":
                return Topic.FILES;
            default: return null;
        }
    }
}
