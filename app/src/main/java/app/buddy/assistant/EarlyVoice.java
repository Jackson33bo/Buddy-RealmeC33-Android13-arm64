package app.buddy.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Acts on the user's words while they are still talking (hands-free listening): "abre YouTube y busca…" opens YouTube
 * before the sentence is over, and a short order that is already whole ("sube el volumen") is sent without waiting for
 * the engine's pause. Nothing else is done early: every other step still comes from the agent, with its approvals.
 * Main thread only. What counts as sure is in QuickOpen.
 */
final class EarlyVoice {
    /** The words must stand this long before an app is opened that may only be the start of what's being said. */
    private static final long OPEN_MS = 600;
    /** A whole short order is sent after this pause (Auto only: a pause the user chose stays as chosen). */
    private static final long SEND_MS = 800;
    /** The same for an order Buddy does itself (LocalOrder): it is whole word for word. */
    private static final long LOCAL_MS = 500;
    /** An app opened early is this message's only if it is sent within this time. */
    private static final long MINE_MS = 120_000;

    private static final Handler main = new Handler(Looper.getMainLooper());
    /** The app the latest listening opened, till its message is sent. */
    private static String opened;
    private static long openedAt;

    private final Context app;
    private final Sessions.Session chat;
    private final boolean on;
    private volatile List<String> names, packages;
    private String words = "";
    private boolean over, acted;
    private final Runnable settled = () -> open(true), whole = this::send;
    /** Takes the words of a whole local order at once, the listening dropped; null: they come as any others. */
    private final java.util.function.Consumer<String> now;

    /** A listening starts, whose words go to this chat (null: a new one). */
    EarlyVoice(Context c, Sessions.Session chat, java.util.function.Consumer<String> now) {
        this.now = now;
        app = c.getApplicationContext();
        this.chat = chat;
        Direct.warm(app, chat); // (the connection is made while the user talks)
        Ready.prepare(app, chat); // (or the agent in Linux started)
        opened = null;
        on = Prefs.voiceEarly(app);
        if (!on) return;
        new Thread(() -> { // (while the user begins to talk: the words never wait for the app list)
            try {
                List<String> n = new ArrayList<>(), p = new ArrayList<>();
                list(app, n, p);
                packages = p;
                names = n;
            } catch (RuntimeException e) {
                android.util.Log.w("BuddyEarlyVoice", e);
            }
        }, "early-voice-apps").start();
    }

    /** The apps "open X" can mean: their names and packages, each package once, without Buddy itself. */
    static void list(Context c, List<String> names, List<String> packages) {
        PackageManager pm = c.getPackageManager();
        for (ResolveInfo r : AppNames.launchables(pm)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || packages.contains(pkg)) continue;
            names.add(AppNames.of(pm, r));
            packages.add(pkg);
        }
    }

    /** The words so far. */
    void partial(String text) {
        String t = text == null ? "" : text.trim();
        if (!on || over || t.equals(words)) return;
        words = t;
        main.removeCallbacks(settled);
        main.removeCallbacks(whole);
        if (t.isEmpty()) return;
        if (!acted && QuickOpen.asks(t)) {
            open(false);
            if (!acted) main.postDelayed(settled, OPEN_MS);
        }
        if (Prefs.voicePauseMs(app) > 0) return;
        if (local(t)) main.postDelayed(whole, LOCAL_MS);
        else if (QuickOpen.whole(t)) main.postDelayed(whole, SEND_MS);
    }

    /** The listening ended; heard: its words are about to be sent. */
    void end(boolean heard) {
        over = true;
        main.removeCallbacks(settled);
        main.removeCallbacks(whole);
        if (!heard && acted) opened = null;
    }

    private boolean local(String t) {
        return now != null && Prefs.localOrders(app) && LocalOrder.of(t) != null;
    }

    private void send() {
        if (over || !Voice.engineListening()) return;
        if (local(words)) { // (no wait for the engine to write its final words: these are the whole order)
            String said = words;
            Voice.stopListening(); // (its listener's onEnd ends the listening on screen)
            now.accept(said);
            return;
        }
        android.util.Log.i("BuddyEarlyVoice", "whole order: sent without waiting for the pause");
        Voice.finishListening();
    }

    private void open(boolean stood) {
        List<String> n = names;
        if (over || acted || n == null) return;
        int i = QuickOpen.early(words, n, stood);
        if (i < 0) return;
        try {
            BuddyService svc = BuddyService.get();
            // the same conditions as ChatHub.openAtOnce; and never under an agent at work on the screen
            if (svc == null || ChatHub.get(app).runningCount() > 0 || Triggers.locked(svc)
                    || !ToolSwitch.on(app, "open_app", chat) || (chat != null && Background.on(app, chat.id))) return;
            Intent launch = app.getPackageManager().getLaunchIntentForPackage(packages.get(i));
            if (launch == null) return;
            svc.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            acted = true;
            opened = packages.get(i);
            openedAt = SystemClock.elapsedRealtime();
            android.util.Log.i("BuddyEarlyVoice", "opened " + opened + " while the user talks");
        } catch (RuntimeException e) {
            android.util.Log.w("BuddyEarlyVoice", e);
        }
    }

    /** The same, only looked at. */
    static boolean isOpened(String pkg) {
        return pkg.equals(opened) && SystemClock.elapsedRealtime() - openedAt < MINE_MS;
    }

    /** Whether this app was opened while the message now being sent was spoken. Asked once per message. */
    static boolean takeOpened(String pkg) {
        boolean mine = pkg.equals(opened) && SystemClock.elapsedRealtime() - openedAt < MINE_MS;
        opened = null;
        return mine;
    }
}
