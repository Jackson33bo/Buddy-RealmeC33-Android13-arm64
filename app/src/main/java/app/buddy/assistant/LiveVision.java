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
 * Continuous hybrid screen vision while Live mode is active.
 * Captures periodically through MediaProjection (visual) and combines with Accessibility context.
 * Uses cheap change detection to avoid sending unchanged frames to the AI.
 */
final class LiveVision {
    /** Capture cadence bounds while Live is active. */
    private static final long INTERVAL_MIN_MS = 450;
    private static final long INTERVAL_MAX_MS = 2200;
    /** Small enough for vision models and memory, large enough to read UI. */
    private static final int JPEG_QUALITY = 52;
    private static final long MIN_GAP_MS = 300;
    /** Minimum change score (0..255 avg abs diff over sampled bytes) to consider frame relevant. */
    private static final int CHANGE_THRESHOLD = 8;
    /** Force-refresh a frame for the AI at least this often, even if "unchanged". */
    private static final long FORCE_FRAME_MS = 12000;
    private static final long BACKOFF_BASE_MS = 800;
    private static final long BACKOFF_MAX_MS = 5000;

    private static final Object LOCK = new Object();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    private static boolean active;
    private static boolean capturing;
    private static boolean pending;
    private static boolean pendingPriority;
    private static long lastCaptureAt;
    private static long lastMeaningfulAt;
    private static File frameFile;
    private static int frameW;
    private static int frameH;
    private static long frameAt;
    private static byte[] lastSignature;
    private static volatile Context appCtx;
    private static long intervalMs = INTERVAL_MIN_MS;
    private static int failCount;
    private static long nextAllowedAt;

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Context app = app();
            if (app == null) return;
            capture(app, false);
        }
    };

    private LiveVision() {}

    static void start(Context c) {
        if (c == null) return;
        final Context app = c.getApplicationContext();
        if (!Prefs.visionEnabled(app)) {
            stop();
            return;
        }
        synchronized (LOCK) {
            if (active) return;
            active = true;
            appCtx = app;
            lastCaptureAt = 0;
            lastMeaningfulAt = 0;
            lastSignature = null;
            intervalMs = Math.max(INTERVAL_MIN_MS, DeviceProfile.visionMinIntervalMs());
            failCount = 0;
            nextAllowedAt = 0;
            pending = false;
            pendingPriority = false;
        }
        // Foreground service shows the required capture indicator and keeps MediaProjection alive.
        if (ScreenCapture.hasPermission() || ScreenCapture.hasSavedConsent() || ScreenCapture.wasGrantedBefore(app)) {
            try { CaptureService.start(app); } catch (Exception ignored) {}
        }
        try { ScreenCapture.ensureStarted(app); } catch (Exception ignored) {}
        schedule(250);
        CodexLive.log("live vision: started");
    }

    static void stop() {
        Context app;
        synchronized (LOCK) {
            if (!active) return;
            active = false;
            capturing = false;
            pending = false;
            pendingPriority = false;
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

    /** Latest meaningful captured frame as a file path (JPEG), or null if none yet / not active. */
    static String latestFramePath() {
        synchronized (LOCK) {
            if (!active || frameFile == null || !frameFile.isFile() || frameFile.length() <= 0) return null;
            return frameFile.getAbsolutePath();
        }
    }

    /** A short hybrid-vision description for the model, including screen size for coordinate mapping. */
    static String describe() {
        synchronized (LOCK) {
            if (!active) return null;
            int sw = ScreenCapture.width();
            int sh = ScreenCapture.height();
            if (sw <= 0 || sh <= 0) { sw = frameW; sh = frameH; }
            String size = (sw > 0 && sh > 0) ? (sw + "x" + sh + " px") : "unknown size";
            long age = frameAt > 0 ? Math.max(0, SystemClock.elapsedRealtime() - frameAt) : -1;
            String acc = accessibilityContext();
            StringBuilder b = new StringBuilder();
            b.append("Live hybrid vision is active (real screen ").append(size).append(").");
            b.append(" Source A: periodic MediaProjection capture (adaptive interval, analyzed only when visual changes are relevant).");
            b.append(" Source B: AccessibilityService (real-time UI tree/events; use read_screen/tools for precise elements).");
            if (age >= 0) b.append(" Latest visual frame age: ").append(age).append(" ms.");
            if (!acc.isEmpty()) b.append(" Accessibility focus: ").append(acc).append(".");
            Context c = app();
            VisionMemory.Snapshot snap = VisionMemory.get();
            if (snap.hasDescription()) {
                int max = c != null ? Prefs.visionMaxChars(c) : 1800;
                b.append("\n\n").append(VisionMemory.promptBlock(max));
            } else {
                b.append(" Vision engine has no textual description yet; use read_screen for UI details or screenshot for raw image.");
            }
            b.append("\nUse both sources together: vision for canvas/games/graphics/animations; accessibility for actionable UI.");
            b.append(" To interact, use phone tools with real screen coordinates (tap/swipe/etc) and keep the cursor/actions on real targets.");
            b.append("\nVision metrics: ").append(VisionMetrics.summary());
            b.append("\nDevice: ").append(DeviceProfile.summary(c != null ? c : app()));
            return b.toString();
        }
    }

    /** Normal nudge (non-forced). Used for routine refresh, never for "any screen changed". */
    static void poke() {
        poke(false);
    }

    /** Priority nudge (explicit user/agent request). */
    static void pokePriority() {
        poke(true);
    }

    static void poke(boolean priority) {
        synchronized (LOCK) {
            if (!active) return;
            pendingPriority = pendingPriority || priority;
        }
        schedule(priority ? 0 : 120);
    }

    static String metrics() {
        return VisionMetrics.summary();
    }

    private static Context app() {
        synchronized (LOCK) { return appCtx; }
    }

    private static void schedule(long delay) {
        main.removeCallbacks(tick);
        main.postDelayed(tick, Math.max(0, delay));
    }

    private static void scheduleNext() {
        long delay;
        synchronized (LOCK) {
            if (!active) return;
            long now = SystemClock.elapsedRealtime();
            delay = Math.max(intervalMs, nextAllowedAt > now ? (nextAllowedAt - now) : 0);
        }
        main.postDelayed(tick, delay);
    }

    private static void capture(final Context app, final boolean priorityNow) {
        final long now = SystemClock.elapsedRealtime();
        final boolean priority;
        synchronized (LOCK) {
            if (!active) return;
            priority = priorityNow || pendingPriority;
            if (capturing) {
                // Latest-frame-wins: keep one pending request, do not stack captures.
                pending = true;
                pendingPriority = priority;
                return;
            }
            if (now < nextAllowedAt) {
                schedule(nextAllowedAt - now);
                return;
            }
            if (!priority && now - lastCaptureAt < MIN_GAP_MS) {
                scheduleNext();
                return;
            }
            capturing = true;
            pending = false;
            pendingPriority = false;
            lastCaptureAt = now;
        }
        io.execute(() -> {
            boolean changed = false;
            boolean force = priority;
            boolean ok = false;
            long t0 = VisionMetrics.now();
            try {
                if (!ScreenCapture.hasPermission()) ScreenCapture.ensureStarted(app);
                if (!ScreenCapture.hasPermission()) {
                    backoff("no screen capture permission");
                    return;
                }
                int maxShort = DeviceProfile.visionMaxShortPx(app);
                byte[] jpg = ScreenCapture.captureJpeg(JPEG_QUALITY, maxShort);
                if (jpg == null || jpg.length == 0) {
                    backoff("empty capture");
                    return;
                }

                byte[] sig = signature(jpg);
                synchronized (LOCK) {
                    changed = isChangedLocked(sig);
                    force = force || (now - lastMeaningfulAt) > FORCE_FRAME_MS || frameFile == null;
                }
                if (!changed && !force) {
                    // No relevant visual change: don't update frame sent to AI, but back off interval.
                    VisionMetrics.recordCapture(VisionMetrics.now() - t0, true);
                    synchronized (LOCK) {
                        intervalMs = Math.min(INTERVAL_MAX_MS, intervalMs + 200);
                        failCount = 0;
                        nextAllowedAt = 0;
                    }
                    ok = true;
                    return;
                }

                File dir = new File(app.getCacheDir(), "live_vision");
                if (!dir.isDirectory()) dir.mkdirs();
                File f = new File(dir, "frame.jpg");
                FileOutputStream out = new FileOutputStream(f, false);
                try { out.write(jpg); } finally { try { out.close(); } catch (Exception ignored) {} }
                int sw;
                int sh;
                synchronized (LOCK) {
                    frameFile = f;
                    frameW = ScreenCapture.width();
                    frameH = ScreenCapture.height();
                    frameAt = SystemClock.elapsedRealtime();
                    lastSignature = sig;
                    if (changed || force) lastMeaningfulAt = frameAt;
                    sw = frameW;
                    sh = frameH;
                    intervalMs = INTERVAL_MIN_MS; // visual activity: stay responsive
                    failCount = 0;
                    nextAllowedAt = 0;
                }
                VisionMetrics.recordCapture(VisionMetrics.now() - t0, false);
                ok = true;
                if (Prefs.visionEnabled(app)) {
                    VisionEngine.submit(app, jpg, sw, sh, force || changed);
                } else {
                    VisionMemory.clear();
                }
            } catch (Throwable t) {
                backoff(String.valueOf(t));
                try { CodexLive.log("live vision: capture failed: " + t); } catch (Exception ignored) {}
            } finally {
                if (!ok) {
                    try { VisionMetrics.recordCapture(VisionMetrics.now() - t0, true); } catch (Exception ignored) {}
                }
                boolean runPending;
                boolean runPriority;
                synchronized (LOCK) {
                    capturing = false;
                    runPending = pending && active;
                    runPriority = pendingPriority;
                    pending = false;
                    pendingPriority = false;
                }
                if (runPending) {
                    schedule(runPriority ? 0 : 80);
                } else {
                    scheduleNext();
                }
            }
        });
    }

    private static void backoff(String reason) {
        synchronized (LOCK) {
            failCount = Math.min(10, failCount + 1);
            long backoff = Math.min(BACKOFF_MAX_MS, BACKOFF_BASE_MS * (1L << Math.min(4, Math.max(0, failCount - 1))));
            nextAllowedAt = SystemClock.elapsedRealtime() + backoff;
            intervalMs = Math.min(INTERVAL_MAX_MS, Math.max(intervalMs, 1000));
        }
        try { CodexLive.log("live vision: backoff " + reason); } catch (Exception ignored) {}
    }

    private static boolean isChangedLocked(byte[] sig) {
        if (sig == null) return true;
        if (lastSignature == null || lastSignature.length != sig.length) return true;
        long diff = 0;
        for (int i = 0; i < sig.length; i++) {
            int a = lastSignature[i] & 0xff;
            int b = sig[i] & 0xff;
            diff += Math.abs(a - b);
        }
        int avg = (int) (diff / Math.max(1, sig.length));
        return avg >= CHANGE_THRESHOLD;
    }

    /** Small sampled signature for cheap change detection (not a cryptographic hash). */
    private static byte[] signature(byte[] jpg) {
        if (jpg == null || jpg.length == 0) return null;
        final int n = 96;
        byte[] sig = new byte[n + 4];
        int len = jpg.length;
        sig[0] = (byte) (len & 0xff);
        sig[1] = (byte) ((len >>> 8) & 0xff);
        sig[2] = (byte) ((len >>> 16) & 0xff);
        sig[3] = (byte) ((len >>> 24) & 0xff);
        for (int i = 0; i < n; i++) {
            int idx = (int) ((long) i * (len - 1) / Math.max(1, n - 1));
            sig[i + 4] = jpg[idx];
        }
        return sig;
    }

    /** Lightweight accessibility context (no heavy dump) to combine with visual capture. */
    private static String accessibilityContext() {
        try {
            BuddyService svc = BuddyService.get();
            if (svc == null) return "";
            android.view.accessibility.AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            if (root == null) return "";
            try {
                CharSequence pkg = root.getPackageName();
                CharSequence cls = root.getClassName();
                String p = pkg == null ? "" : pkg.toString();
                String c = cls == null ? "" : cls.toString();
                if (p.isEmpty() && c.isEmpty()) return "";
                if (c.isEmpty()) return p;
                if (p.isEmpty()) return c;
                return p + " / " + c;
            } finally {
                try { root.recycle(); } catch (Exception ignored) {}
            }
        } catch (Throwable ignored) {
            return "";
        }
    }
}
