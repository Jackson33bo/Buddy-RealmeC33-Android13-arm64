package app.buddy.assistant;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Launcher apps' names. Reading one opens that app's resources, so it is kept until the app or language changes. */
final class AppNames {
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private AppNames() {}

    static List<ResolveInfo> launchables(PackageManager pm) {
        return pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    }

    static String of(PackageManager pm, ResolveInfo ri) {
        String key = ri.activityInfo.packageName + '/' + ri.activityInfo.name + '/'
                + ri.activityInfo.applicationInfo.sourceDir + '/' + Locale.getDefault();
        String name = CACHE.get(key);
        if (name == null) {
            name = String.valueOf(ri.loadLabel(pm));
            CACHE.put(key, name);
        }
        return name;
    }

    /** The names read so far (none is read now: see {@link #warmUp}). */
    static java.util.List<String> known() {
        return new java.util.ArrayList<>(CACHE.values());
    }

    /** Reads every name once, in the background, so the first "open X" doesn't pay for it. */
    static void warmUp(PackageManager pm) {
        Thread t = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                for (ResolveInfo ri : launchables(pm)) of(pm, ri);
            } catch (Exception e) {
                android.util.Log.w("BuddyPerf", "app names", e);
            }
        }, "buddy-app-names");
        t.start();
    }
}
