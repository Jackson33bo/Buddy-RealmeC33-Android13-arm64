package app.buddy.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;

/** Optional on-device NanoDet-Plus object detector. */
final class NanoDetVision {
    private static volatile boolean loaded;
    private static volatile boolean unavailable;
    private static long lastAttemptAt;
    private static final Object LOCK = new Object();
    private NanoDetVision() {}

    private static boolean ensureLoaded(Context context) {
        if (loaded) return true;
        if (unavailable) return false;
        synchronized (LOCK) {
            if (loaded) return true;
            if (unavailable) return false;
            try {
                System.loadLibrary("buddynanodet");
                if (!nativeInit(context.getAssets())) throw new IllegalStateException("NanoDet model could not be loaded");
                loaded = true;
                return true;
            } catch (Throwable t) {
                unavailable = true;
                try { CodexLive.log("nanodet: unavailable: " + t); } catch (Exception ignored) {}
                return false;
            }
        }
    }

    static String describe(Context context, byte[] jpeg) {
        if (context == null || jpeg == null || jpeg.length == 0 || !ensureLoaded(context)) return "";
        long now = SystemClock.elapsedRealtime();
        synchronized (LOCK) {
            if (now - lastAttemptAt < 2200L) return "";
            lastAttemptAt = now;
        }
        Bitmap bitmap = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
            int sample = 1;
            int largest = Math.max(bounds.outWidth, bounds.outHeight);
            while (largest / sample > 960) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            options.inSampleSize = sample;
            bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
            if (bitmap == null) return "";
            String[] detections = nativeDetect(bitmap, 0.38f, 0.50f);
            if (detections == null || detections.length == 0) return "";
            List<String> items = new ArrayList<>();
            for (String item : detections) {
                if (item == null || item.trim().isEmpty()) continue;
                String[] p = item.split("\\|");
                if (p.length < 6) continue;
                float score = Float.parseFloat(p[1]);
                float cx = (Float.parseFloat(p[2]) + Float.parseFloat(p[4])) / 2f;
                float cy = (Float.parseFloat(p[3]) + Float.parseFloat(p[5])) / 2f;
                String horizontal = cx < bitmap.getWidth() * 0.34f ? "izquierda"
                        : (cx > bitmap.getWidth() * 0.66f ? "derecha" : "centro");
                String vertical = cy < bitmap.getHeight() * 0.34f ? "arriba"
                        : (cy > bitmap.getHeight() * 0.66f ? "abajo" : "medio");
                items.add(p[0] + " (" + Math.round(score * 100f) + "%, " + vertical + "-" + horizontal + ")");
                if (items.size() >= 8) break;
            }
            if (items.isEmpty()) return "";
            StringBuilder out = new StringBuilder("Objetos reconocidos localmente por NanoDet-Plus: ");
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) out.append("; ");
                out.append(items.get(i));
            }
            return out.toString();
        } catch (Throwable t) {
            try { CodexLive.log("nanodet: inference error: " + t); } catch (Exception ignored) {}
            return "";
        } finally {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private static native boolean nativeInit(android.content.res.AssetManager assets);
    private static native String[] nativeDetect(Bitmap bitmap, float threshold, float nmsThreshold);
}
