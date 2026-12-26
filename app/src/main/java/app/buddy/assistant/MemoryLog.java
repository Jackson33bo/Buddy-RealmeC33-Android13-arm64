package app.buddy.assistant;

import android.content.Context;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Feeds Memory from the chats (the user's own runs only: not incognito, notification rules or sub-agents) and hands a
 * run what is remembered about a task like it. Reading and writing happen off the main thread.
 */
final class MemoryLog {
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    /** By chat: what its run in progress is told with its first phone tool, and what that run was asked. */
    private static final Map<String, String> tell = new ConcurrentHashMap<>(), task = new ConcurrentHashMap<>();

    private MemoryLog() {}

    static File file(Context c) {
        return new File(c.getFilesDir(), "memory.txt");
    }

    static boolean on(Context c) {
        return c.getSharedPreferences("buddy", Context.MODE_PRIVATE).getBoolean("memory_on", true);
    }

    static void setOn(Context c, boolean on) {
        c.getSharedPreferences("buddy", Context.MODE_PRIVATE).edit().putBoolean("memory_on", on).apply();
    }

    static void clear(Context c) {
        tell.clear();
        io.execute(() -> file(c).delete());
    }

    private static boolean keeps(Context c, Sessions.Session s) {
        return on(c) && !s.incognito && s.parent.isEmpty() && !Triggers.ruleRun(s.id);
    }

    /** A run starts (main thread). */
    static void runStarted(Context c, Sessions.Session s) {
        tell.remove(s.id);
        task.remove(s.id);
        if (!keeps(c, s)) return;
        String asked = "";
        for (int i = s.messages.size() - 1; i >= 0; i--) {
            if (s.messages.get(i).kind == Bubble.Kind.USER) {
                asked = s.messages.get(i).text;
                break;
            }
        }
        if (asked.trim().isEmpty()) return;
        task.put(s.id, asked);
        String text = asked, chat = s.id;
        Context app = c.getApplicationContext();
        io.execute(() -> {
            try {
                Memory.complaint(file(app), chat, text);
                String block = Memory.block(Memory.similar(Memory.all(file(app)), text, 3, false));
                if (!block.isEmpty()) tell.put(chat, block);
            } catch (Exception e) {
                android.util.Log.w("Buddy", "memory", e);
            }
        });
    }

    /** What the chat's run is to be told, once; else "". */
    static String take(String chat) {
        String s = chat == null ? null : tell.remove(chat);
        return s == null ? "" : s;
    }

    /** A run is over (main thread; before StepLog forgets its steps). */
    static void runEnded(Context c, Sessions.Session s) {
        tell.remove(s.id);
        String asked = task.remove(s.id);
        if (asked == null || !keeps(c, s)) return;
        StringBuilder done = new StringBuilder(), failed = new StringBuilder();
        for (String[] step : StepLog.steps(s.id)) {
            // {label, result, tool}; what was typed stays out
            String label = "type_text".equals(step[2]) ? "type text" : step[2] + " (" + Memory.clean(step[0], 60) + ")";
            boolean no = false;
            for (String w : new String[]{"BLOCKED", "DENIED", "STOPPED", "Not ", "NOT ", "Error", "No "}) {
                no |= step[1].startsWith(w);
            }
            StringBuilder into = no ? failed : done;
            if (into.length() > 0) into.append(no ? "; " : " > ");
            into.append(label);
            if (no) into.append(": ").append(Memory.clean(step[1], 80));
        }
        if (s.outcome != null) failed.append(failed.length() > 0 ? "; " : "").append("the run ended: ").append(s.outcome);
        Memory.Entry e = new Memory.Entry(System.currentTimeMillis(), s.id, asked, done.toString(), failed.toString(),
                s.lastReply, "");
        Context app = c.getApplicationContext();
        io.execute(() -> {
            try {
                Memory.add(file(app), e);
            } catch (Exception x) {
                android.util.Log.w("Buddy", "memory", x);
            }
        });
    }

    static void forgetChat(Context c, String chat) {
        Context app = c.getApplicationContext();
        io.execute(() -> {
            try {
                Memory.forgetChat(file(app), chat);
            } catch (Exception ignored) {
            }
        });
    }

    /** The lessons tool's search: what was asked and done before about these words. */
    static String search(Context c, String words) {
        if (!on(c)) return "Buddy's memory is switched off (Settings).";
        List<Memory.Entry> found = Memory.similar(Memory.all(file(c)), words, 8, true);
        return found.isEmpty() ? "Nothing in memory about that." : Untrusted.defuse(Memory.block(found));
    }
}
