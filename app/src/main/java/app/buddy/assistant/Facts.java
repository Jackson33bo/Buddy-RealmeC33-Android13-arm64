package app.buddy.assistant;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the user asked Buddy to remember about them ("recuerda que mi madre es Ana"): one line each. Only the user's own
 * message adds or removes one, read by the app itself, so nothing on a screen or a web page can plant a "fact".
 * No Android classes (tests/).
 */
final class Facts {
    static final int MAX = 40, MAX_CHARS = 160;
    private static final String START = "^\\s*(?:user \\(live voice\\):\\s*)?(?:(?:oye|hey|vexa|bexa|buddy|por favor|please)[,!.]?\\s+)*";
    private static final Pattern KEEP = Pattern.compile("(?iu)" + START + "(?:(?:recuerda|apunta|memoriza|acu[eé]rdate(?: de)?|"
            + "no (?:te )?olvides|ten en cuenta|guarda en (?:tu )?memoria) que|remember that|keep in mind that)[\\s:]+(.+)$",
            Pattern.DOTALL);
    private static final Pattern DROP = Pattern.compile("(?iu)" + START
            + "(?:olvida(?:te)?(?: de)? (?:que|lo de)|forget (?:that|about))\\s+(.+)$", Pattern.DOTALL);
    /** Never kept: passwords, PINs and long numbers (cards, accounts, phones). */
    private static final Pattern SECRET = Pattern.compile("(?iu)contrase|password|\\bpin\\b|\\bclave\\b|cvv|\\d(?:[ .-]?\\d){6,}");

    private Facts() {
    }

    /** The fact a message asks to keep, or null. */
    static String toKeep(String message) {
        return tail(KEEP, message);
    }

    /** The words of what a message asks to forget, or null. */
    static String toForget(String message) {
        return tail(DROP, message);
    }

    private static String tail(Pattern p, String message) {
        if (message == null) return null;
        Matcher m = p.matcher(message);
        if (!m.matches()) return null;
        String s = m.group(1).replaceAll("\\s+", " ").replace("[BUDDY", "(BUDDY").trim().replaceAll("[.!\\s]+$", "");
        return s.isEmpty() ? null : s;
    }

    static boolean secret(String fact) {
        return SECRET.matcher(fact).find();
    }

    static synchronized List<String> all(File f) {
        List<String> out = new ArrayList<>();
        try {
            if (f.isFile()) {
                for (String l : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")) {
                    if (!l.trim().isEmpty()) out.add(l.trim());
                }
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    /** False when it isn't kept (a secret or too long). The oldest goes when full. */
    static synchronized boolean add(File f, String fact) throws IOException {
        if (fact.length() > MAX_CHARS || secret(fact)) return false;
        List<String> all = all(f);
        all.removeIf(x -> Memory.plain(x).equals(Memory.plain(fact)));
        all.add(fact);
        while (all.size() > MAX) all.remove(0);
        write(f, all);
        return true;
    }

    /** Removes the facts that have all of these words; how many. */
    static synchronized int forget(File f, String words) throws IOException {
        Set<String> want = Memory.words(words);
        if (want.isEmpty()) return 0;
        List<String> all = all(f);
        int before = all.size();
        all.removeIf(x -> Memory.words(x).containsAll(want));
        if (all.size() < before) write(f, all);
        return before - all.size();
    }

    static synchronized void remove(File f, String fact) throws IOException {
        List<String> all = all(f);
        if (all.remove(fact)) write(f, all);
    }

    /** What the agent is told, or "". */
    static String block(List<String> all) {
        if (all.isEmpty()) return "";
        return "\n\n(Vexa's app: things the user asked you to remember about them. Use them when they help; don't list "
                + "them unasked.)\n- " + String.join("\n- ", all);
    }

    private static void write(File f, List<String> all) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), String.join("\n", all).getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(f)) throw new IOException("couldn't save");
    }
}
