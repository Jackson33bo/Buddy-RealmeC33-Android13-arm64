package app.buddy.assistant;

import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Corrected by voice while it works: Buddy goes on listening during a task that was spoken to it. At the first "no…" it
 * holds still; what follows is done at once when Buddy can do it itself, and the agent gets it before its next step,
 * which it had thought out for something else and so isn't done. "Para" stops the task. Main thread.
 */
final class Correct {
    /** The bubble. */
    interface Host {
        void status(String text);
    }

    /** What the tools ask from their own threads: is this chat's agent to hold still now? */
    private static volatile String heldChat;
    private static volatile long heldTill;
    /** This thread carries out the correction itself: nothing of it waits. */
    private static final ThreadLocal<Boolean> OWN = ThreadLocal.withInitial(() -> false);

    static boolean holding(String chat) {
        return chat != null && !OWN.get() && chat.equals(heldChat) && SystemClock.elapsedRealtime() < heldTill;
    }

    static boolean own() {
        return OWN.get();
    }

    /** Until the user has said it. */
    static void await(String chat, BooleanSupplier gone) throws InterruptedException {
        for (long end = SystemClock.elapsedRealtime() + 20_000; holding(chat) && SystemClock.elapsedRealtime() < end
                && (gone == null || !gone.getAsBoolean()); ) Thread.sleep(40);
    }

    /** After a word more is awaited this long; after "espera" longer; and this long the words must stand to be all. */
    private static final long MORE_MS = 3500, WAIT_MS = 10_000, STILL_MS = 900;
    private static final long LONGEST_MS = 10 * 60_000;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Correct now;

    private final BuddyService svc;
    private final ChatHub hub;
    private final Sessions.Session chat;
    private final Host host;
    private final long began = SystemClock.elapsedRealtime();
    private volatile List<String> apps = new ArrayList<>();
    private String words = "";
    private boolean listening, over, fed;
    private long nextAt, runAt, idleAt;
    private int fails;

    static boolean can(BuddyService svc) {
        return Prefs.correctLive(svc) && Voice.micAllowed(svc) && Voice.endsByItself(svc); // (the others send what they hear to a service)
    }

    /** A task was spoken to this chat: listen on while it goes. */
    static void start(BuddyService svc, Sessions.Session chat, Host host) {
        if (!chat.running || !can(svc)) return;
        if (now != null) {
            if (now.chat == chat && !now.over) return;
            now.end();
        }
        now = new Correct(svc, chat, host);
        main.postDelayed(now.tick, 700);
        host.status(svc.getString(R.string.correct_listening));
    }

    Correct(BuddyService svc, Sessions.Session chat, Host host) {
        this.svc = svc;
        this.chat = chat;
        this.host = host;
        hub = ChatHub.get(svc);
        new Thread(() -> {
            try {
                List<String> n = new ArrayList<>();
                EarlyVoice.list(svc, n, new ArrayList<>());
                apps = n;
            } catch (RuntimeException e) {
                android.util.Log.w("BuddyCorrect", e);
            }
        }, "correct-apps").start();
    }

    /** The device test: words as a recognizer would give them. */
    void feed(String text, boolean last) {
        fed = true;
        heard(text, last);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (over) return;
            long t = SystemClock.elapsedRealtime();
            if (chat.running) idleAt = 0;
            else if (idleAt == 0) idleAt = t;
            // (what was said at the very end becomes the next message, and its run begins a moment later)
            if (idleAt > 0 && t - idleAt > 2500 || !Prefs.correctLive(svc) || svc.controlRevoked() != null || Triggers.locked(svc)
                    || CodexLive.on() || t - began > LONGEST_MS || fails > 5) {
                end();
                return;
            }
            // a card may be answered by voice, a reply read aloud or music would be heard as the user
            boolean may = chat.running && !(svc.bubble() != null && svc.bubble().confirming()) && !Voice.speaking()
                    && !svc.getSystemService(AudioManager.class).isMusicActive();
            if (listening && !Voice.listeningFor(ears)) { // (the user took the microphone for something else)
                listening = false;
                nextAt = t + 1000;
            }
            if (listening && !may && words.isEmpty()) mute();
            else if (!listening && may && t >= nextAt && !Voice.listening()) listen();
            main.postDelayed(this, 300);
        }
    };

    private void listen() {
        words = "";
        runAt = SystemClock.elapsedRealtime();
        listening = true;
        if (Voice.listen(svc, ears) != null) {
            listening = false;
            again();
        }
    }

    private void mute() {
        listening = false;
        if (Voice.listeningFor(ears)) Voice.stopListening();
    }

    /** The recognizer's run is over: another, sooner or later. */
    private void again() {
        long t = SystemClock.elapsedRealtime();
        fails = t - runAt < 1200 ? fails + 1 : 0;
        nextAt = t + fails * 1000L;
    }

    private void end() {
        if (over) return;
        over = true;
        if (now == this) now = null;
        main.removeCallbacks(tick);
        main.removeCallbacks(still);
        if (listening) mute();
        release();
    }

    private void release() {
        if (chat.id.equals(heldChat)) heldChat = null;
    }

    private void hold(long ms) {
        heldTill = SystemClock.elapsedRealtime() + ms;
        heldChat = chat.id;
    }

    /** Its listening is told apart by this (Voice gives it the silent microphone, as the mic by hand). */
    static final class Ears implements Voice.Listener {
        private final Correct c;

        Ears(Correct c) {
            this.c = c;
        }

        @Override
        public void onPartial(String text) {
            if (c.listening) c.heard(text, false);
        }

        @Override
        public void onFinal(String text) {
            if (!c.listening) return;
            c.listening = false;
            c.fails = 0;
            c.nextAt = 0;
            if (!Voice.takeInterrupted()) c.heard(text, true);
        }

        @Override
        public void onEnd(String message) {
            if (!c.listening) return;
            c.listening = false;
            c.again();
            if (!c.words.isEmpty()) c.heard(c.words, true); // (what was heard so far stands)
        }

        @Override
        public void onLevel(float level) {
        }

        @Override
        public void onStatus(String status) {
        }
    }

    private final Ears ears = new Ears(this);

    private final Runnable still = () -> {
        if (over || words.isEmpty()) return;
        String all = words;
        if (Correction.waits(all, name())) return; // (more is coming)
        if (listening) mute(); // (the recognizer would take its time to say it is the end)
        nextAt = 0;
        take(all);
    };

    private String name() {
        String n = Prefs.wakeName(svc);
        return n == null ? "" : n;
    }

    private void heard(String text, boolean last) {
        String t = text == null ? "" : text.trim();
        if (over || t.isEmpty() || !chat.running || !Correction.begins(t, name())) {
            if (!words.isEmpty() && !over) { // (the recognizer went back on its first word)
                words = "";
                main.removeCallbacks(still);
                release();
            }
            return;
        }
        if (words.isEmpty()) android.util.Log.i("BuddyCorrect", "the user speaks: it holds still");
        boolean same = t.equals(words);
        words = t;
        hold(Correction.waits(t, name()) ? WAIT_MS : MORE_MS);
        host.status(svc.getString(R.string.bubble_heard, t));
        if (last && !Correction.waits(t, name())) {
            main.removeCallbacks(still);
            take(t);
        } else if (last) words = "";
        else if (!same) {
            main.removeCallbacks(still);
            main.postDelayed(still, STILL_MS);
        }
    }

    /** It is said: done here when it is one plain order, and told to the agent either way. */
    private void take(String said) {
        words = "";
        if (Correction.stops(said, name())) {
            android.util.Log.i("BuddyCorrect", "stopped by voice");
            host.status(svc.getString(R.string.correct_stopped));
            hub.stop(chat);
            end();
            return;
        }
        final String text = Voice.spelled(svc, said, "", true);
        final LiveOrder o = Correction.order(said, name(), apps);
        if (o == null) {
            told(text, null);
            return;
        }
        hold(12_000); // (the agent waits for the screen this leaves)
        final long t0 = SystemClock.elapsedRealtime();
        new Thread(() -> {
            String did = null;
            McpServer.CALLER_CHAT.set(chat.id);
            McpServer.CALLER_KEY.set(chat.id);
            OWN.set(true);
            try {
                svc.tools().awaitIdle(); // (the touch under way ends first)
                did = new VoiceControl(svc, chat, null).carryOut(o, false);
            } catch (Exception | LinkageError e) { // (not found, or refused: the agent hears what was wanted)
                android.util.Log.i("BuddyCorrect", "not here: " + e.getMessage());
            } finally {
                OWN.remove();
                McpServer.CALLER_CHAT.remove();
                McpServer.CALLER_KEY.remove();
            }
            final String done = did == null || did.isEmpty() ? null : did;
            android.util.Log.i("BuddyCorrect", o + (done == null ? " not done here" : " done") + " in " + (SystemClock.elapsedRealtime() - t0) + " ms");
            main.post(() -> told(text, done));
        }, "correct").start();
    }

    private void told(String text, String done) {
        if (done != null) host.status(done);
        hub.correct(chat, text, done);
        release();
    }

    /** Said to the bubble while the chat works (not overheard: no need for it to begin with "no"). */
    static void said(BuddyService svc, Sessions.Session chat, String text, Host host) {
        Correct c = now != null && now.chat == chat ? now : new Correct(svc, chat, host);
        c.hold(MORE_MS);
        c.take(text);
    }
}
