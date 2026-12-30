package app.buddy.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The ways learned from the direct engine's runs (see Paths): kept in Buddy's own storage, looked up before the model is
 * asked, and forgotten when the user says it was wrong, stops one, or it stops fitting the screens.
 */
final class Learned {
    /** What a run may have used to be repeated without the model: the steps Buddy notes, and what only looks. */
    private static final Set<String> KNOWN = new HashSet<>(Arrays.asList("tap", "long_press", "type_text", "scroll", "press", "open_app", "open_url",
            "do_steps", "wait", "wait_for", "find", "read_screen", "screenshot", "notify", "lessons"));
    /** Chat → the words of the way last learned or used in it: what a "no" that follows is about. */
    private static final Map<String, String> LAST = new ConcurrentHashMap<>();

    private Learned() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("learned", Context.MODE_PRIVATE);
    }

    static synchronized List<JSONObject> all(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("all", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static void store(Context c, List<JSONObject> all) {
        sp(c).edit().putString("all", new JSONArray(all).toString()).apply();
    }

    static synchronized void forgetAll(Context c) {
        sp(c).edit().clear().apply();
        LAST.clear();
    }

    private static String id(JSONObject p) {
        return String.valueOf(p.optJSONArray("words"));
    }

    /** May this chat learn ways and use them: the user's own screen, nothing private, no team or helper. */
    private static boolean here(Context c, Sessions.Session ses) {
        return ses != null && Prefs.learnWays(c) && !ses.incognito && ses.team == null && ses.parent.isEmpty() && !Background.on(c, ses.id)
                && !"strict".equals(ses.approvals);
    }

    /** {the way, its steps} for this order, from the screen there is now, or null. */
    static Object[] find(Context c, Sessions.Session ses, String said) {
        BuddyService svc = BuddyService.get();
        if (said.isEmpty() || svc == null || !here(c, ses) || Triggers.locked(svc)) return null;
        try {
            Object[] m = Paths.match(said, all(c));
            String from = m == null ? "" : ((JSONObject) m[0]).optString("from");
            return from.isEmpty() || from.equals(svc.foregroundPkg()) ? m : null;
        } catch (JSONException | RuntimeException e) {
            android.util.Log.w("BuddyLearned", e);
            return null;
        }
    }

    /** The user writes in this chat: what was last done in it may be what they say is wrong. */
    static void heard(Context c, String chat, String said) {
        String last = LAST.remove(chat);
        if (last != null && Paths.wrong(said)) forget(c, last);
    }

    /** A way was stopped by the user half way. */
    static void stopped(Context c, JSONObject way) {
        forget(c, id(way));
    }

    private static synchronized void forget(Context c, String id) {
        List<JSONObject> all = all(c);
        if (!all.removeIf(p -> id(p).equals(id))) return;
        store(c, all);
        android.util.Log.i("BuddyLearned", "forgot a way");
    }

    /** It was used: all of it, or it no longer fits (after two times in a row it goes). */
    static synchronized void used(Context c, String chat, JSONObject way, boolean whole) {
        List<JSONObject> all = all(c);
        String id = id(way);
        try {
            for (int i = all.size() - 1; i >= 0; i--) {
                JSONObject p = all.get(i);
                if (!id(p).equals(id)) continue;
                if (whole) p.put("used", p.optInt("used") + 1).put("missed", 0);
                else if (p.optInt("missed") >= 1) all.remove(i);
                else p.put("missed", p.optInt("missed") + 1);
            }
        } catch (JSONException ignored) {
        }
        store(c, all);
        if (whole) LAST.put(chat, id);
    }

    /** A run is over and went well: may it be done without the model next time? True: learned. */
    static boolean learn(Context c, Sessions.Session ses, String said, Set<String> tools, String from, String answer) {
        BuddyService svc = BuddyService.get();
        if (svc == null || said.isEmpty() || !here(c, ses) || !KNOWN.containsAll(tools) || !Paths.wentWell(answer)) return false;
        try {
            List<JSONObject> steps = Routines.lastRun(ses.id);
            if (steps.isEmpty()) return false;
            JSONObject first = steps.get(0);
            String app = "";
            if ("open_app".equals(first.optString("action"))) {
                try {
                    android.content.pm.PackageManager pm = c.getPackageManager();
                    app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(first.optString("app"), 0)));
                } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                }
            }
            JSONObject p = Paths.learn(said, steps, c.getPackageName().equals(from) ? null : from, svc.foregroundPkg(), app);
            if (p == null) return false;
            synchronized (Learned.class) {
                List<JSONObject> all = all(c);
                Paths.add(all, p.put("learned", System.currentTimeMillis()));
                store(c, all);
            }
            LAST.put(ses.id, id(p));
            android.util.Log.i("BuddyLearned", "learned a way of " + p.getJSONArray("steps").length() + " steps");
            return true;
        } catch (JSONException | RuntimeException e) {
            android.util.Log.w("BuddyLearned", e);
            return false;
        }
    }
}
