package app.buddy.assistant;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.WindowManager;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Screen capture via MediaProjection, held by {@link CaptureService}. Android can end a projection at any time (its
 * status bar chip, another app taking over, the process dying): the state then says DISCONNECTED, and only a new
 * consent from the user ({@link CaptureConsentActivity}, the RECONNECT button) brings it back.
 *
 * Battery and memory: while nobody asks for frames, the virtual display has no surface (nothing is rendered) and the
 * last frame is freed.
 */
final class ScreenCapture {
    enum State { OFF, CONNECTING, CONNECTED, DISCONNECTED }

    private static final String TAG = "BuddyCapture";
    private static final String PREF = "screen_capture";
    private static final String KEY_CONSENT = "consent";
    /** The user wants capture on: after a restart of the process it reads DISCONNECTED rather than OFF. */
    private static final String KEY_WANTED = "wanted";
    private static final long IDLE_MS = 10_000;
    /** Longest short side captured (keeps memory sane on a 4 GB phone). */
    private static final int MAX_SHORT = 1080;

    private static final Object LOCK = new Object();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    private static State state = State.OFF;
    private static MediaProjection projection;
    private static VirtualDisplay virtualDisplay;
    private static ImageReader reader;
    private static boolean attached;
    private static Bitmap frame; // the latest frame, padded to the reader's row stride
    private static int width, height, density;
    private static int resultCode;
    private static Intent resultData; // a consent not used yet
    private static boolean held; // connected by the user from the panel: Live mode ending leaves it on

    private ScreenCapture() {}

    // ------------------------------------------------------------ state

    static State state() {
        synchronized (LOCK) { return state; }
    }

    static void listen(Runnable r) {
        listeners.addIfAbsent(r);
    }

    static void unlisten(Runnable r) {
        listeners.remove(r);
    }

    private static void setState(State s) {
        synchronized (LOCK) {
            if (state == s) return;
            state = s;
        }
        Log.i(TAG, "state " + s);
        for (Runnable r : listeners) main.post(r);
    }

    static boolean hasPermission() {
        synchronized (LOCK) { return projection != null && reader != null; }
    }

    /** Connected, or a consent is on its way to becoming a connection. */
    static boolean hasSavedConsent() {
        synchronized (LOCK) { return projection != null || resultData != null; }
    }

    static boolean wasGrantedBefore(Context c) {
        return prefs(c).getBoolean(KEY_CONSENT, false);
    }

    static boolean wanted(Context c) {
        return prefs(c).getBoolean(KEY_WANTED, false);
    }

    static boolean held() {
        synchronized (LOCK) { return held; }
    }

    static void hold() {
        synchronized (LOCK) { held = true; }
    }

    /** The process or the service came back without a consent although the user had capture on. */
    static void noticeLost(Context c) {
        if (wanted(c) && !hasSavedConsent()) setState(State.DISCONNECTED);
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ connect

    static void request(Activity a, int requestCode) {
        MediaProjectionManager mpm = a.getSystemService(MediaProjectionManager.class);
        if (mpm == null) return;
        a.startActivityForResult(mpm.createScreenCaptureIntent(), requestCode);
    }

    /** Keeps the consent and starts the foreground service: Android only gives a projection to a running one. */
    static void onPermissionResult(Context c, int code, Intent data) {
        if (code != Activity.RESULT_OK || data == null) {
            if (!hasPermission()) noticeLost(c);
            return;
        }
        stopProjection();
        synchronized (LOCK) {
            resultCode = code;
            resultData = (Intent) data.clone();
        }
        prefs(c).edit().putBoolean(KEY_CONSENT, true).putBoolean(KEY_WANTED, true).apply();
        setState(State.CONNECTING);
        CaptureService.start(c.getApplicationContext());
    }

    /** True when connected, connecting with a consent not used yet if there is one. Call with the service running. */
    static boolean ensureStarted(Context c) {
        synchronized (LOCK) {
            if (projection != null && reader != null) return true;
            if (resultData == null) return false;
        }
        startProjection(c.getApplicationContext());
        return hasPermission();
    }

    private static void startProjection(Context app) {
        MediaProjectionManager mpm = app.getSystemService(MediaProjectionManager.class);
        Intent data;
        int code;
        synchronized (LOCK) {
            data = resultData;
            code = resultCode;
        }
        if (mpm == null || data == null) return;
        final MediaProjection p;
        try {
            p = mpm.getMediaProjection(code, data);
        } catch (SecurityException e) {
            // the foreground service isn't up yet: the consent stays for CaptureService to use
            Log.i(TAG, "projection needs the service first: " + e.getMessage());
            return;
        } catch (Exception e) {
            synchronized (LOCK) { resultData = null; }
            Log.w(TAG, "no projection", e);
            setState(State.DISCONNECTED);
            return;
        }
        synchronized (LOCK) { resultData = null; } // a consent makes one projection
        if (p == null) {
            setState(State.DISCONNECTED);
            return;
        }
        int[] size = captureSize(app);
        int dpi = app.getResources().getConfiguration().densityDpi;
        ImageReader ir = ImageReader.newInstance(size[0], size[1], PixelFormat.RGBA_8888, 2);
        try {
            p.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { lost(p); }
            }, main);
            VirtualDisplay vd = p.createVirtualDisplay("buddy-capture", size[0], size[1], dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir.getSurface(), new VirtualDisplay.Callback() {
                        @Override public void onStopped() { lost(p); }
                    }, main);
            synchronized (LOCK) {
                projection = p;
                virtualDisplay = vd;
                reader = ir;
                attached = true;
                width = size[0];
                height = size[1];
                density = dpi;
            }
            setState(State.CONNECTED);
            armIdle();
        } catch (Exception e) {
            Log.w(TAG, "no virtual display", e);
            try { ir.close(); } catch (Exception ignored) {}
            try { p.stop(); } catch (Exception ignored) {}
            setState(State.DISCONNECTED);
        }
    }

    /** Android ended this projection. */
    private static void lost(MediaProjection p) {
        synchronized (LOCK) {
            if (projection != p) return; // one Buddy stopped itself, or an older one
        }
        stopProjection();
        setState(State.DISCONNECTED);
    }

    /** The user (or Buddy for the user) turns capture off: not a disconnection. */
    static void stop(Context c) {
        prefs(c).edit().putBoolean(KEY_WANTED, false).apply();
        stop();
    }

    static void stop() {
        stopProjection();
        synchronized (LOCK) {
            resultData = null;
            held = false;
        }
        setState(State.OFF);
    }

    private static void stopProjection() {
        VirtualDisplay vd;
        ImageReader ir;
        MediaProjection p;
        synchronized (LOCK) {
            vd = virtualDisplay;
            ir = reader;
            p = projection;
            virtualDisplay = null;
            reader = null;
            projection = null;
            frame = null;
            attached = false;
        }
        main.removeCallbacks(idle);
        if (vd != null) try { vd.release(); } catch (Exception ignored) {}
        if (ir != null) try { ir.close(); } catch (Exception ignored) {}
        if (p != null) try { p.stop(); } catch (Exception ignored) {}
    }

    /** The phone was rotated or its resolution changed. */
    static void onDisplayChanged(Context c) {
        synchronized (LOCK) {
            if (virtualDisplay == null) return;
            int[] size = captureSize(c);
            if (size[0] == width && size[1] == height) return;
            ImageReader next = ImageReader.newInstance(size[0], size[1], PixelFormat.RGBA_8888, 2);
            try {
                virtualDisplay.resize(size[0], size[1], density);
                virtualDisplay.setSurface(next.getSurface());
            } catch (Exception e) {
                next.close();
                return;
            }
            reader.close();
            reader = next;
            attached = true;
            frame = null;
            width = size[0];
            height = size[1];
        }
        armIdle();
    }

    private static int[] captureSize(Context c) {
        android.graphics.Rect b = c.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        int w = b.width(), h = b.height();
        int shortSide = Math.min(w, h);
        if (shortSide > MAX_SHORT) {
            float scale = (float) MAX_SHORT / shortSide;
            w = Math.round(w * scale);
            h = Math.round(h * scale);
        }
        return new int[]{Math.max(320, w), Math.max(320, h)};
    }

    // ------------------------------------------------------------ frames

    private static final Runnable idle = () -> {
        synchronized (LOCK) {
            if (virtualDisplay == null || !attached) return;
            try {
                virtualDisplay.setSurface(null);
                attached = false;
                frame = null;
                Image old = reader.acquireLatestImage(); // a later grab must see a new one
                if (old != null) old.close();
            } catch (Exception ignored) {}
        }
    };

    private static void armIdle() {
        main.removeCallbacks(idle);
        main.postDelayed(idle, IDLE_MS);
    }

    /** The next new image, waiting up to waitMs for one; null when the screen hasn't changed. */
    private static Image nextImage(long waitMs) {
        long end = android.os.SystemClock.elapsedRealtime() + waitMs;
        while (true) {
            synchronized (LOCK) {
                if (reader == null) return null;
                Image image = reader.acquireLatestImage();
                if (image != null) return image;
            }
            if (android.os.SystemClock.elapsedRealtime() >= end) return null;
            try { Thread.sleep(20); } catch (InterruptedException e) { return null; }
        }
    }

    /** Puts the surface back if it was taken away. True when the next image is the first after that. */
    private static boolean attach() {
        boolean fresh = false;
        synchronized (LOCK) {
            if (virtualDisplay != null && !attached) {
                virtualDisplay.setSurface(reader.getSurface());
                attached = true;
                fresh = true;
            }
        }
        armIdle();
        return fresh;
    }

    private static Bitmap toBitmap(Image image, int w, int h) {
        Image.Plane plane = image.getPlanes()[0];
        int padded = plane.getRowStride() / plane.getPixelStride();
        Bitmap bmp = Bitmap.createBitmap(Math.max(w, padded), h, Bitmap.Config.ARGB_8888);
        ByteBuffer pixels = plane.getBuffer();
        pixels.rewind();
        bmp.copyPixelsFromBuffer(pixels);
        return bmp;
    }

    /** A copy of the screen as it is now; the caller recycles it. Null when not connected. */
    static synchronized Bitmap grab() {
        if (!hasPermission()) return null;
        try {
            boolean fresh = attach();
            boolean none;
            synchronized (LOCK) { none = frame == null; }
            Image image = nextImage(fresh || none ? 1500 : 60);
            int w, h;
            synchronized (LOCK) {
                w = width;
                h = height;
            }
            if (image != null) {
                try {
                    Bitmap b = toBitmap(image, w, h);
                    synchronized (LOCK) { frame = b; }
                } finally {
                    image.close();
                }
            }
            synchronized (LOCK) {
                if (frame == null || frame.getHeight() != h) return null;
                Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                new android.graphics.Canvas(out).drawBitmap(frame, 0, 0, null);
                return out;
            }
        } catch (Throwable t) {
            Log.w(TAG, "grab", t);
            return null;
        }
    }

    static byte[] captureJpeg(int quality) {
        return captureJpeg(quality, 0);
    }

    /**
     * Capture the screen as JPEG. maxShort (px) downscales the long side proportionally for
     * continuous/live vision to save memory and battery; 0 keeps the capture resolution.
     */
    static byte[] captureJpeg(int quality, int maxShort) {
        return captureJpeg(quality, maxShort, null);
    }

    /** Sees a frame's raw pixels first; false: not worth encoding. */
    interface FrameFilter {
        boolean accept(ByteBuffer pixels, int width, int height, int pixelStride, int rowStride);
    }

    /** With a filter, only a new frame counts (null while the screen stays the same). */
    static byte[] captureJpeg(int quality, int maxShort, FrameFilter filter) {
        if (filter == null) return jpeg(grab(), quality, maxShort);
        Bitmap bmp;
        synchronized (ScreenCapture.class) {
            if (!hasPermission()) return null;
            try {
                Image image = nextImage(attach() ? 1500 : 150);
                if (image == null) return null;
                try {
                    int w, h;
                    synchronized (LOCK) {
                        w = width;
                        h = height;
                    }
                    Image.Plane plane = image.getPlanes()[0];
                    if (!filter.accept(plane.getBuffer(), w, h, plane.getPixelStride(), plane.getRowStride())) {
                        synchronized (LOCK) { frame = toBitmap(image, w, h); } // still the latest for grab()
                        return null;
                    }
                    Bitmap padded = toBitmap(image, w, h);
                    synchronized (LOCK) { frame = padded; }
                    bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    new android.graphics.Canvas(bmp).drawBitmap(padded, 0, 0, null);
                } finally {
                    image.close();
                }
            } catch (Throwable t) {
                Log.w(TAG, "capture", t);
                return null;
            }
        }
        return jpeg(bmp, quality, maxShort);
    }

    private static byte[] jpeg(Bitmap bmp, int quality, int maxShort) {
        if (bmp == null) return null;
        Bitmap out = bmp;
        try {
            int shortSide = Math.min(bmp.getWidth(), bmp.getHeight());
            if (maxShort > 0 && shortSide > maxShort) {
                float scale = (float) maxShort / shortSide;
                out = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * scale)),
                        Math.max(1, Math.round(bmp.getHeight() * scale)), true);
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, Math.max(40, Math.min(95, quality)), bytes);
            return bytes.toByteArray();
        } finally {
            if (out != bmp) out.recycle();
            bmp.recycle();
        }
    }

    static int width() {
        synchronized (LOCK) { return width; }
    }

    static int height() {
        synchronized (LOCK) { return height; }
    }

    static Bitmap captureBitmap() {
        return grab();
    }
}
