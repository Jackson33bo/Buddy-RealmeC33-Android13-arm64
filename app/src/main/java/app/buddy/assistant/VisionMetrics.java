package app.buddy.assistant;

import android.os.SystemClock;

import java.util.concurrent.atomic.AtomicLong;

/** Lightweight runtime metrics for vision/automation pipeline. */
final class VisionMetrics {
    static final AtomicLong captures = new AtomicLong();
    static final AtomicLong capturesDiscarded = new AtomicLong();
    static final AtomicLong captureMsTotal = new AtomicLong();
    static final AtomicLong captureMsLast = new AtomicLong();

    static final AtomicLong visionRuns = new AtomicLong();
    static final AtomicLong visionMsTotal = new AtomicLong();
    static final AtomicLong visionMsLast = new AtomicLong();

    static final AtomicLong ocrRuns = new AtomicLong();
    static final AtomicLong ocrMsTotal = new AtomicLong();
    static final AtomicLong ocrMsLast = new AtomicLong();

    static final AtomicLong aiVisionRuns = new AtomicLong();
    static final AtomicLong aiVisionMsTotal = new AtomicLong();
    static final AtomicLong aiVisionMsLast = new AtomicLong();
    static final AtomicLong aiVisionErrors = new AtomicLong();

    static final AtomicLong cursorMoves = new AtomicLong();
    static final AtomicLong cursorMovesSkipped = new AtomicLong();

    static final AtomicLong actions = new AtomicLong();
    static final AtomicLong actionMsTotal = new AtomicLong();
    static final AtomicLong actionMsLast = new AtomicLong();

    private VisionMetrics() {}

    static void recordCapture(long ms, boolean discarded) {
        captures.incrementAndGet();
        if (discarded) capturesDiscarded.incrementAndGet();
        captureMsLast.set(ms);
        captureMsTotal.addAndGet(Math.max(0, ms));
    }

    static void recordVision(long ms) {
        visionRuns.incrementAndGet();
        visionMsLast.set(ms);
        visionMsTotal.addAndGet(Math.max(0, ms));
    }

    static void recordOcr(long ms) {
        ocrRuns.incrementAndGet();
        ocrMsLast.set(ms);
        ocrMsTotal.addAndGet(Math.max(0, ms));
    }

    static void recordAiVision(long ms, boolean ok) {
        aiVisionRuns.incrementAndGet();
        if (!ok) aiVisionErrors.incrementAndGet();
        aiVisionMsLast.set(ms);
        aiVisionMsTotal.addAndGet(Math.max(0, ms));
    }

    static void recordAction(long ms) {
        actions.incrementAndGet();
        actionMsLast.set(ms);
        actionMsTotal.addAndGet(Math.max(0, ms));
    }

    static String summary() {
        long c = captures.get();
        long cd = capturesDiscarded.get();
        long v = visionRuns.get();
        long o = ocrRuns.get();
        long a = aiVisionRuns.get();
        return "captures=" + c
                + " discarded=" + cd
                + " captureLastMs=" + captureMsLast.get()
                + " captureAvgMs=" + avg(captureMsTotal.get(), c)
                + " visionLastMs=" + visionMsLast.get()
                + " visionAvgMs=" + avg(visionMsTotal.get(), v)
                + " ocrLastMs=" + ocrMsLast.get()
                + " ocrAvgMs=" + avg(ocrMsTotal.get(), o)
                + " aiVisionLastMs=" + aiVisionMsLast.get()
                + " aiVisionAvgMs=" + avg(aiVisionMsTotal.get(), a)
                + " aiVisionErrors=" + aiVisionErrors.get()
                + " cursorMoves=" + cursorMoves.get()
                + " cursorSkipped=" + cursorMovesSkipped.get()
                + " actions=" + actions.get()
                + " actionLastMs=" + actionMsLast.get()
                + " actionAvgMs=" + avg(actionMsTotal.get(), actions.get());
    }

    private static long avg(long total, long count) {
        return count <= 0 ? 0 : (total / count);
    }

    static long now() {
        return SystemClock.elapsedRealtime();
    }
}
