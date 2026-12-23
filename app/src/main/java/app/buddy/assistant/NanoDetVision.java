package app.buddy.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/** NanoDet-Plus on NCNN (native/nanodet): names common objects (COCO classes) in a picture. Not scene understanding. */
final class NanoDetVision {
    private static final String TAG = "BuddyNanoDet";
    private static boolean tried, ready;

    private NanoDetVision() {}

    private static native boolean nativeInit(android.content.res.AssetManager assets);
    private static native String[] nativeDetect(Bitmap bitmap, float threshold, float nms);
    private static native void nativeRelease();

    /** "person (88%, centro)" items, or "" when nothing is found or the library is missing. Blocks. */
    static synchronized String describe(Context c, Bitmap bitmap) {
        if (!tried) {
            tried = true;
            try {
                System.loadLibrary("buddynanodet");
                ready = true;
            } catch (Throwable t) {
                Log.w(TAG, "not available", t);
            }
        }
        if (!ready || bitmap == null) return "";
        Bitmap argb = bitmap.getConfig() == Bitmap.Config.ARGB_8888 ? bitmap : bitmap.copy(Bitmap.Config.ARGB_8888, false);
        try {
            if (!nativeInit(c.getAssets())) return "";
            String[] found = nativeDetect(argb, 0.45f, 0.5f);
            if (found == null) return "";
            List<String> items = new ArrayList<>();
            for (String line : found) {
                String[] p = line.split("\\|");
                if (p.length < 6) continue;
                float cx = (Float.parseFloat(p[2]) + Float.parseFloat(p[4])) / 2f;
                float cy = (Float.parseFloat(p[3]) + Float.parseFloat(p[5])) / 2f;
                String x = cx < argb.getWidth() / 3f ? "izquierda" : cx > argb.getWidth() * 2 / 3f ? "derecha" : "centro";
                String y = cy < argb.getHeight() / 3f ? "arriba" : cy > argb.getHeight() * 2 / 3f ? "abajo" : "medio";
                items.add(p[0] + " (" + Math.round(Float.parseFloat(p[1]) * 100) + "%, " + y + "-" + x + ")");
                if (items.size() >= 8) break;
            }
            Log.i(TAG, "objects: " + items.size());
            return String.join("; ", items);
        } catch (Throwable t) {
            Log.w(TAG, "detect", t);
            return "";
        } finally {
            if (argb != bitmap) argb.recycle();
        }
    }

    static synchronized void release() {
        if (ready) nativeRelease();
    }
}
