package app.buddy.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Buddy Vision: texts, buttons and icons on the screen with their coordinates, found on the phone by OpenCV and
 * Tesseract's classic (non-neural) engine (native/vision). The engine is loaded on first use and freed when idle.
 */
final class BuddyVision {
    private static final String TAG = "BuddyVision";
    // Avoid paying Tesseract's cold-start cost between nearby scans. onTrimMemory/release still frees it immediately.
    private static final long IDLE_MS = 120_000;

    static final class Item {
        final String type, text; // type: text, button, icon
        final int x, y, w, h, conf;

        Item(String type, String text, int x, int y, int w, int h, int conf) {
            this.type = type;
            this.text = text;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.conf = conf;
        }

        int cx() { return x + w / 2; }

        int cy() { return y + h / 2; }
    }

    static final class Result {
        final List<Item> items = new ArrayList<>();
        int width, height;
        long ms;
        String error; // null when it worked

        int count(String type) {
            int n = 0;
            for (Item i : items) if (i.type.equals(type)) n++;
            return n;
        }
    }

    private static final ScheduledExecutorService EXEC = Executors.newSingleThreadScheduledExecutor();
    private static long handle; // only on EXEC
    private static ScheduledFuture<?> idle; // only on EXEC
    private static Boolean library;

    // A very short exact-frame cache avoids repeating OCR/OpenCV when the agent asks twice about an unchanged screen.
    // It never replaces recognition for a changed frame and expires quickly to keep interactions fresh.
    private static final long SCREEN_CACHE_MS = 400;
    private static final int CACHE_W = 256, CACHE_H = 512;
    private static long cachedHash;
    private static long cachedAt;
    private static Result cachedScreen;

    private BuddyVision() {}

    private static native long nativeInit(String dataDir, String languages);

    private static native byte[] nativeAnalyze(long handle, Bitmap bitmap, boolean shapes);

    private static native void nativeRelease(long handle);

    private static synchronized boolean load() {
        if (library == null) {
            try {
                System.loadLibrary("buddyvision");
                library = true;
            } catch (UnsatisfiedLinkError e) {
                Log.w(TAG, "native library missing", e);
                library = false;
            }
        }
        return library;
    }

    /** Looks at one image. Blocks (a second or a few): never on the main thread. */
    static Result analyze(Context c, Bitmap bitmap, boolean shapes) {
        final Context app = c.getApplicationContext();
        try {
            return EXEC.submit(() -> run(app, bitmap, shapes)).get(90, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w(TAG, "analyze", e);
            Result r = new Result();
            r.error = String.valueOf(e.getMessage());
            return r;
        }
    }

    private static Result run(Context app, Bitmap bitmap, boolean shapes) throws Exception {
        Result r = new Result();
        r.width = bitmap.getWidth();
        r.height = bitmap.getHeight();
        if (!load()) {
            r.error = "Buddy Vision's native library is not in this build";
            return r;
        }
        ready(app);
        if (handle == 0) {
            r.error = "Tesseract's language data could not be loaded";
            return r;
        }
        long start = SystemClock.elapsedRealtime();
        byte[] json = nativeAnalyze(handle, bitmap, shapes);
        r.ms = SystemClock.elapsedRealtime() - start;
        idle = EXEC.schedule(BuddyVision::free, IDLE_MS, TimeUnit.MILLISECONDS);
        if (json == null) {
            r.error = "the image could not be analyzed";
            return r;
        }
        JSONArray a = new JSONObject(new String(json, StandardCharsets.UTF_8)).getJSONArray("elements");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            r.items.add(new Item(o.getString("type"), o.getString("text"), o.getInt("x"), o.getInt("y"),
                    o.getInt("w"), o.getInt("h"), o.getInt("conf")));
        }
        return r;
    }

    /** On EXEC: the engine in memory (reading its language data takes seconds on a slow phone), and not freed yet. */
    private static void ready(Context app) throws java.io.IOException {
        if (idle != null) idle.cancel(false);
        if (handle == 0) handle = nativeInit(data(app).getAbsolutePath(), languages());
    }

    /** A look is likely to be needed in a moment: what it needs is got ready meanwhile. */
    static void warm(Context c) {
        final Context app = c.getApplicationContext();
        EXEC.execute(() -> {
            try {
                if (!load()) return;
                ready(app);
                idle = EXEC.schedule(BuddyVision::free, IDLE_MS, TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                Log.w(TAG, "warm", e);
            }
        });
    }

    private static void free() {
        if (handle != 0) nativeRelease(handle);
        handle = 0;
    }

    /** Frees the engine's memory now (the system is short of it, or the service ends). */
    static void release() {
        EXEC.execute(BuddyVision::free);
    }

    /** The phone's language first. */
    private static String languages() {
        return "es".equals(java.util.Locale.getDefault().getLanguage()) ? "spa+eng" : "eng+spa";
    }

    /** The language data, copied out of the APK once per version (Tesseract reads files). */
    private static File data(Context c) throws java.io.IOException {
        File dir = new File(c.getNoBackupFilesDir(), "tessdata-" + BuildInfo.VERSION_CODE);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("can't create " + dir);
        for (String lang : new String[]{"spa", "eng"}) {
            File to = new File(dir, lang + ".traineddata");
            if (to.isFile()) continue;
            File part = new File(dir, lang + ".part");
            try (InputStream in = c.getAssets().open("tessdata/" + lang + ".traineddata");
                 OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (!part.renameTo(to)) throw new java.io.IOException("can't write " + to);
        }
        return dir;
    }

    /**
     * What is on the phone's screen now, in screen pixels. Buddy's own bubble and panel step aside for the picture;
     * what the cursor covers is left out. Blocks: never on the main thread.
     */
    static Result scanScreen(BuddyService svc) {
        // Not the class monitor: the engine's thread needs that one in load() while this waits for it (deadlock).
        synchronized (SCAN_LOCK) { return scanLocked(svc); }
    }

    private static final Object SCAN_LOCK = new Object();

    private static Result scanLocked(BuddyService svc) {
        Result none = new Result();
        if (!ScreenCapture.hasPermission()) {
            none.error = "screen capture is not connected: the user has to press CONNECT or RECONNECT in Buddy's panel";
            return none;
        }
        Bitmap shot;
        svc.setOverlaysAside(true);
        try {
            shot = ScreenCapture.grab();
        } finally {
            svc.setOverlaysAside(false);
        }
        if (shot == null) {
            none.error = "no picture of the screen arrived";
            return none;
        }
        final int shotW = shot.getWidth(), shotH = shot.getHeight();
        Result r;
        long frameHash = frameHash(shot);
        long now = SystemClock.elapsedRealtime();
        if (cachedScreen != null && cachedHash == frameHash && now - cachedAt <= SCREEN_CACHE_MS
                && cachedScreen.width == shotW && cachedScreen.height == shotH && cachedScreen.error == null) {
            r = copyResult(cachedScreen);
            r.ms = 0;
            Log.d(TAG, "unchanged frame: reused vision result");
        } else {
            r = analyze(svc, shot, true);
            if (r.error == null) {
                cachedHash = frameHash;
                cachedAt = SystemClock.elapsedRealtime();
                cachedScreen = copyResult(r);
            }
        }
        shot.recycle();
        if (r.error != null) return r;
        Rect screen = svc.getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();
        Rect cursor = svc.cursor() == null ? null : svc.cursor().bounds();
        Result out = new Result();
        out.width = screen.width();
        out.height = screen.height();
        out.ms = r.ms;
        float sx = (float) screen.width() / r.width, sy = (float) screen.height() / r.height;
        for (Item i : r.items) {
            Item s = new Item(i.type, i.text, Math.round(i.x * sx), Math.round(i.y * sy),
                    Math.round(i.w * sx), Math.round(i.h * sy), i.conf);
            if (cursor != null && "icon".equals(s.type) && cursor.contains(s.cx(), s.cy())) continue;
            out.items.add(s);
        }
        Log.i(TAG, "screen: " + out.count("text") + " texts, " + out.count("button") + " buttons, "
                + out.count("icon") + " icons in " + out.ms + " ms, capture " + shotW + "x" + shotH);
        return out;
    }


    /** Hash a compact nearest-neighbour thumbnail; full OCR is still run whenever any sampled pixel changes. */
    private static long frameHash(Bitmap source) {
        Bitmap thumb = Bitmap.createScaledBitmap(source, CACHE_W, CACHE_H, false);
        int[] pixels = new int[CACHE_W * CACHE_H];
        try {
            thumb.getPixels(pixels, 0, CACHE_W, 0, 0, CACHE_W, CACHE_H);
        } finally {
            if (thumb != source) thumb.recycle();
        }
        long hash = 0xcbf29ce484222325L;
        for (int pixel : pixels) {
            hash ^= pixel;
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    private static Result copyResult(Result source) {
        Result copy = new Result();
        copy.width = source.width;
        copy.height = source.height;
        copy.ms = source.ms;
        copy.error = source.error;
        for (Item item : source.items) copy.items.add(new Item(item.type, item.text, item.x, item.y, item.w, item.h, item.conf));
        return copy;
    }

    /** The result as lines for an agent: kind, label, center and box, in screen pixels. */
    static String describe(Result r) {
        if (r.error != null) return "Buddy Vision: " + r.error + ".";
        StringBuilder b = new StringBuilder("Screen " + r.width + "x" + r.height + " px (OpenCV + Tesseract, no AI; "
                + "text may have reading errors). One element per line: kind \"label\" center=(x,y) box=[x,y,w,h]\n");
        for (Item i : r.items) {
            b.append(i.type);
            if (!i.text.isEmpty()) b.append(" \"").append(Untrusted.line(i.text)).append('"');
            b.append(" center=(").append(i.cx()).append(',').append(i.cy()).append(") box=[").append(i.x).append(',')
                    .append(i.y).append(',').append(i.w).append(',').append(i.h).append("]\n");
        }
        return b.toString();
    }

    /** Just the text of a picture, in reading order (for VisionEngine). */
    static String text(Context c, Bitmap bitmap) {
        Bitmap argb = bitmap.getConfig() == Bitmap.Config.ARGB_8888 ? bitmap : bitmap.copy(Bitmap.Config.ARGB_8888, false);
        Result r = analyze(c, argb, false);
        if (argb != bitmap) argb.recycle();
        StringBuilder b = new StringBuilder();
        for (Item i : r.items) b.append(i.text).append(' ');
        return b.toString().trim();
    }
}
