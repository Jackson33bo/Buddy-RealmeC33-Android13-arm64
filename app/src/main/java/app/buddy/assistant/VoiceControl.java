package app.buddy.assistant;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The phone worked by voice as one talks: Buddy goes on listening, and each order is carried out as soon as it is
 * whole (LiveOrder), with no model, while the next one is being said. Taps, typing and the rest go through the same
 * phone tools as an agent's, as the chat they are said in, so approval cards, App permissions, switched-off tools, Pause
 * and Stop apply the same. What isn't one of these orders, or isn't found on the screen, goes to the chat's agent. It
 * ends when the user says so, taps the bubble, or says nothing for a while. Main thread, but for the orders themselves.
 */
final class VoiceControl {
    /** The bubble. */
    interface Host {
        /** What's heard, or what was done. */
        void status(String text);

        /** For the chat's agent, as any spoken message. */
        void send(String text);

        void level(float level);

        void live(boolean on);

        /** It has ended; message: why, or null. */
        void ended(String message);
    }

    /** The words must stand this long to be a breath, a pause, the end of what is said (ms; see LiveOrder). */
    private static final long[] STILL = {0, 350, 900, 1800};
    /** Nothing said, and nothing being done, for this long ends it. */
    private static final long SILENCE_MS = 8000;
    /** What follows typed text within this time is more of the text. */
    private static final long TYPING_MS = 4000;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService hands = Executors.newSingleThreadExecutor(r -> new Thread(r, "voice-control"));

    private final BuddyService svc;
    private final ChatHub hub;
    private final Sessions.Session chat;
    private final Host host;
    private final MicRules.Retries retries = new MicRules.Retries();
    private volatile List<String> apps = new ArrayList<>();
    private Ahead ahead;

    private String words = "";
    /** Words dealt with (LiveOrder.to), and the last of them. */
    private int from;
    private String lastWord = "";
    private int still;
    private long changedAt = SystemClock.elapsedRealtime(), typedAt = -TYPING_MS, runAt;
    /** An order couldn't be done here: it and what comes after it goes to the agent, from this word on; -1: none. */
    private int hand = -1;
    /** Which of the recognizer's runs these words are of; and the words of it the agent has got (or gets) for sure. */
    private int run, gaveRun, gaveFrom, gaveTo;
    private int running;
    /** An order wasn't done: those begun after it were meant for a screen that isn't there, so they aren't either. */
    private volatile boolean broken;
    private volatile boolean over, finishing;
    /** The device test's: the words come from there, not from the microphone. */
    private boolean fed;
    private Future<?> now;
    /** Done since the chat was last told, for its history and its agent. */
    private final StringBuilder said = new StringBuilder(), did = new StringBuilder();
    private boolean any;

    /** Can the bubble's talk work this way: a chat on the phone's own screen, and an engine that shows words as they come? */
    static boolean can(BuddyService svc, Sessions.Session s) {
        return Prefs.voiceControl(svc) && !Voice.silentWhileListening(svc) && !Triggers.locked(svc) && !CodexLive.on()
                && ChatHub.get(svc).runningCount() == 0 && (s == null || s.team == null && s.parent.isEmpty()
                && s.handover == null && !s.reseed && !Background.on(svc, s.id)) && !Voice.listening();
    }

    VoiceControl(BuddyService svc, Sessions.Session chat, Host host) {
        this.svc = svc;
        this.chat = chat;
        this.host = host;
        hub = ChatHub.get(svc);
    }

    /** Why it couldn't start, or null. */
    String start() {
        svc.allowControl(); // (the user's own word, as a message is)
        ahead = new Ahead(svc, chat);
        Direct.warm(svc, chat);
        new Thread(() -> {
            try {
                List<String> n = new ArrayList<>();
                EarlyVoice.list(svc, n, new ArrayList<>());
                apps = n;
            } catch (RuntimeException e) {
                android.util.Log.w("BuddyVoiceControl", e);
            }
        }, "voice-control-apps").start();
        String err = listen();
        if (err == null) main.postDelayed(tick, 100);
        return err;
    }

    /** The device test: what a recognizer would have heard so far. */
    void feed(String text) {
        fed = true;
        if (text != null && !over) heard(text);
    }

    private String listen() {
        run++;
        runAt = SystemClock.uptimeMillis();
        words = lastWord = "";
        from = still = 0;
        if (fed) return null;
        Voice.setHeld(true); // (it goes on through pauses; its own silence ends it)
        String err = Voice.listen(svc, listener);
        if (err != null) Voice.setHeld(false);
        return err;
    }

    /** A tap on the bubble: what was said is dealt with, and it ends. */
    void finish() {
        if (over || finishing) return;
        finishing = true;
        if (Voice.engineListening()) Voice.finishListening();
        else end(null);
        main.postDelayed(() -> end(null), 5000); // (an engine that never answers)
    }

    /** It ends, and what was said and not dealt with yet is. */
    private void end(String message) {
        if (over) return;
        still = LiveOrder.END;
        look();
        done(message);
    }

    /** It ends now, with nothing more done. */
    void stop() {
        if (over) return;
        words = "";
        from = 0;
        hand = -1;
        Future<?> f = now;
        if (f != null) f.cancel(true);
        done(null);
    }

    private void done(String message) {
        if (over) return;
        over = true;
        main.removeCallbacks(tick);
        Voice.setHeld(false);
        if (Voice.engineListening()) Voice.stopListening();
        ahead.end(false);
        tell();
        host.ended(message);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (over) return;
            long quiet = SystemClock.elapsedRealtime() - changedAt;
            if (svc.controlRevoked() != null || Triggers.locked(svc)) { // Stop, or the screen was locked
                stop();
                return;
            }
            // (a card waits for the user's answer, maybe a spoken one: that needs the microphone)
            if (svc.bubble() != null && svc.bubble().confirming()) {
                finishing = true; // (the order that asks goes on once it's answered)
                done(null);
                return;
            }
            while (still < LiveOrder.END && quiet >= STILL[still + 1]) {
                still++;
                look();
                if (over) return;
            }
            if (quiet >= SILENCE_MS && running == 0) {
                finish();
                return;
            }
            main.postDelayed(this, 50);
        }
    };

    private final Voice.Listener listener = new Voice.Listener() {
        @Override
        public void onPartial(String text) {
            if (!over) heard(text);
        }

        @Override
        public void onFinal(String text) {
            if (over) return;
            retries.reset();
            Voice.takeInterrupted();
            heard(text);
            still = LiveOrder.END;
            look();
            next(null, false);
        }

        @Override
        public void onEnd(String message) {
            if (over) return;
            boolean silent = message != null && message.equals(svc.getString(R.string.voice_didnt_catch));
            if (!retries.again(silent, SystemClock.uptimeMillis() - runAt)) finishing = true;
            still = LiveOrder.END; // (what was heard so far stands)
            look();
            next(silent ? null : message, message == null);
        }

        /** The recognizer's run is over (it ends at each pause): on with the next. */
        private void next(String message, boolean taken) {
            if (over) return;
            if (finishing || taken || !Voice.endsByItself(svc)) {
                done(finishing || taken ? message : null);
                return;
            }
            if (hand >= 0) { // (never lost with the words)
                still = LiveOrder.END;
                look();
                if (over) return;
            }
            String err = listen();
            if (err != null) done(err);
        }

        @Override
        public void onLevel(float level) {
            host.level(level);
        }

        @Override
        public void onStatus(String status) {
            host.live(status == null);
        }
    };

    private void heard(String text) {
        String t = text == null ? "" : text.trim();
        if (t.equals(words)) return;
        String[] w = LiveOrder.words(t);
        // the recognizer goes back on its words ("whats app" → "WhatsApp"): what is dealt with ends where its last word is
        if (from > 0 && (from > w.length || !LiveOrder.norm(w[from - 1]).equals(lastWord))) {
            for (int d = 1; d <= 2; d++) {
                if (from - d >= 1 && from - d <= w.length && LiveOrder.norm(w[from - d - 1]).equals(lastWord)) {
                    from -= d;
                    break;
                }
                if (from + d <= w.length && LiveOrder.norm(w[from + d - 1]).equals(lastWord)) {
                    from += d;
                    break;
                }
            }
            from = Math.min(from, w.length);
        }
        words = t;
        changedAt = SystemClock.elapsedRealtime();
        still = LiveOrder.COMING;
        String rest = rest(from);
        if (!rest.isEmpty()) host.status(svc.getString(R.string.bubble_heard, rest));
        if (!any && hand < 0) ahead.words(Voice.spelled(svc, t, "", true));
        look();
    }

    private String rest(int at) {
        String[] w = LiveOrder.words(words);
        return at >= w.length ? "" : String.join(" ", java.util.Arrays.copyOfRange(w, at, w.length));
    }

    /** Every order that is whole by now is begun. */
    private void look() {
        while (!over) {
            if (hand >= 0) { // the agent's: all of it, once it is said
                if (still < LiveOrder.END) return;
                String all = rest(Math.min(hand, from));
                hand = -1;
                from = gaveTo = LiveOrder.words(words).length;
                if (!all.isEmpty()) toAgent(all);
                return;
            }
            boolean typing = SystemClock.elapsedRealtime() - typedAt < TYPING_MS + (running > 0 ? 10_000 : 0);
            LiveOrder o = LiveOrder.next(words, from, still, apps, typing);
            if (o == null) return;
            int began = from;
            from = o.to;
            lastWord = LiveOrder.norm(LiveOrder.words(words)[from - 1]);
            typedAt = o.kind == LiveOrder.Kind.TYPE ? SystemClock.elapsedRealtime() : -TYPING_MS;
            String clause = String.join(" ", java.util.Arrays.copyOfRange(LiveOrder.words(words), began, from));
            if (o.kind == LiveOrder.Kind.STOP) {
                finishing = true;
                done(null);
            } else if (o.kind == LiveOrder.Kind.MODEL || hub.runningCount() > 0) toAgent(rest(began).isEmpty() ? o.arg : clause);
            else begin(o, clause, began, typing);
        }
    }

    private void begin(LiveOrder o, String clause, int began, boolean typing) {
        if (chat == null) return;
        any = true;
        ahead.end(false); // (the message it prepared won't come)
        running++;
        final long spoke = changedAt;
        final int heardIn = run;
        now = hands.submit(() -> {
            if (over && !finishing) return;
            String r = null;
            McpServer.CALLER_CHAT.set(chat.id);
            McpServer.CALLER_KEY.set(chat.id);
            McpServer.CALLER_GONE.set(() -> over && !finishing);
            try {
                if (svc.controlRevoked() != null) r = "";
                else if (!broken) r = carryOut(o, typing);
            } catch (InterruptedException e) {
                r = "";
            } catch (Refusal e) {
                r = "";
                main.post(() -> refused(e.getMessage()));
            } catch (Exception e) { // (no field to type in…)
                android.util.Log.i("BuddyVoiceControl", "not here: " + e.getMessage());
            } finally {
                McpServer.CALLER_CHAT.remove();
                McpServer.CALLER_KEY.remove();
                McpServer.CALLER_GONE.remove();
            }
            if (r == null) broken = true;
            android.util.Log.i("BuddyPerf", "voice order " + o.kind + (r == null ? " not done here" : " done") + " "
                    + (SystemClock.elapsedRealtime() - spoke) + " ms after the last word");
            final String result = r;
            main.post(() -> ended(o, clause, heardIn, began, result));
        });
    }

    /** On its own thread. What was done, in the user's words; "" when it was stopped; null: not something Buddy can do itself. */
    private String carryOut(LiveOrder o, boolean typing) throws Exception {
        switch (o.kind) {
            case OPEN: return did(call("open_app", new JSONObject().put("app", o.arg)), "Opened", R.string.local_opened, o.arg);
            case TAP: return svc.tapHeard(LiveOrder.names(o.arg));
            case SCROLL: return did(call("scroll", new JSONObject().put("direction", o.arg)), "Scrolled", R.string.local_done, null);
            case PINCH: { // around the user's pointer, when they have put it somewhere; else the middle of the screen
                String[] w = o.arg.split(" ");
                JSONObject a = new JSONObject().put("action", "pinch").put("scale", Double.parseDouble(w[0])).put("degrees", Integer.parseInt(w[1]));
                BuddyMouse m = svc.mouse();
                if (m != null && m.pointing()) a.put("x", m.x()).put("y", m.y());
                return did(call("hands", a), "Moved", R.string.local_done, null);
            }
            case TYPE: {
                String text = typing ? " " + o.arg : Voice.spelled(svc, o.arg, "", false);
                return did(call("type_text", new JSONObject().put("text", text).put("append", typing)), "Typed", R.string.local_typed, text.trim());
            }
            default: {
                final String[] out = {null};
                LocalOrder.Kind k = LocalOrder.of(o.arg).kind;
                boolean moves = k == LocalOrder.Kind.BACK || k == LocalOrder.Kind.HOME || k == LocalOrder.Kind.RECENTS
                        || k == LocalOrder.Kind.NOTIFICATIONS || k == LocalOrder.Kind.QUICK_SETTINGS || k == LocalOrder.Kind.SCREENSHOT;
                svc.watchUi();
                int window = moves ? svc.readyForNext() : -1; // (Back is for the screen that is coming, not the one that goes)
                final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
                main.post(() -> {
                    try {
                        LocalOrder lo = LocalOrder.of(o.arg);
                        if (lo != null) out[0] = LocalActions.run(svc, lo, chat);
                    } finally {
                        l.countDown();
                    }
                });
                l.await(3, java.util.concurrent.TimeUnit.SECONDS);
                if (moves) svc.acted(window);
                return out[0];
            }
        }
    }

    private String call(String tool, JSONObject args) throws Exception {
        return Direct.words(svc.quick(tool, args));
    }

    /** The tool's answer: done, refused (said as it is, never passed to the agent to try again), or not found here. */
    private String did(String said, String good, int words, String arg) {
        if (said.startsWith(good)) return arg == null ? svc.getString(words) : svc.getString(words, arg);
        if (said.startsWith("Several apps") || said.startsWith("No installed app")) return null;
        throw new Refusal(said);
    }

    /** The user, or a rule of theirs, said no. */
    static final class Refusal extends RuntimeException {
        Refusal(String why) {
            super(why);
        }
    }

    /** What comes after it was said for a screen that isn't there: it ends, and the user sees why. */
    private void refused(String why) {
        android.util.Log.i("BuddyVoiceControl", "refused: " + why);
        words = "";
        from = 0;
        done(svc.getString(R.string.voice_control_refused));
    }

    private void ended(LiveOrder o, String clause, int heardIn, int began, String result) {
        if (--running == 0) broken = false;
        if (result != null) {
            if (result.isEmpty()) return;
            said.append(said.length() > 0 ? ", " : "").append(clause);
            did.append(did.length() > 0 ? "\n" : "").append(result);
            changedAt = Math.max(changedAt, SystemClock.elapsedRealtime() - SILENCE_MS / 2); // (time to say the next)
            if (!over) host.status(result);
            else tell();
            return;
        }
        if (heardIn == gaveRun && began >= gaveFrom && began < gaveTo) return; // (it went, or goes, with an earlier one)
        if (over) { // (said, then ended: it still goes to the agent, unless Stop ended it)
            if (!finishing) return;
            tell();
            host.send(clause);
        } else if (heardIn == run) { // what was said after it goes along
            hand = gaveFrom = began;
            gaveRun = run;
            gaveTo = Integer.MAX_VALUE;
            if (still >= LiveOrder.END) look();
        } else toAgent(clause);
    }

    private void toAgent(String text) {
        tell();
        ahead.end(!any);
        host.send(text);
        // a message like any other, with no order before it: that was all, as it always was. Otherwise on it goes
        if (!any) {
            finishing = true;
            done(null);
        }
    }

    /** The chat shows what was done, and its agent hears of it with the next message. */
    private void tell() {
        if (did.length() == 0 || chat == null) return;
        hub.did(chat, Voice.spelled(svc, said.toString(), "", true), did.toString());
        said.setLength(0);
        did.setLength(0);
    }
}
