package app.buddy.assistant;

import android.content.Context;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    /** By chat: the apps its run in progress was in front of (see saw). */
    private static final Map<String, Set<String>> seen = new ConcurrentHashMap<>();
    /** Never counted as an app the user used: Buddy itself and the system's own screens. */
    private static final Set<String> NOT_APPS = new HashSet<>(Arrays.asList("app.buddy.assistant",
            "com.android.systemui", "android"));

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

    /** Erases everything (Settings → Memory). */
    static void clear(Context c) {
        tell.clear();
        file(c).delete();
    }

    /** Erases one entry the user picked (Settings → Memory); main thread, the file is small. */
    static void remove(Context c, long at) {
        try {
            Memory.remove(file(c), at);
        } catch (Exception ignored) {
        }
    }

    /** The app in front after one of the chat's steps (main or tool thread; cheap). */
    static void saw(String chat, String pkg) {
        if (chat == null || pkg == null || pkg.equals("null") || NOT_APPS.contains(pkg)) return;
        seen.computeIfAbsent(chat, k -> ConcurrentHashMap.newKeySet()).add(pkg);
    }

    /** The installed version of a package, or "" when it isn't installed. */
    static String versionOf(Context c, String pkg) {
        try {
            return String.valueOf(c.getPackageManager().getPackageInfo(pkg, 0).versionName);
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean keeps(Context c, Sessions.Session s) {
        return on(c) && !s.incognito && s.parent.isEmpty() && !Triggers.ruleRun(s.id);
    }

    /** A run starts (main thread). */
    static void runStarted(Context c, Sessions.Session s) {
        tell.remove(s.id);
        task.remove(s.id);
        seen.remove(s.id);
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
                long now = System.currentTimeMillis();
                List<Memory.Entry> closest = Memory.similar(Memory.all(file(app)), text, 3, false, now);
                String block = Memory.block(closest, now, p -> versionOf(app, p));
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
        Set<String> pkgs = seen.remove(s.id);
        if (asked == null || !keeps(c, s)) return;
        StringBuilder done = new StringBuilder(), failed = new StringBuilder();
        for (String[] step : StepLog.steps(s.id)) {
            // {label, result, tool}; what was typed stays out
            String label = "type_text".equals(step[2]) ? "type text" : step[2] + " (" + Memory.clean(step[0], 60) + ")";
            boolean no = Memory.isFailed(step[1]);
            StringBuilder into = no ? failed : done;
            if (into.length() > 0) into.append(no ? "; " : " > ");
            into.append(label);
            if (no) into.append(": ").append(Memory.clean(step[1], 80));
        }
        if (s.outcome != null) failed.append(failed.length() > 0 ? "; " : "").append("the run ended: ").append(s.outcome);
        StringBuilder apps = new StringBuilder(), versions = new StringBuilder();
        if (pkgs != null) {
            for (String p : pkgs) {
                apps.append(apps.length() > 0 ? "," : "").append(p);
                versions.append(versions.length() > 0 ? "," : "").append(p).append('@').append(versionOf(c, p));
            }
        }
        long now = System.currentTimeMillis();
        Memory.Entry e = new Memory.Entry(now, s.id, asked, done.toString(), failed.toString(), s.lastReply, "",
                apps.toString(), versions.toString());
        Context app = c.getApplicationContext();
        io.execute(() -> {
            try {
                Memory.add(file(app), e, now);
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
        long now = System.currentTimeMillis();
        List<Memory.Entry> found = Memory.similar(Memory.all(file(c)), words, 8, true, now);
        return found.isEmpty() ? "Nothing in memory about that."
                : Untrusted.defuse(Memory.block(found, now, p -> versionOf(c, p)));
    }
}
