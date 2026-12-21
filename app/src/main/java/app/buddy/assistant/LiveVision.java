package app.buddy.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Continuous screen vision while Live mode is active (Gemini Live-style screen sharing).
 * Periodically captures the screen through the existing MediaProjection/ScreenCapture path,
 * keeps the latest frame for the live agent, and stops when Live mode ends.
 */
final class LiveVision {
    /** Capture cadence. Balanced for battery/RAM on Android 13 / Realme C33. */
    private static final long INTERVAL_MS = 3000;
    /** Small enough for vision models and memory, large enough to read UI. */
    private static final int MAX_SHORT = 720;
    private static final int JPEG_QUALITY = 60;
    private static final long MIN_GAP_MS = 1200;

    private static final Object LOCK = new Object();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    private static boolean active;
    private static boolean capturing;
    private static long lastCaptureAt;
    private static File frameFile;
    private static int frameW;
    private static int frameH;
    private static long frameAt;

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Context app = app();
            if (app == null) return;
            capture(app);
        }
    };

    private static volatile Context appCtx;

    private LiveVision() {}

    static void start(Context c) {
        if (c == null) return;
        final Context app = c.getApplicationContext();
        synchronized (LOCK) {
            if (active) return;
            active = true;
            appCtx = app;
            lastCaptureAt = 0;
        }
        // Foreground service shows the required capture indicator and keeps MediaProjection alive.
        if (ScreenCapture.hasPermission() || ScreenCapture.hasSavedConsent() || ScreenCapture.wasGrantedBefore(app)) {
            try { CaptureService.start(app); } catch (Exception ignored) {}
        }
        try { ScreenCapture.ensureStarted(app); } catch (Exception ignored) {}
        schedule(400);
        CodexLive.log("live vision: started");
    }

    static void stop() {
        Context app;
        synchronized (LOCK) {
            if (!active) return;
            active = false;
            capturing = false;
            app = appCtx;
            appCtx = null;
        }
        main.removeCallbacks(tick);
        // Stop the continuous capture loop and capture indicator when leaving Live mode.
        if (app != null) {
            try { CaptureService.stop(app); } catch (Exception ignored) {}
        }
        CodexLive.log("live vision: stopped");
    }

    static boolean active() {
        synchronized (LOCK) { return active; }
    }

    /** Latest captured frame as a file path (JPEG), or null if none yet / not active. */
    static String latestFramePath() {
        synchronized (LOCK) {
            if (!active || frameFile == null || !frameFile.isFile() || frameFile.length() <= 0) return null;
            return frameFile.getAbsolutePath();
        }
    }

    /** A short description for the model, including screen size for coordinate mapping. */
    static String describe() {
        synchronized (LOCK) {
            if (!active) return null;
            int sw = ScreenCapture.width();
            int sh = ScreenCapture.height();
            if (sw <= 0 || sh <= 0) { sw = frameW; sh = frameH; }
            if (sw <= 0 || sh <= 0) return "Live screen share is active.";
            long age = frameAt > 0 ? Math.max(0, SystemClock.elapsedRealtime() - frameAt) : -1;
            return "Live screen share is active (real screen " + sw + "x" + sh + " px)."
                    + " The attached image is the latest periodic screen capture"
                    + (age >= 0 ? (" from " + age + " ms ago") : "")
                    + ". Use it to understand visual content (canvas/games/graphics/animations) that accessibility may not expose."
                    + " To interact, use phone tools with real screen coordinates (tap/swipe/etc) and prefer read_screen for accessibility trees when possible.";
        }
    }

    static void poke() {
        synchronized (LOCK) { if (!active) return; }
        schedule(0);
    }

    private static Context app() {
        synchronized (LOCK) { return appCtx; }
    }

    private static void schedule(long delay) {
        main.removeCallbacks(tick);
        main.postDelayed(tick, Math.max(0, delay));
    }

    private static void scheduleNext() {
        synchronized (LOCK) {
            if (!active) return;
        }
        main.postDelayed(tick, INTERVAL_MS);
    }

    private static void capture(final Context app) {
        final long now = SystemClock.elapsedRealtime();
        synchronized (LOCK) {
            if (!active || capturing) {
                if (active) scheduleNext();
                return;
            }
            if (now - lastCaptureAt < MIN_GAP_MS) {
                scheduleNext();
                return;
            }
            capturing = true;
            lastCaptureAt = now;
        }
        io.execute(() -> {
            try {
                if (!ScreenCapture.hasPermission()) ScreenCapture.ensureStarted(app);
                if (!ScreenCapture.hasPermission()) return;
                byte[] jpg = ScreenCapture.captureJpeg(JPEG_QUALITY, MAX_SHORT);
                if (jpg == null || jpg.length == 0) return;
                File dir = new File(app.getCacheDir(), "live_vision");
                if (!dir.isDirectory()) dir.mkdirs();
                File f = new File(dir, "frame.jpg");
                FileOutputStream out = new FileOutputStream(f, false);
                try { out.write(jpg); } finally { try { out.close(); } catch (Exception ignored) {} }
                synchronized (LOCK) {
                    frameFile = f;
                    frameW = ScreenCapture.width();
                    frameH = ScreenCapture.height();
                    frameAt = SystemClock.elapsedRealtime();
                }
            } catch (Throwable t) {
                try { CodexLive.log("live vision: capture failed: " + t); } catch (Exception ignored) {}
            } finally {
                synchronized (LOCK) { capturing = false; }
                scheduleNext();
            }
        });
    }
}
