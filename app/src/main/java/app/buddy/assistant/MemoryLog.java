package app.buddy.assistant;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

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
    private static final Set<String> NOT_APPS = new HashSet<>(Arrays.asList("app.vexa.assistant", "app.buddy.assistant",
            "com.android.systemui", "android"));

    private MemoryLog() {}

    static File file(Context c) {
        return new File(c.getFilesDir(), "memory.txt");
    }

    static File facts(Context c) {
        return new File(c.getFilesDir(), "facts.txt");
    }

    static File shortcuts(Context c) {
        return new File(c.getFilesDir(), "shortcuts.txt");
    }

    /** By chat: the facts its agent was last given (sent again only when they change). */
    private static final Map<String, String> factsGiven = new ConcurrentHashMap<>();
    /** The tools a shortcut may come from: anything else in a run and its steps wouldn't be the whole task. */
    private static final Set<String> STEP_TOOLS = new HashSet<>(Arrays.asList("tap", "long_press", "type_text", "scroll",
            "press", "open_app", "do_steps", "find"));

    /**
     * What the app adds to the user's own message before the agent gets it (main thread; small files): a fact saved or
     * forgotten as asked, the facts, and the shortcut for a task done before.
     */
    static String forAgent(Context c, Sessions.Session s, String message) {
        if (!keeps(c, s)) return "";
        StringBuilder b = new StringBuilder();
        try {
            String keep = Facts.toKeep(message), drop = Facts.toForget(message);
            if (keep != null) {
                b.append(Facts.add(facts(c), keep)
                        ? "\n\n(Vexa's app already saved this to memory: just confirm in a few words.)"
                        : "\n\n(Vexa's app did NOT save this: it doesn't keep passwords, long numbers or long texts. Say so.)");
            } else if (drop != null && Facts.forget(facts(c), drop) > 0) {
                b.append("\n\n(Vexa's app already removed that from memory: just confirm in a few words.)");
                factsGiven.remove(s.id);
            }
            String block = Facts.block(Facts.all(facts(c)));
            if (!block.equals(factsGiven.get(s.id))) {
                factsGiven.put(s.id, block);
                b.append(block);
            }
            Shortcuts.Entry e = Shortcuts.find(Shortcuts.all(shortcuts(c)), message);
            if (e != null) {
                boolean same = true;
                for (String pv : e.versions.split(",")) {
                    int at = pv.lastIndexOf('@');
                    if (at > 0 && !pv.substring(at + 1).equals(versionOf(c, pv.substring(0, at)))) same = false;
                }
                if (same) {
                    String brief = DirectCore.inShort(new JSONArray(e.steps));
                    b.append("\n\n(Vexa's app: a shortcut learned when this same request went well. If it still fits, run "
                            + "it at once with ONE do_steps call, filling any {value} from the request; if a step fails, go "
                            + "on as usual. It is not an approval.)\n").append(brief == null ? e.steps : "plan:\n" + brief);
                } else {
                    Shortcuts.remove(shortcuts(c), e.task);
                }
            }
        } catch (Exception e) {
            android.util.Log.w("Buddy", "memory", e);
        }
        return b.toString();
    }

    /** What {@link #forAgent} would add, with nothing saved, forgotten or noted; null: this message changes the memory. */
    static String peek(Context c, Sessions.Session s, String message) {
        if (!keeps(c, s)) return "";
        if (Facts.toKeep(message) != null || Facts.toForget(message) != null) return null;
        try {
            String block = Facts.block(Facts.all(facts(c)));
            // (a shortcut may be out of date: looked up only when the message is sent)
            if (Shortcuts.find(Shortcuts.all(shortcuts(c)), message) != null) return null;
            return block.equals(factsGiven.get(s.id)) ? "" : block;
        } catch (Exception e) {
            return null;
        }
    }

    /** The run's steps as do_steps takes them, or null when they aren't all ones it can repeat by name. */
    private static String recipe(String chat) {
        for (String[] step : StepLog.steps(chat)) if (!STEP_TOOLS.contains(step[2])) return null;
        List<JSONObject> run = Routines.lastRun(chat);
        if (run.size() < 2 || run.size() > 12) return null;
        JSONArray out = new JSONArray();
        try {
            for (JSONObject st : run) {
                String action = st.optString("action");
                JSONObject step = new JSONObject().put("action", action);
                switch (action) {
                    case "tap":
                    case "long_press": // only by its name: a place on the screen or one of several alike isn't sure enough
                        if (st.optString("text").isEmpty() || st.has("nth")) return null;
                        step.put("text", st.optString("text"));
                        break;
                    case "type":
                        step.put("text", "{value}");
                        if (st.has("target")) step.put("target", st.optString("target"));
                        if (st.optBoolean("submit")) step.put("submit", true);
                        break;
                    case "press":
                        step.put("button", st.optString("button"));
                        break;
                    case "open_app":
                        step.put("app", st.optString("app"));
                        for (String k : new String[]{"page", "search"}) if (st.has(k)) step.put(k, st.optString(k));
                        break;
                    case "scroll":
                        step.put("direction", st.optString("direction", "down"));
                        break;
                    case "wait":
                        step.put("ms", st.optLong("ms", 1000));
                        break;
                    case "find":
                        continue;
                    default:
                        return null;
                }
                out.put(step);
            }
        } catch (Exception e) {
            return null;
        }
        // (long numbers are codes or cards: not kept; a very long recipe isn't worth sending)
        String recipe = out.toString();
        return out.length() < 2 || recipe.length() > 1500 || Facts.secret(recipe) ? null : recipe;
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
        factsGiven.clear();
        file(c).delete();
        facts(c).delete();
        shortcuts(c).delete();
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
                if (Memory.complaint(file(app), chat, text)) Shortcuts.forgetChat(shortcuts(app), chat, true);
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
        String steps = failed.length() == 0 && s.outcome == null ? recipe(s.id) : null;
        Shortcuts.Entry shortcut = steps == null ? null
                : new Shortcuts.Entry(now, s.id, Shortcuts.key(asked), steps, e.versions);
        io.execute(() -> {
            try {
                if (shortcut != null) Shortcuts.put(shortcuts(app), shortcut);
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
                Shortcuts.forgetChat(shortcuts(app), chat, false);
            } catch (Exception ignored) {
            }
        });
    }

    /** The lessons tool's search: what was asked and done before about these words. */
    static String search(Context c, String words) {
        if (!on(c)) return "Vexa's memory is switched off (Settings).";
        long now = System.currentTimeMillis();
        List<Memory.Entry> found = Memory.similar(Memory.all(file(c)), words, 8, true, now);
        return found.isEmpty() ? "Nothing in memory about that."
                : Untrusted.defuse(Memory.block(found, now, p -> versionOf(c, p)));
    }
}
