package app.buddy.assistant;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The corrector for dictated text, like a keyboard's: accents, capitals, punctuation and names written as they sound
 * ("guasap"). It takes no words away and rewrites nothing: what could be right as it was heard ("esta", "como", a
 * name, a number, an hour) stays. On the phone, at once. No Android classes (tests/SpellingTests).
 */
final class Spelling {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    /** Not part of an address, a file name or a longer word. */
    private static final String FROM = "(?<![\\p{L}\\p{N}@./_-])", TO = "(?![\\p{L}\\p{N}@/_-]|\\.\\p{L})";
    private static final Pattern WORD = Pattern.compile(FROM + "\\p{L}+" + TO);
    /** Punctuation of a sentence (not the comma in 3,5 or the colon in 7:30). */
    private static final Pattern PUNCTUATED = Pattern.compile("[.,;:!?…](?:\\s|$)|[¿¡]");

    private static final Map<String, String> ACCENTS = new HashMap<>();
    /** What was heard → how it's written. */
    private static final Map<Pattern, String> NAMES = new java.util.LinkedHashMap<>(), PHRASES = new java.util.LinkedHashMap<>();

    static {
        // only words that are no word without the accent ("esta", "como", "publico", "ano" could be right: left alone)
        for (String w : ("mañana mañanas señor señora señores señoras niño niña niños niñas español española españoles "
                + "cumpleaños pequeño pequeña baño compañero compañera también después así aquí allí ahí además "
                + "quizás quizá todavía día días mediodía teléfono teléfonos música número cámara cámaras página páginas "
                + "policía cafetería batería categoría energía tecnología compañía miércoles sábado sábados café "
                + "cafés bebé bebés fácil difícil útil rápido rápida rápidos rápidas próximo próxima próximos "
                + "próximas había habían habías tenía tenían podría podrían podrías debería deberían deberías "
                + "querría estaría haría gustaría iría daría diría vendría tendría quería querían según ningún "
                + "algún jamás detrás atrás menú sofá inglés francés japonés avión camión jardín calcetín corazón "
                + "canción buzón limón melón habitación árbol árboles móvil móviles automático automática "
                + "electrónico electrónica dirección plátano lámpara máquina máximo mínimo básico matemáticas "
                + "autobús película películas aplicación razón").split(" ")) {
            ACCENTS.put(QuickOpen.unaccented(w), w);
        }
        name("(?:guasap|guatsap|guasapp|guassap|wasap|wassap|watsap|watsapp|whatsap|wasapp|whats ?app|what's app|watts app|guats ?app)", "WhatsApp");
        name("(?:you ?tube|yutub|yutube|yutuf|llutub)", "YouTube");
        name("(?:tik ?tok|tic ?toc|tictoc)", "TikTok");
        name("(?:facebook|feisbuk|feisbuc|feisbook)", "Facebook");
        name("(?:instagram|instagran)", "Instagram");
        name("telegram", "Telegram");
        name("(?:gmail|jimeil|yimeil)", "Gmail");
        name("(?:google|gugel|guguel)", "Google");
        name("(?:spotify|espotifai|espotify|spotifai)", "Spotify");
        name("(?:netflix|nesflix|neflix)", "Netflix");
        name("(?:chat ?gpt|chat ge pe te)", "ChatGPT");
        name("git ?hub", "GitHub");
        name("android", "Android");
        name("(?:realme|real me|rialmi) c ?33", "Realme C33");
        name("realme", "Realme");
        name("(?:vexa|bexa|becsa|beksa|vecsa|veksa|buddy)", "Vexa"); // (as Spanish recognizers write it)
        phrase("(vamos|vais|van|voy|vas|va) haber(?= (?:si|que|qué|cómo|quién|dónde|cuándo|cuánto)\\b)", "$1 a ver");
        phrase("haber(?= si\\b)", "a ver");
        phrase("(he|has|ha|hemos|habéis|han|había) echo(?! (?:de menos|en falta))", "$1 hecho");
    }

    private Spelling() {}

    private static void name(String heard, String written) {
        NAMES.put(Pattern.compile(FROM + heard + TO, FLAGS), written);
    }

    private static void phrase(String heard, String written) {
        PHRASES.put(Pattern.compile(FROM + heard + TO, FLAGS), written);
    }

    /**
     * text: what was heard. before: what it is written after (a sentence of its own when empty or closed). lang: the
     * voice's language tag. apps: installed apps' names (written as they are, after "abre"). close: it ends here, so
     * its last sentence gets its full stop.
     */
    static String fix(String text, String before, String lang, List<String> apps, boolean close) {
        if (text == null) return "";
        String s = text.trim();
        String l = lang == null ? "" : lang.toLowerCase(Locale.ROOT);
        boolean es = l.startsWith("es") && !english(s), en = l.startsWith("en") || (l.startsWith("es") && !es);
        if (s.isEmpty() || !es && !en) return text.trim();
        for (Map.Entry<Pattern, String> e : NAMES.entrySet()) {
            s = e.getKey().matcher(s).replaceAll(Matcher.quoteReplacement(e.getValue()));
        }
        if (es) {
            s = accents(s);
            for (Map.Entry<Pattern, String> e : PHRASES.entrySet()) s = keepCase(e.getKey().matcher(s), e.getValue());
            if (s.equalsIgnoreCase("si")) s = "sí";
        } else s = ENGLISH_I.matcher(s).replaceAll("I");
        s = app(s, apps);
        String b = before == null ? "" : before.trim();
        boolean starts = b.isEmpty() || ".!?…:\n".indexOf(b.charAt(b.length() - 1)) >= 0;
        if (!PUNCTUATED.matcher(s).find()) s = punctuate(s, es, starts, close);
        else if (close && Character.isLetterOrDigit(s.charAt(s.length() - 1)) && !address(s)) s += ".";
        return starts ? capital(s) : s;
    }

    private static final Pattern ENGLISH_I = Pattern.compile("(?<![\\p{L}\\p{N}@./_'-])i(?=\\s|$|'(?:m|ll|ve|d)\\b)");
    private static final Pattern ENGLISH_WORDS = Pattern.compile("\\b(?:the|and|is|are|you|to|my|please|with|what|turn|open)\\b", FLAGS),
            SPANISH_WORDS = Pattern.compile("\\b(?:el|la|los|las|de|que|y|en|un|una|es|por|para|con|mi|abre|pon|dile)\\b", FLAGS);

    /** English said with the voice set to Spanish. */
    private static boolean english(String s) {
        int e = 0;
        for (Matcher m = ENGLISH_WORDS.matcher(s); m.find(); ) e++;
        return e >= 2 && !SPANISH_WORDS.matcher(s).find();
    }

    private static String accents(String s) {
        Matcher m = WORD.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String w = m.group(), low = w.toLowerCase(Locale.ROOT), to = ACCENTS.get(low);
            // every Spanish word in -ción / -sión has it (never its plural)
            if (to == null && low.length() > 5 && low.matches(".*[cs]ion")) to = low.substring(0, low.length() - 2) + "ón";
            // (all capitals: an abbreviation, a brand)
            if (to != null && !(w.length() > 1 && w.equals(w.toUpperCase(Locale.ROOT)))) {
                m.appendReplacement(out, Matcher.quoteReplacement(Character.isUpperCase(w.charAt(0)) ? capital(to) : to));
            }
        }
        return m.appendTail(out).toString();
    }

    /** The change, keeping a capital first letter. */
    private static String keepCase(Matcher m, String to) {
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String put = m.groupCount() > 0 ? to.replace("$1", m.group(1)) : to;
            if (Character.isUpperCase(m.group().charAt(0))) put = capital(put);
            m.appendReplacement(out, Matcher.quoteReplacement(put));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static final Pattern OPEN = Pattern.compile("^((?:(?:vexa|bexa|buddy),? )?(?:abre|ábreme|abreme|abrir|open)(?: (?:la app|la aplicación|the app))?(?: de)? )(.+)$", FLAGS);

    /** "abre mercado libre" → "abre Mercado Libre", when it's an app on the phone. */
    private static String app(String s, List<String> apps) {
        Matcher m = apps == null ? null : OPEN.matcher(s);
        if (m == null || !m.matches()) return s;
        String said = QuickOpen.unaccented(m.group(2)).toLowerCase(Locale.ROOT);
        String best = null;
        for (String a : apps) {
            if (a == null || a.isEmpty() || best != null && a.length() <= best.length()) continue;
            String n = QuickOpen.unaccented(a).toLowerCase(Locale.ROOT);
            if (said.equals(n) || said.startsWith(n + " ")) best = a;
        }
        // (the name's own length in what was said: an accent more or less changes no length once composed)
        return best == null || best.length() > m.group(2).length() ? s : m.group(1) + best + m.group(2).substring(best.length());
    }

    private static final Pattern
            CALL = Pattern.compile("^((?:hola |oye |hey )?(?:vexa|bexa|buddy)|hola|buenos días|buenas tardes|buenas noches|hi|hello)"
                    + " (?!(?:a|al|de|del|y|en|para|to|and|is|es|está|tiene|puede|app)\\b)(.+)$", FLAGS),
            PLEASE = Pattern.compile("(\\S+ \\S+) (por favor|please)$", FLAGS),
            BUT = Pattern.compile("(\\S+ \\S+) (pero|sino que|but)(?= \\S+ \\S)", FLAGS),
            ASKS = Pattern.compile("^(?:(?:a|de|con|para|por|en|desde|hasta) )?(?:quién|quiénes|cuál|cuáles|cuándo|cuánt[oa]s?|cómo|dónde|adónde)\\b"
                    + "(?! (?:me (?:gusta|alegr|encant)|mola)).*"
                    + "|^por qué .*"
                    + "|^(?:(?:a|de|en) )?qué (?:hora|día|tiempo|es|son|significa|hay|hace|haces|hacemos|tengo|tienes|tiene|ha|has|te|le|pasa|"
                    + "pasó|quiere|quieres|puedo|puedes|podemos|dice|dices|opinas|tal|temperatura|película|quería|ponen)\\b.*"
                    + "|^(?:me |nos )?(?:puedes|podrías|podéis) \\p{L}+(?:ar|er|ir)(?:me|nos|lo|la|le|les|melo|mela)?\\b.*", FLAGS),
            ASKS_EN = Pattern.compile("^(?:(?:what|when|where|who|why|how|which)(?:'s| is| are| do| does| did| can| will| much| many| time| was)"
                    + "|(?:can|could|would|will|do|does|did|are) (?:you|we|i|they|it))\\b.*", FLAGS),
            /** After a question, something else is asked for: where the question ends isn't known. */
            MORE = Pattern.compile(" (?:y|and|then) (?:dime|dile|manda|mándale|abre|avisa|avísame|llama|pon|tell|send|open|call)\\b", FLAGS),
            /** May be a question with no word that says so ("vienes mañana"): no full stop, which would make it a statement. */
            MAYBE = Pattern.compile("^(?:ya |no |te |me |lo |la |os |nos )*(?:\\p{L}+(?:es|as|ás|áis|éis)|hay|puedo|podemos|vamos|is|are|do|does|did|have|has|can)\\b.*", FLAGS);
    /** Question words heard without their accent, only where they can't be anything else. */
    private static final Pattern[] BARE = {
            Pattern.compile("^(?:a )?(que)(?= hora\\b| día es\\b| tal\\b| tiempo hace\\b| significa\\b)", FLAGS),
            Pattern.compile("^(donde)(?= (?:está|están|estás|esta el|esta la|esta mi|estas)\\b)", FLAGS),
            Pattern.compile("^(como)(?= (?:estás|estas|te llamas|se dice|se escribe|se llama)\\b)", FLAGS),
            Pattern.compile("^(cuanto)(?= (?:cuesta|cuestan|vale|valen|falta)\\b)", FLAGS),
            Pattern.compile("^(cual)(?= (?:es|son)\\b)", FLAGS), Pattern.compile("^(quien)(?= (?:es|son|ha)\\b)", FLAGS)};
    private static final String[] ACCENTED = {"qué", "dónde", "cómo", "cuánto", "cuál", "quién"};
    private static final Pattern STAY = Pattern.compile("^((?:dónde|cómo) )(esta|estas)\\b", FLAGS);

    /** Text with no punctuation of its own (the phone's recognizer writes none). */
    private static String punctuate(String s, boolean es, boolean starts, boolean close) {
        String head = "", rest = s, tail = "";
        Matcher m = CALL.matcher(s);
        if (starts && m.matches()) {
            head = m.group(1) + ", ";
            rest = m.group(2);
        }
        boolean asks = false;
        int words = rest.split("\\s+").length;
        if (starts && words >= 2 && words <= 12 && !MORE.matcher(rest).find()) {
            String q = rest;
            if (es) {
                for (int i = 0; i < BARE.length; i++) {
                    Matcher b = BARE[i].matcher(q);
                    if (words <= 7 && b.find()) {
                        q = q.substring(0, b.start(1)) + ACCENTED[i] + q.substring(b.end(1));
                        Matcher st = STAY.matcher(q);
                        if (st.find()) q = st.group(1) + (st.group(2).length() == 4 ? "está" : "estás") + q.substring(st.end());
                        break;
                    }
                }
            }
            if ((es ? ASKS : ASKS_EN).matcher(q).matches()) {
                asks = true;
                rest = q;
            }
        }
        rest = PLEASE.matcher(rest).replaceFirst("$1, $2");
        rest = BUT.matcher(rest).replaceAll("$1, $2");
        if (asks) {
            if (es) rest = "¿" + (head.isEmpty() ? capital(rest) : rest);
            tail = "?";
        } else if (close && words >= 3 && !(starts && (es ? ASKS : ASKS_EN).matcher(rest).matches()) && !address(rest) && !(starts && MAYBE.matcher(rest).matches())
                && Character.isLetterOrDigit(rest.charAt(rest.length() - 1))) tail = ".";
        return head + rest + tail;
    }

    /** It ends in a web or e-mail address or a file name: a full stop would become part of it. */
    private static boolean address(String s) {
        String last = s.substring(s.lastIndexOf(' ') + 1);
        return last.indexOf('@') >= 0 || last.indexOf('/') >= 0 || last.indexOf('.') >= 0 || last.indexOf('_') >= 0;
    }

    /** Its first letter as a capital; an address stays as it is. */
    private static String capital(String s) {
        int i = 0;
        while (i < s.length() && "¿¡\"“(".indexOf(s.charAt(i)) >= 0) i++;
        if (i >= s.length()) return s;
        int sp = s.indexOf(' ');
        if (address(sp < 0 ? s : s.substring(0, sp)) && !s.substring(0, sp < 0 ? s.length() : sp).endsWith(".")) return s;
        return s.substring(0, i) + s.substring(i, i + 1).toUpperCase(Locale.ROOT) + s.substring(i + 1);
    }
}
