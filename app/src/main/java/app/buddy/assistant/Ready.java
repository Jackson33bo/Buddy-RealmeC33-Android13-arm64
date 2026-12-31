package app.buddy.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.IntConsumer;

/**
 * While the user is still talking, the chat's agent in Linux (OpenCode, Codex) starts already and waits for the message
 * (buddy-run "ready"): starting it takes seconds on a slow phone. One at most; it asks its model for nothing before the
 * message, says nothing if none comes, and ends after {@link #KEPT_MS}. A message sent differently than guessed (another
 * model, a file, full instead of lite) gets a run as usual.
 */
final class Ready {
    private static final long KEPT_MS = 60_000;
    /** The agent and its server, with room to spare: below this much free memory Android would close apps for it. */
    private static final long ROOM = 700L << 20;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Ready now;

    private final String chat;
    private final String[] args;
    private final boolean lite;
    private Process process;
    private boolean over;
    private IntConsumer gone;
    private final Runnable late = () -> drop(this);

    private Ready(String chat, String[] args) {
        this.chat = chat;
        this.args = args;
        lite = "lite".equals(args[9]);
    }

    /** The user starts talking to this chat (null: a new one, nothing is started). Main thread. */
    static void prepare(Context c, Sessions.Session ses) {
        final Context app = c.getApplicationContext();
        String[] args = ses == null || !Prefs.earlyAgent(app) || !Linux.installed(app) ? null : ChatHub.get(app).readyArgs(ses);
        Ready was;
        synchronized (Ready.class) {
            was = now;
        }
        if (was != null && java.util.Arrays.equals(was.args, args) && !was.over()) { // (it waits already: one listening after another)
            main.removeCallbacks(was.late);
            main.postDelayed(was.late, KEPT_MS);
            return;
        }
        drop((Ready) null);
        if (args == null) {
            if (ses != null) android.util.Log.i("BuddyReady", "not for this chat");
            return;
        }
        android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
        app.getSystemService(android.app.ActivityManager.class).getMemoryInfo(m);
        if (m.lowMemory || m.availMem < ROOM) {
            android.util.Log.i("BuddyReady", "no room: " + (m.availMem >> 20) + " MB free");
            return;
        }
        final Ready r = new Ready(ses.id, args);
        if (r.lite) ses.liteGroups.clear(); // (it lists its tools now)
        synchronized (Ready.class) {
            now = r;
        }
        main.postDelayed(r.late, KEPT_MS);
        Helper.startReady(app, r.chat, args, r);
    }

    /** Is a lite run of this chat waiting? Its agent asks for its tools before the message is there. */
    static synchronized boolean lite(String chat) {
        return now != null && now.lite && now.chat.equals(chat);
    }

    /** This run ("ask", chat, …) by the agent that waits for it, if there is one and it fits. False: start one. */
    static boolean take(String chat, IntConsumer gone, String... args) {
        Ready r;
        synchronized (Ready.class) {
            r = now;
            now = null;
        }
        if (r == null) return false;
        String no = !r.chat.equals(chat) ? "another chat's" : r.misfit(args);
        if (no.isEmpty() && r.over()) no = "it has ended";
        main.removeCallbacks(r.late);
        if (no.isEmpty() && r.give(args[4], gone)) {
            android.util.Log.i("BuddyPerf", "the agent was started while the user talked");
            return true;
        }
        android.util.Log.i("BuddyReady", "not used: " + (no.isEmpty() ? "it hadn't started yet" : no));
        r.end();
        return false;
    }

    private synchronized boolean over() {
        return over;
    }

    /** What in this run is not as it was guessed; "" when it fits. */
    private String misfit(String[] a) {
        if (a.length != args.length || a[4].isEmpty()) return "no message";
        for (int i = 1; i < a.length; i++) {
            if (i != 4 && !(i == 7 && "opencode".equals(args[2])) && !a[i].equals(args[i])) return "argument " + i + " is another"; // (OpenCode has no effort)
        }
        return "";
    }

    private boolean give(String message, IntConsumer gone) {
        final Process p;
        synchronized (this) {
            if (over || process == null || !process.isAlive()) return false;
            this.gone = gone;
            p = process;
            process = null;
        }
        new Thread(() -> {
            try (OutputStream o = p.getOutputStream()) {
                o.write(message.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) { // (it has just ended: the chat hears of that from gone)
                android.util.Log.w("BuddyReady", e);
            }
        }, "ready-give").start();
        return true;
    }

    /** Nothing was sent to this chat, or something else came: what waits goes. */
    static void drop(String chat) {
        Ready r;
        synchronized (Ready.class) {
            r = now;
        }
        if (r != null && r.chat.equals(chat)) drop(r);
    }

    private static void drop(Ready only) {
        Ready r;
        synchronized (Ready.class) {
            r = now;
            if (r == null || only != null && r != only) return;
            now = null;
        }
        main.removeCallbacks(r.late);
        r.end();
    }

    private void end() {
        final Process p;
        synchronized (this) {
            over = true;
            p = process;
            process = null;
        }
        if (p == null) return;
        new Thread(() -> {
            try { // (no message: it ends by itself, with all it started)
                p.getOutputStream().close();
                if (!p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) p.destroy();
            } catch (IOException | InterruptedException e) {
                p.destroy();
            }
        }, "ready-end").start();
    }

    /** From Helper: it runs. False: it isn't wanted any more. */
    synchronized boolean started(Process p) {
        if (over) return false;
        process = p;
        return true;
    }

    /** From Helper: it has ended, with this status. */
    void ended(int code) {
        IntConsumer g;
        android.util.Log.i("BuddyReady", "ended with " + code);
        synchronized (this) {
            over = true;
            process = null;
            g = gone;
        }
        if (g != null) g.accept(code);
    }
}
