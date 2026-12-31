package app.buddy.assistant;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Learned ways: an order the model has carried out once is done again without it, by the same steps (see Tools.runPath,
 * which finds each target afresh and has every check and approval card of a step of the model's). What it may be learned
 * from, how it is kept and which order is the same one is decided here; only org.json and the JDK, so tests/ runs it.
 *
 * A path: {said, words: [the order's words, or {"blank": n}], steps, from: the app it begins in ("" when it opens its
 * own), end: the app in front at its end, learned, used, missed}.
 */
final class Paths {
    static final int KEEP = 60, MAX_STEPS = 15;
    private static final int MAX_WORDS = 20, MAX_VALUE = 8;

    /** What the order is about is another thing each time, or can't be told without what was said before it. */
    private static final Set<String> CHANGING = set("primero primer primera ultimo ultima ultimos ultimas siguiente siguientes anterior "
            + "anteriores nuevo nueva nuevos nuevas reciente recientes hoy manana ayer noche semana mes otro otra otros otras mas menos aleatorio aleatoria "
            + "cualquier cualquiera este esta esto estos estas ese esa eso esos esas aquel aquella aqui ahi alli mismo misma igual vez "
            + "repite repitelo continua sigue todos todas todo toda cada hasta si cuando mientras "
            + "first last latest newest next previous new recent today tomorrow yesterday tonight another other more less random any this that these those "
            + "here there it them same again all every each until if while when");
    /** The answer is what is on the screen: only the model can give it. */
    private static final Set<String> ASKING = set("que cual cuales cuanto cuanta cuantos cuantas donde quien quienes como porque dime lee leeme leer "
            + "cuentame explica explicame resume resumeme mira mirame comprueba revisa di averigua enterate traduce compara elige recomienda "
            + "what which who where how why tell read check summarize summarise look see find compare choose translate");
    /** Said around an order: they don't make it another one. */
    private static final Set<String> FILLER = set("vexa buddy jarvis oye hey hola ok vale por favor porfa please ahora now ya gracias thanks quiero puedes podrias me can you could "
            + "el la los las un una the a an");
    /** A value with one of these holds a second order. */
    private static final Set<String> JOINS = set("y e luego despues entonces and then");
    /** How a message starts that says the last thing done was wrong. */
    private static final Pattern WRONG = Pattern.compile("^(no|mal|asi no|eso no|deshaz|deshacer|te has equivocado|te equivocaste|esta mal|equivocad[oa]|incorrecto|"
            + "wrong|undo|not that)( .*)?$");
    /** Any "no" or "but" in the last words: whether it went well isn't sure then, and it isn't learned. */
    private static final Pattern FAILED = Pattern.compile("(?iu)\\?|\\b(no|not|pero|but|sin|without|falta|falt[oó]|error|fall[oóa]\\p{L}*|imposible|"
            + "cannot|unable|failed|\\p{L}+n['’]t)\\b");

    private Paths() {
    }

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    /** A word of an order: as it is compared, and as it was said. */
    private static final class Word {
        final String plain, said;

        Word(String plain, String said) {
            this.plain = plain;
            this.said = said;
        }
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}\\p{M}@+#.'_-]*[\\p{L}\\p{N}\\p{M}+#]");

    private static List<Word> words(String s) {
        List<Word> out = new ArrayList<>();
        Matcher m = WORD.matcher(s == null ? "" : s);
        while (m.find()) out.add(new Word(plain(m.group()), m.group()));
        return out;
    }

    private static List<Word> bare(List<Word> all) {
        List<Word> out = new ArrayList<>();
        for (Word w : all) if (!FILLER.contains(w.plain)) out.add(w);
        return out;
    }

    /** Does this message say that what was just done is wrong? */
    static boolean wrong(String said) {
        StringBuilder b = new StringBuilder();
        for (Word w : words(said)) b.append(b.length() > 0 ? " " : "").append(w.plain);
        return WRONG.matcher(b).matches();
    }

    /** Did the model's last words say that it is done, as far as they tell? */
    static boolean wentWell(String answer) {
        return answer != null && !answer.trim().isEmpty() && !FAILED.matcher(answer).find();
    }

    /** May this order be learned at all: is it the same thing every time it is said? */
    static boolean learnable(String said) {
        if (said == null || said.length() > 200 || said.contains("?") || said.contains("¿") || said.contains("\n")) return false;
        List<Word> w = bare(words(said));
        if (w.size() < 2 || w.size() > MAX_WORDS) return false;
        for (Word x : w) if (ASKING.contains(x.plain)) return false;
        String verb = w.get(0).plain; // ("ábrelo", "mándasela": what it is was said before)
        return !(verb.length() > 5 && verb.matches(".*[aeir](me|te|se)?(lo|la|los|las)"));
    }

    private static boolean changing(List<Word> w, int from, int to) {
        for (int i = from; i < to; i++) if (CHANGING.contains(w.get(i).plain)) return true;
        return false;
    }

    /**
     * The path of a run that went well, or null when it isn't one to repeat. steps: as Buddy noted them (Routines), with
     * what only matters here under "_": typed (the text), was (a switch's state before the tap), idle (nothing came of
     * it), stop (it sends, pays or deletes, or the user was asked: the model's to do each time), failed (what
     * was tried next didn't work). app: the name of the
     * app the steps open, as the user would say it.
     */
    static JSONObject learn(String said, List<JSONObject> steps, String from, String end, String app) throws JSONException {
        if (!learnable(said) || steps.isEmpty()) return null;
        List<JSONObject> s = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            JSONObject st = steps.get(i), more = st.optJSONObject("_");
            if (more != null && more.has("failed") && !madeUp(steps, i + 1, "type".equals(more.optString("failed")))) return null;
            if (more != null && more.optBoolean("stop")) return null;
            if (more != null && more.optBoolean("idle")) continue;
            JSONObject own = new JSONObject(st.toString());
            if (own.has("_")) own.getJSONObject("_").remove("failed");
            s.add(own);
        }
        again(s);
        detours(s);
        while (!s.isEmpty() && s.get(s.size() - 1).optString("action").matches("wait|scroll")) s.remove(s.size() - 1); // (it looked around)
        if (s.isEmpty() || s.size() > MAX_STEPS) return null;
        String first = s.get(0).optString("action");
        boolean opens = "open_app".equals(first) || "open_url".equals(first);
        if (!opens && (from == null || from.isEmpty())) return null;
        if (end == null || end.isEmpty()) return null;
        // the words of the order, and which of them were typed
        List<Word> w = bare(words(said));
        int[] blank = new int[w.size()]; // 0: a word; n: of the nth blank
        List<String> typed = new ArrayList<>();
        for (JSONObject st : s) {
            String action = st.optString("action");
            if ("swipe".equals(action)) return null;
            if ("find".equals(action) || "tap".equals(action) || "long_press".equals(action)) {
                if (st.optString("text").isEmpty() && st.optString("id").isEmpty()) return null; // (only a place on the screen)
            }
            if (!"type".equals(action)) continue;
            JSONObject more = st.optJSONObject("_");
            String t = more == null ? "" : more.optString("typed");
            int n = typed.indexOf(t) + 1;
            if (n == 0) {
                int at = place(w, bare(words(t)));
                if (at < 0) return null; // (the model's own words: another time they would be others)
                for (int i = at; i < at + bare(words(t)).size(); i++) {
                    if (blank[i] != 0) return null;
                    blank[i] = typed.size() + 1;
                }
                typed.add(t);
                n = typed.size();
            }
            st.put("text", "{" + n + "}");
        }
        if (typed.size() > 2) return null;
        // other words may take the place of the typed ones only when the rest says enough of what is wanted, and where
        int rest = 0;
        for (int i = 0; i < w.size(); i++) if (blank[i] == 0) {
            if (CHANGING.contains(w.get(i).plain)) return null;
            rest++;
        }
        boolean named = app != null && !app.isEmpty() && place(w, bare(words(app))) >= 0 && opens;
        boolean open = !typed.isEmpty() && rest >= 2 && named;
        JSONArray words = new JSONArray();
        for (int i = 0; i < w.size(); i++) {
            if (blank[i] == 0) words.put(w.get(i).plain);
            else if (i == 0 || blank[i - 1] != blank[i]) {
                if (i > 0 && blank[i - 1] != 0) open = false; // (two side by side: nothing tells where one ends)
                JSONObject b = new JSONObject().put("blank", blank[i]);
                if (!open) b.put("only", key(typed.get(blank[i] - 1)));
                words.put(b);
            }
        }
        for (JSONObject st : s) { // a suggestion or a result with those same words: it is the new ones' next time
            for (int i = 0; i < typed.size(); i++) if (!"type".equals(st.optString("action")) && key(st.optString("text")).equals(key(typed.get(i))))
                st.put("text", "{" + (i + 1) + "}");
            JSONObject more = st.optJSONObject("_");
            if (more != null) {
                more.remove("typed");
                if (more.length() == 0) st.remove("_");
            }
        }
        return new JSONObject().put("said", said.trim()).put("words", words).put("steps", new JSONArray(s))
                .put("from", opens ? "" : from).put("end", end).put("used", 0).put("missed", 0);
    }

    /** After something that didn't work: was it done after all, from here on (a text typed, or for the rest any step)? */
    private static boolean madeUp(List<JSONObject> steps, int from, boolean typed) {
        for (JSONObject st : steps.subList(from, steps.size())) {
            JSONObject more = st.optJSONObject("_");
            if (more != null && more.optBoolean("idle")) continue;
            if (typed ? "type".equals(st.optString("action")) : !st.optString("action").matches("wait|wait_for|find|scroll")) return true;
        }
        return false;
    }

    /** It began anew by opening its app again: what came before was for nothing, unless something was typed or switched. */
    private static void again(List<JSONObject> s) {
        for (int i = s.size() - 1; i > 0; i--) {
            if (!"open_app".equals(s.get(i).optString("action")) || !s.get(i).optString("app").equals(s.get(0).optString("app"))
                    || !s.get(i).optString("page").equals(s.get(0).optString("page")) || !s.get(i).optString("search").equals(s.get(0).optString("search"))) continue;
            for (JSONObject before : s.subList(0, i)) {
                JSONObject more = before.optJSONObject("_");
                if ("type".equals(before.optString("action")) || more != null && more.has("was")) return;
            }
            s.subList(0, i).clear();
            return;
        }
    }

    /** What was gone into and left again: both go. (Not past a switch, a text or an app.) */
    private static void detours(List<JSONObject> s) {
        for (int i = 1; i < s.size() - 1; i++) {
            JSONObject a = s.get(i - 1), b = s.get(i), more = a.optJSONObject("_");
            if ("press".equals(b.optString("action")) && "back".equals(b.optString("button")) && a.optString("action").matches("tap|long_press")
                    && (more == null || !more.has("was"))) {
                s.remove(i);
                s.remove(i - 1);
                i = Math.max(0, i - 2);
            }
        }
    }

    private static String key(String s) {
        StringBuilder b = new StringBuilder();
        for (Word w : bare(words(s))) b.append(b.length() > 0 ? " " : "").append(w.plain);
        return b.toString();
    }

    /** Where these words are among those, one after another; -1: nowhere, or more than once. */
    private static int place(List<Word> in, List<Word> what) {
        int found = -1;
        for (int i = 0; !what.isEmpty() && i + what.size() <= in.size(); i++) {
            boolean here = true;
            for (int k = 0; here && k < what.size(); k++) here = in.get(i + k).plain.equals(what.get(k).plain);
            if (!here) continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

    /** What to do for this order: {the path, its steps with this order's words typed}, or null when none is for it. */
    static Object[] match(String said, List<JSONObject> all) throws JSONException {
        if (all.isEmpty() || !learnable(said)) return null;
        List<Word> w = words(said);
        for (int i = all.size() - 1; i >= 0; i--) {
            JSONObject p = all.get(i);
            String[] values = values(p.optJSONArray("words"), w);
            if (values == null) continue;
            JSONArray steps = new JSONArray(p.getJSONArray("steps").toString());
            for (int k = 0; k < steps.length(); k++) {
                JSONObject st = steps.getJSONObject(k);
                Matcher m = Pattern.compile("^\\{([12])\\}$").matcher(st.optString("text"));
                if (m.matches()) st.put("text", values[Integer.parseInt(m.group(1))]);
            }
            return new Object[]{p, steps};
        }
        return null;
    }

    /** The values (from 1 on) of the path's blanks in these words, or null when it isn't this order. */
    private static String[] values(JSONArray path, List<Word> said) {
        if (path == null) return null;
        String[] out = new String[3];
        int[] ways = {0};
        fill(path, 0, said, 0, new String[3], out, ways);
        return ways[0] == 1 ? out : null; // (two ways to read it: the model reads it)
    }

    private static void fill(JSONArray path, int i, List<Word> w, int at, String[] now, String[] out, int[] ways) {
        while (at < w.size() && FILLER.contains(w.get(at).plain) && !(i < path.length() && path.opt(i) instanceof JSONObject)) at++;
        if (i == path.length()) {
            if (at < w.size()) return;
            if (ways[0]++ == 0) System.arraycopy(now, 0, out, 0, now.length);
            else if (!Arrays.equals(now, out)) ways[0]++;
            else ways[0]--;
            return;
        }
        Object o = path.opt(i);
        if (!(o instanceof JSONObject)) {
            if (at < w.size() && w.get(at).plain.equals(String.valueOf(o))) fill(path, i + 1, w, at + 1, now, out, ways);
            return;
        }
        int n = ((JSONObject) o).optInt("blank");
        String only = ((JSONObject) o).optString("only", null);
        StringBuilder value = new StringBuilder();
        int real = 0;
        for (int k = at; k < w.size() && k - at < MAX_VALUE + 4; k++) {
            Word x = w.get(k);
            if (only == null && (JOINS.contains(x.plain) || CHANGING.contains(x.plain))) return;
            value.append(value.length() > 0 ? " " : "").append(x.said);
            if (FILLER.contains(x.plain)) continue; // (it doesn't end in one: "por favor", or the word after it is part of it)
            if (++real > MAX_VALUE) return;
            if (only != null && !key(value.toString()).equals(only)) continue;
            String[] next = now.clone();
            next[n] = value.toString();
            fill(path, i + 1, w, k + 1, next, out, ways);
        }
    }

    /** Puts a new path in the list: it takes the place of one for the same order; the least used go when there are too many. */
    static void add(List<JSONObject> all, JSONObject p) {
        String words = String.valueOf(p.optJSONArray("words"));
        for (int i = all.size() - 1; i >= 0; i--) if (String.valueOf(all.get(i).optJSONArray("words")).equals(words)) all.remove(i);
        all.add(p);
        while (all.size() > KEEP) {
            int least = 0;
            for (int i = 1; i < all.size() - 1; i++) if (all.get(i).optInt("used") < all.get(least).optInt("used")) least = i;
            all.remove(least);
        }
    }
}
