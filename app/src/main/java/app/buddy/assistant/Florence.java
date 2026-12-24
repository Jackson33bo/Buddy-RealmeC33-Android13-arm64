package app.buddy.assistant;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The on-phone picture model: Florence-2 base (MIT), int8/q4 ONNX, run by {@link FlorenceCore}. The model is not in
 * the APK: the user downloads it once from Settings (about 265 MB, checked by SHA-256). Nothing is sent anywhere to
 * use it. Loaded on first use, freed when idle.
 */
final class Florence {
    private static final String TAG = "BuddyFlorence";
    private static final String BASE =
            "https://huggingface.co/onnx-community/Florence-2-base-ft/resolve/e88a44eaf3791a35eae0c5a47b3dbcd36e67eb6f/";
    static final int DOWNLOAD_MB = 265;
    /** Freed soon after answering; long enough for the next frame of a video. */
    private static final long IDLE_MS = 5_000;
    /** Phones with more RAM than this describe at full size. */
    private static final long BIG_PHONE = 6L << 30;

    /** {local name, path on the server, SHA-256} */
    static final String[][] FILES = {
            {FlorenceCore.VISION, "onnx/vision_encoder_q4.onnx",
                    "8f211dfc176996d14e24d551f8e02530de781dd8b30d9e7d35b69b7c2d0340ce"},
            {FlorenceCore.EMBED, "onnx/embed_tokens_int8.onnx",
                    "6b2258db1c8ee9b160576ccde3cd3814d83a2edaed0dd1c6ca9ff3c38fa62214"},
            {FlorenceCore.ENCODER, "onnx/encoder_model_int8.onnx",
                    "f4ad7a68f1fb875d3bcf735ea14a7021b7ba7e83baf7cf10289881b4ed6d9b85"},
            {FlorenceCore.DECODER, "onnx/decoder_model_merged_int8.onnx",
                    "f22f52f980c33df0efa15932c2f3db6d9d3595ce6387eca938b8cfe23dc4c641"},
            {FlorenceCore.TOKENIZER, "tokenizer.json",
                    "d69dcdb2323e124ac4f800cb9863ddccea0d7bb11e16125e8df3bd60f2f8aeac"},
    };

    private static final ScheduledExecutorService EXEC = Executors.newSingleThreadScheduledExecutor();
    private static final ExecutorService DOWNLOADS = Executors.newSingleThreadExecutor();
    private static FlorenceCore core; // only on EXEC
    private static ScheduledFuture<?> idle; // only on EXEC
    private static Bitmap lastPicture; // only on EXEC: a copy, to know the features still belong to it
    private static float[] lastFeatures; // only on EXEC
    private static volatile String progress; // null: no download going on
    private static volatile String lastError;

    private Florence() {}

    static File dir(Context c) {
        return new File(c.getNoBackupFilesDir(), "florence");
    }

    static boolean installed(Context c) {
        File d = dir(c);
        for (String[] f : FILES) if (!new File(d, f[0]).isFile()) return false;
        return true;
    }

    /** "vision_encoder_q4.onnx 40 MB" while downloading, else null. */
    static String progress() {
        return progress;
    }

    static String lastError() {
        return lastError;
    }

    /** Only from a button the user pressed (or the test screen): a large download. */
    static synchronized void download(Context c) {
        if (progress != null) return;
        progress = "0 MB";
        lastError = null;
        Context app = c.getApplicationContext();
        DOWNLOADS.execute(() -> {
            try {
                File d = dir(app);
                if (!d.isDirectory() && !d.mkdirs()) throw new IOException("can't create " + d);
                if (d.getUsableSpace() < (DOWNLOAD_MB + 100L) << 20) throw new IOException("not enough free storage");
                long done = 0;
                for (String[] f : FILES) {
                    File to = new File(d, f[0]);
                    if (!to.isFile()) fetch(BASE + f[1], f[2], to, done);
                    done += to.length();
                }
                Log.i(TAG, "model installed");
            } catch (Exception e) {
                Log.w(TAG, "download", e);
                lastError = String.valueOf(e.getMessage());
            } finally {
                progress = null;
            }
        });
    }

    private static void fetch(String url, String sha, File to, long before) throws Exception {
        File part = new File(to.getPath() + ".part");
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(20_000);
        con.setReadTimeout(60_000);
        try {
            if (con.getResponseCode() != 200) throw new IOException("HTTP " + con.getResponseCode() + " for " + to.getName());
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[1 << 16];
                long got = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    md.update(buf, 0, n);
                    got += n;
                    progress = ((before + got) >> 20) + " MB";
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b));
            if (!hex.toString().equals(sha)) throw new IOException("checksum mismatch for " + to.getName() + ": " + hex);
            if (!part.renameTo(to)) throw new IOException("can't write " + to);
        } finally {
            part.delete();
            con.disconnect();
        }
    }

    static void delete(Context c) {
        File d = dir(c);
        EXEC.execute(() -> {
            free();
            for (String[] f : FILES) new File(d, f[0]).delete();
        });
    }

    static final class Answer {
        final String text, error;

        Answer(String text, String error) {
            this.text = text;
            this.error = error;
        }
    }

    /** Asks the model about a picture; blocks (seconds): never on the main thread. */
    static Answer ask(Context c, Bitmap picture, String prompt, int maxTokens, long timeoutMs) {
        Context app = c.getApplicationContext();
        if (!installed(app)) return new Answer("", "the local vision model isn't downloaded");
        if (picture == null) return new Answer("", "no picture");
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        java.util.concurrent.Future<Answer> job = EXEC.submit(() -> {
            if (idle != null) idle.cancel(false);
            try {
                ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
                app.getSystemService(ActivityManager.class).getMemoryInfo(m);
                // Measured (desktop Java, same ONNX Runtime): about 630 MB at 768, 400 MB at 384. Locating needs 768:
                // the model gives positions on that grid.
                int side = prompt.startsWith("Locate ") || m.totalMem > BIG_PHONE ? 768 : 384;
                if (m.lowMemory || m.availMem < (side == 768 ? 750L : 500L) << 20) {
                    return new Answer("", "not enough free memory right now");
                }
                FlorenceCore.side = side;
                FlorenceCore.lean = true;
                FlorenceCore.staged = true; // picture half and text half are never loaded together
                if (core == null) {
                    core = new FlorenceCore(dir(app), Math.min(4, Runtime.getRuntime().availableProcessors()));
                }
                long start = System.currentTimeMillis();
                Bitmap square = Bitmap.createScaledBitmap(picture, side, side, true);
                if (lastPicture == null || !lastPicture.sameAs(square)) {
                    int[] px = new int[side * side];
                    square.getPixels(px, 0, side, 0, 0, side, side);
                    lastFeatures = core.see(px);
                    forgetPicture();
                    lastPicture = square.copy(Bitmap.Config.ARGB_8888, false);
                }
                if (square != picture) square.recycle();
                String text = core.ask(lastFeatures, prompt, maxTokens, deadline);
                Log.i(TAG, "answered in " + (System.currentTimeMillis() - start) + " ms: " + text);
                return new Answer(text, text.isEmpty() ? "the model gave no answer" : null);
            } catch (Throwable t) {
                Log.w(TAG, "ask", t);
                free();
                return new Answer("", String.valueOf(t.getMessage()));
            } finally {
                idle = EXEC.schedule(Florence::free, IDLE_MS, TimeUnit.MILLISECONDS);
            }
        });
        try {
            return job.get(timeoutMs + 20_000, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            job.cancel(false);
            return new Answer("", "the local model took too long");
        }
    }

    private static void forgetPicture() {
        if (lastPicture != null) lastPicture.recycle();
        lastPicture = null;
    }

    private static void free() {
        forgetPicture();
        lastFeatures = null;
        if (core != null) core.close();
        core = null;
    }

    static void release() {
        EXEC.execute(Florence::free);
    }
}
