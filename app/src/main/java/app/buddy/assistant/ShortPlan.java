package app.buddy.assistant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A plan as a model writes it in few words, one step a line ("tap Alarma"), read into the steps do_steps takes. What a
 * model writes is the slow and dear part of a run, and as JSON a step is mostly quotes and names. A line that can't be
 * read stops the whole plan before anything is done. No Android classes (tests/ShortPlanTests).
 */
final class ShortPlan {
    /** Between the two words of a step: the app and what to look for in it, the field and its text. */
    private static final String IN = " > ";

    /** How it is written, for the model. */
    static final String HOW = "One step a line, no quotes: open App | open App > words to search in it | settings wifi | url https://… | tap Words | "
            + "hold Words | fill Field > text | type text | submit text (type and press enter) | scroll down | find Words | wait Words | back. "
            + "Start a line with ? if its target may not be there, or with \"if Words: \" or \"unless Words: \". "
            + "Example:\nopen Reloj\n?tap Ahora no\ntap Alarma\nfill Etiqueta > Gimnasio\ntap Guardar";

    private ShortPlan() {
    }

    /** The steps of a plan. IllegalArgumentException, saying which line, when one can't be read. */
    static List<Map<String, Object>> read(String plan) {
        List<Map<String, Object>> out = new ArrayList<>();
        int n = 0;
        for (String raw : plan.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            n++;
            Map<String, Object> st = new LinkedHashMap<>();
            try {
                step(line, st);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("line " + n + " of the plan (\"" + (line.length() > 60 ? line.substring(0, 60) + "…" : line)
                        + "\"): " + e.getMessage());
            }
            out.add(st);
        }
        if (out.isEmpty()) throw new IllegalArgumentException("the plan is empty");
        return out;
    }

    private static void step(String line, Map<String, Object> st) {
        String low = line.toLowerCase(Locale.ROOT);
        for (String when : new String[]{"if", "unless"}) {
            if (!low.startsWith(when + " ")) continue;
            int at = line.indexOf(": ");
            String words = at < 0 ? "" : bare(line.substring(when.length() + 1, at));
            if (words.isEmpty()) throw new IllegalArgumentException("write it as \"" + when + " words: tap words\"");
            st.put(when, words);
            line = line.substring(at + 2).trim();
            break;
        }
        if (line.startsWith("?")) {
            st.put("optional", true);
            line = line.substring(1).trim();
        }
        int sp = line.indexOf(' ');
        String verb = (sp < 0 ? line : line.substring(0, sp)).toLowerCase(Locale.ROOT), rest = sp < 0 ? "" : line.substring(sp + 1).trim();
        switch (verb) {
            case "open":
            case "open_app": {
                if (rest.endsWith(" >")) throw new IllegalArgumentException("what to look for is missing");
                int at = rest.indexOf(IN);
                st.put("action", "open_app");
                st.put("app", need(bare(at < 0 ? rest : rest.substring(0, at)), "the app's name"));
                if (at >= 0) st.put("search", need(bare(rest.substring(at + IN.length())), "what to look for"));
                break;
            }
            case "settings":
                st.put("action", "open_app");
                st.put("page", need(rest, "the page of Settings"));
                break;
            case "url":
            case "open_url":
                st.put("action", "open_url");
                st.put("url", need(rest, "the link"));
                break;
            case "tap":
            case "hold":
            case "long_press":
                st.put("action", "tap".equals(verb) ? "tap" : "long_press");
                st.put("text", need(bare(rest), "the words on it"));
                break;
            case "type": // (as it is: quotes and ">" are part of what is typed)
            case "submit":
                st.put("action", "type");
                st.put("text", need(rest, "the text"));
                if ("submit".equals(verb)) st.put("submit", true);
                break;
            case "fill": {
                int at = rest.indexOf(IN);
                if (at < 0) throw new IllegalArgumentException("write it as \"fill field > text\"");
                st.put("action", "type");
                st.put("target", need(bare(rest.substring(0, at)), "the field"));
                st.put("text", need(rest.substring(at + IN.length()).trim(), "the text"));
                break;
            }
            case "scroll":
                st.put("action", "scroll");
                st.put("direction", oneOf(rest.isEmpty() ? "down" : rest, "up", "down", "left", "right"));
                break;
            case "back":
            case "home":
            case "recents":
                if (!rest.isEmpty()) throw new IllegalArgumentException("nothing goes after " + verb);
                st.put("action", "press");
                st.put("button", verb);
                break;
            case "press":
                st.put("action", "press");
                st.put("button", oneOf(rest, "back", "home", "recents", "notifications", "quick_settings"));
                break;
            case "find":
                st.put("action", "find");
                st.put("text", need(bare(rest), "the words to scroll to"));
                break;
            case "wait":
            case "wait_for":
                st.put("action", "wait_for");
                st.put("text", need(bare(rest), "the words to wait for"));
                break;
            default:
                throw new IllegalArgumentException("a line starts with open, settings, url, tap, hold, type, submit, fill, scroll, back, home, "
                        + "press, find or wait; for anything else use steps");
        }
    }

    /** A step as its line, or null when it has no short form. */
    static String line(Map<String, Object> st) {
        String action = String.valueOf(st.get("action")), text = word(st, "text"), line;
        switch (action) {
            case "open_app": line = st.containsKey("page") ? "settings " + word(st, "page")
                    : "open " + word(st, "app") + (st.containsKey("search") ? IN + word(st, "search") : ""); break;
            case "open_url": line = "url " + word(st, "url"); break;
            case "tap": line = "tap " + text; break;
            case "long_press": line = "hold " + text; break;
            case "type": line = st.containsKey("target") ? "fill " + word(st, "target") + IN + text
                    : (Boolean.TRUE.equals(st.get("submit")) ? "submit " : "type ") + text; break;
            case "scroll": line = "scroll " + word(st, "direction"); break;
            case "press": line = "press " + word(st, "button"); break;
            case "find": line = "find " + text; break;
            case "wait_for": line = "wait " + text; break;
            default: return null;
        }
        if (Boolean.TRUE.equals(st.get("optional"))) line = "?" + line;
        if (st.containsKey("if")) line = "if " + word(st, "if") + ": " + line;
        if (st.containsKey("unless")) line = "unless " + word(st, "unless") + ": " + line;
        try { // (only when it says the same: a name can have a ">" in it, a step an argument of its own)
            List<Map<String, Object>> back = read(line);
            return back.size() == 1 && back.get(0).equals(st) ? line : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String word(Map<String, Object> st, String key) {
        Object v = st.get(key);
        return v == null ? "" : v.toString();
    }

    private static String need(String s, String what) {
        if (s.isEmpty()) throw new IllegalArgumentException(what + " is missing");
        return s;
    }

    private static String oneOf(String s, String... all) {
        for (String a : all) if (a.equalsIgnoreCase(s)) return a;
        throw new IllegalArgumentException("one of " + String.join(", ", all));
    }

    /** Words named in quotes, without them. */
    private static String bare(String s) {
        s = s.trim();
        return s.length() > 2 && (s.startsWith("\"") && s.endsWith("\"") || s.startsWith("«") && s.endsWith("»"))
                && s.indexOf(s.charAt(s.length() - 1), 1) == s.length() - 1 ? s.substring(1, s.length() - 1).trim() : s;
    }
}
