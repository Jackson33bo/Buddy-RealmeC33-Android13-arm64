package app.buddy.assistant;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Learned shortcuts: the steps of a task that went well, handed to the agent when the user asks the very same thing
 * again, so it does them in one do_steps call instead of working them out. Dropped when the user says it was wrong or
 * an app it uses is updated. No Android classes (tests/).
 */
final class Shortcuts {
    static final int MAX = 100;

    private Shortcuts() {
    }

    static final class Entry {
        final long at;
        final String chat, task, steps, versions;

        /** task: as normalised by key(); steps: a JSON array on one line; versions: "package@version,…". */
        Entry(long at, String chat, String task, String steps, String versions) {
            this.at = at;
            this.chat = chat;
            this.task = flat(task);
            this.steps = flat(steps);
            this.versions = flat(versions);
        }
    }

    private static String flat(String s) {
        return s == null ? "" : s.replaceAll("[\\t\\r\\n]+", " ");
    }

    /** The request, to compare: every word and number counts ("a las 7" isn't "a las 8"), greetings don't. */
    static String key(String message) {
        String s = " " + Memory.plain(message).replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " ";
        s = s.replaceFirst("^ user live voice ", " ");
        for (String polite : new String[]{"por favor", "please", "vexa", "bexa", "buddy", "oye", "hey"}) s = s.replace(" " + polite + " ", " ");
        return s.trim();
    }

    static synchronized List<Entry> all(File f) {
        List<Entry> out = new ArrayList<>();
        try {
            if (!f.isFile()) return out;
            for (String l : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")) {
                String[] p = l.split("\t", -1);
                if (p.length != 5) continue;
                try {
                    out.add(new Entry(Long.parseLong(p[0]), p[1], p[2], p[3], p[4]));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    /** Keeps the newest way of doing a task. */
    static synchronized void put(File f, Entry e) throws IOException {
        if (e.task.isEmpty()) return;
        List<Entry> all = all(f);
        all.removeIf(x -> x.task.equals(e.task));
        all.add(e);
        while (all.size() > MAX) all.remove(0);
        write(f, all);
    }

    static Entry find(List<Entry> all, String message) {
        String k = key(message);
        for (Entry e : all) if (e.task.equals(k)) return e;
        return null;
    }

    static synchronized void remove(File f, String task) throws IOException {
        List<Entry> all = all(f);
        if (all.removeIf(x -> x.task.equals(task))) write(f, all);
    }

    /** The shortcuts a chat made: its last one (the answer the user says was wrong), or all of them (chat deleted). */
    static synchronized void forgetChat(File f, String chat, boolean onlyLast) throws IOException {
        List<Entry> all = all(f);
        boolean changed = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (!all.get(i).chat.equals(chat)) continue;
            all.remove(i);
            changed = true;
            if (onlyLast) break;
        }
        if (changed) write(f, all);
    }

    private static void write(File f, List<Entry> all) throws IOException {
        StringBuilder b = new StringBuilder();
        for (Entry e : all) b.append(e.at + "\t" + e.chat + "\t" + e.task + "\t" + e.steps + "\t" + e.versions).append('\n');
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(f)) throw new IOException("couldn't save");
    }
}
