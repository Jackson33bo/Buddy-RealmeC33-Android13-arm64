package app.buddy.assistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Buddy Mouse: a pointer that stays on screen, moved from the panel (or by an agent), with click, double click, long
 * press and drag sent as accessibility gestures. The agent's touches go through Tools' own checks instead.
 */
final class BuddyMouse {
    private static final String PREF = "buddy_mouse";
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    private final BuddyService svc;
    private final CursorOverlay cursor;

    BuddyMouse(BuddyService svc, CursorOverlay cursor) {
        this.svc = svc;
        this.cursor = cursor;
        android.content.SharedPreferences p = prefs();
        Rect s = screen();
        cursor.setPosition(p.getInt("x", s.width() / 2), p.getInt("y", s.height() / 2));
        cursor.setPinned(visible());
    }

    private android.content.SharedPreferences prefs() {
        return svc.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private Rect screen() {
        return svc.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
    }

    boolean visible() {
        return prefs().getBoolean("visible", true);
    }

    void setVisible(boolean on) {
        prefs().edit().putBoolean("visible", on).apply();
        cursor.setPinned(on);
    }

    void raise() {
        cursor.raise();
    }

    int x() { return Math.round(cursor.x()); }

    int y() { return Math.round(cursor.y()); }

    /** Main thread or not: the pointer goes there, kept on the screen. */
    void move(float x, float y) {
        Rect s = screen();
        float nx = Math.max(0, Math.min(s.width() - 1, x)), ny = Math.max(0, Math.min(s.height() - 1, y));
        cursor.setPosition(nx, ny);
    }

    private volatile long movedAt;

    /** The user has just put the pointer somewhere with the panel, and it shows: that is their "here". */
    boolean pointing() {
        return movedAt > 0 && visible() && android.os.SystemClock.elapsedRealtime() - movedAt < 120_000;
    }

    /** The user's finger on the panel's pad. */
    void moveBy(float dx, float dy) {
        movedAt = android.os.SystemClock.elapsedRealtime();
        move(cursor.x() + dx, cursor.y() + dy);
    }

    void save() {
        prefs().edit().putInt("x", x()).putInt("y", y()).apply();
    }

    /** After a rotation. */
    void keepOnScreen() {
        move(cursor.x(), cursor.y());
    }

    void click(Consumer<Boolean> done) {
        perform(tap(x(), y(), 0, 40), 40, done);
    }

    void doubleClick(Consumer<Boolean> done) {
        perform(doubleTap(x(), y()), 200, done);
    }

    void longPress(Consumer<Boolean> done) {
        long ms = ViewConfiguration.getLongPressTimeout() + 150;
        perform(tap(x(), y(), 0, ms), ms, done);
    }

    /** Presses at (x1, y1), holds, moves to (x2, y2) and lets go. */
    void drag(int x1, int y1, int x2, int y2, Consumer<Boolean> done) {
        EXEC.execute(() -> {
            svc.setOverlaysAside(true);
            boolean ok;
            try {
                cursor.follow(x1, y1, x2, y2, 600);
                ok = dragBlocking(svc, x1, y1, x2, y2, ViewConfiguration.getLongPressTimeout() + 150, 600);
            } finally {
                svc.setOverlaysAside(false);
            }
            report("drag", ok, done);
        });
    }

    private void perform(GestureDescription g, long ms, Consumer<Boolean> done) {
        EXEC.execute(() -> {
            svc.setOverlaysAside(true);
            boolean ok;
            try {
                cursor.pulse();
                ok = dispatch(svc, g, ms);
            } finally {
                svc.setOverlaysAside(false);
            }
            report("gesture", ok, done);
        });
    }

    private void report(String what, boolean ok, Consumer<Boolean> done) {
        Log.i("BuddyMouse", what + " at " + x() + "," + y() + (ok ? " done" : " cancelled"));
        save();
        if (done != null) new Handler(Looper.getMainLooper()).post(() -> done.accept(ok));
    }

    private static Path point(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        return p;
    }

    private static GestureDescription tap(float x, float y, long at, long ms) {
        return new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(point(x, y), at, ms)).build();
    }

    static GestureDescription doubleTap(float x, float y) {
        return new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(point(x, y), 0, 40))
                .addStroke(new GestureDescription.StrokeDescription(point(x, y), 140, 40))
                .build();
    }

    /** Two gestures with the finger kept down between them: a drag and drop, not a fling. Never on the main thread. */
    static boolean dragBlocking(AccessibilityService svc, int x1, int y1, int x2, int y2, long holdMs, long moveMs) {
        GestureDescription.StrokeDescription hold =
                new GestureDescription.StrokeDescription(point(x1, y1), 0, holdMs, true);
        if (!dispatch(svc, new GestureDescription.Builder().addStroke(hold).build(), holdMs)) return false;
        Path path = point(x1, y1);
        path.lineTo(x2, y2);
        return dispatch(svc, new GestureDescription.Builder()
                .addStroke(hold.continueStroke(path, 0, moveMs, false)).build(), moveMs);
    }

    static boolean dispatch(AccessibilityService svc, GestureDescription g, long ms) {
        CountDownLatch done = new CountDownLatch(1);
        boolean[] ok = {false};
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            boolean sent = svc.dispatchGesture(g, new AccessibilityService.GestureResultCallback() {
                @Override
                public void onCompleted(GestureDescription d) {
                    ok[0] = true;
                    done.countDown();
                }

                @Override
                public void onCancelled(GestureDescription d) {
                    done.countDown();
                }
            }, null);
            if (!sent) done.countDown();
        });
        try {
            done.await(ms + 3000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ok[0];
    }
}
