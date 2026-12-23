package app.buddy.assistant;

import android.content.Context;
import android.graphics.Point;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.WindowManager;

/**
 * Device-specific runtime profile. One codebase, per-platform behavior.
 */
public final class DeviceProfile {
    public static final String REALME_C33 = "realme_c33";
    public static final String REALME_PAD_73 = "realme_pad_73";
    public static final String BLISS_X86_64 = "bliss_x86_64";

    private DeviceProfile() {}

    public static String id() {
        try {
            // BuildConfig is generated per variant (Gradle). Reflection keeps build.sh/on-device builds working.
            Class<?> bc = Class.forName("app.buddy.assistant.BuildConfig");
            Object v = bc.getField("BUDDY_DEVICE_PROFILE").get(null);
            if (v != null) {
                String s = String.valueOf(v).trim();
                if (!s.isEmpty()) return s;
            }
        } catch (Throwable ignored) {}
        return REALME_C33;
    }

    public static String label() {
        try {
            Class<?> bc = Class.forName("app.buddy.assistant.BuildConfig");
            Object v = bc.getField("BUDDY_DEVICE_LABEL").get(null);
            if (v != null) {
                String s = String.valueOf(v).trim();
                if (!s.isEmpty()) return s;
            }
        } catch (Throwable ignored) {}
        return "Realme C33";
    }

    public static boolean isRealmeC33() { return REALME_C33.equals(id()); }
    public static boolean isRealmePad73() { return REALME_PAD_73.equals(id()); }
    public static boolean isBlissX86() { return BLISS_X86_64.equals(id()); }

    public static boolean isDesktopLike(Context c) {
        if (isBlissX86()) return true;
        if (c == null) return false;
        try {
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            float swDp = Math.min(dm.widthPixels, dm.heightPixels) / Math.max(1f, dm.density);
            return swDp >= 800;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Suggested max short side for vision capture, tuned per device profile. */
    public static int visionMaxShortPx(Context c) {
        if (isBlissX86()) return 960;
        if (isRealmePad73()) return 900;
        return 720; // Realme C33 / default
    }

    /** Suggested minimum interval between automatic captures. */
    public static long visionMinIntervalMs() {
        if (isBlissX86()) return 350;
        if (isRealmePad73()) return 400;
        return 450;
    }

    /** Cursor size in dp. */
    public static int cursorDp(Context c) {
        if (isBlissX86()) return 34;
        if (isRealmePad73()) return 32;
        return 28;
    }

    public static String summary(Context c) {
        StringBuilder b = new StringBuilder();
        b.append("profile=").append(id()).append(" label=").append(label());
        b.append(" sdk=").append(Build.VERSION.SDK_INT);
        b.append(" abi=").append(Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "?");
        if (c == null) return b.toString();
        try {
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            b.append(" screen=").append(dm.widthPixels).append("x").append(dm.heightPixels);
            b.append(" densityDpi=").append(dm.densityDpi);
            b.append(" swDp=").append((int)(Math.min(dm.widthPixels, dm.heightPixels) / Math.max(1f, dm.density)));
        } catch (Exception ignored) {}
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                b.append(" memAvailMb=").append(mi.availMem / (1024 * 1024));
                b.append(" memTotalMb=").append(mi.totalMem / (1024 * 1024));
                b.append(" lowMem=").append(mi.lowMemory);
            }
        } catch (Exception ignored) {}
        b.append(" desktopLike=").append(isDesktopLike(c));
        return b.toString();
    }
}
