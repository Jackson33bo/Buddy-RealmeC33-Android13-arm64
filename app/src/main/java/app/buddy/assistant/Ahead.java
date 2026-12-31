package app.buddy.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * The model starts on the answer while the user is still talking: at each short pause the words so far go to it
 * (Direct.prepare). Its answer is held: nothing is shown, said or done until the message is really sent and says the
 * same; if the user goes on talking, it is thrown away. {@link #TRIES} at most for each listening: a thrown away one
 * counts for the service too. The screen never goes along. Main thread only.
 */
final class Ahead {
    static final int TRIES = 4;
    /** The words must stand this long to count as a pause. */
    private static final long PAUSE_MS = 350;

    private static final Handler main = new Handler(Looper.getMainLooper());
    /** For the message being sent now: when its last word was heard, and how many answers were begun before it. */
    private static long sentSpokeAt;
    private static int sentTries;

    private final Context app;
    private final Sessions.Session chat;
    private String words = "";
    private long spokeAt;
    private int tries;
    private boolean over;
    private final Runnable pause = this::prepare;

    /** A listening starts, whose words go to this chat (null: a new one, nothing is prepared). */
    Ahead(Context c, Sessions.Session chat) {
        app = c.getApplicationContext();
        this.chat = chat;
    }

    /** The message as it would be sent now (corrected already). */
    void words(String text) {
        String t = text == null ? "" : text.trim();
        if (over || t.equals(words)) return;
        if (!Direct.same(t, words)) {
            spokeAt = SystemClock.elapsedRealtime();
            // (no more tries: the message itself finds a connection open again)
            if (chat != null && Direct.drop(chat.id) && tries >= TRIES) Direct.warm(app, chat);
            main.removeCallbacks(pause);
            if (chat != null && tries < TRIES && !t.isEmpty()) main.postDelayed(pause, PAUSE_MS);
        }
        words = t;
    }

    private void prepare() {
        if (over || tries >= TRIES || !Prefs.voiceAhead(app)) return;
        // (an order that isn't whole yet, or that Buddy does itself, isn't worth a try)
        if (!words.contains(" ") || QuickOpen.dangling(words) || LocalOrder.of(words) != null) return;
        if (ChatHub.get(app).prepare(chat, words)) tries++;
    }

    /** The listening ended. sent: its words are about to be sent; otherwise what was prepared goes. */
    void end(boolean sent) {
        if (over) return;
        over = true;
        main.removeCallbacks(pause);
        if (!sent) {
            if (chat != null) {
                Direct.drop(chat.id);
                Ready.drop(chat.id);
            }
            return;
        }
        sentSpokeAt = spokeAt;
        sentTries = tries;
    }

    /** {when the last word of the message being sent was heard (0: it wasn't spoken), answers begun before it}. */
    static long[] taken() {
        boolean now = sentSpokeAt > 0 && SystemClock.elapsedRealtime() - sentSpokeAt < 60_000;
        long[] t = {now ? sentSpokeAt : 0, now ? sentTries : 0};
        sentSpokeAt = 0;
        sentTries = 0;
        return t;
    }

    /** The message went (or was refused): what was prepared for it and not used goes. */
    static void sent(Sessions.Session s) {
        taken();
        if (s == null) return;
        Direct.drop(s.id);
        Ready.drop(s.id);
    }
}
