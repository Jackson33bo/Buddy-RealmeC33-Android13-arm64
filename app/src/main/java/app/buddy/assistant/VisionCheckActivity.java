package app.buddy.assistant;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * "Test screen vision" in Settings: steps aside, describes the screen behind with what is installed, comes back. Not exported; CI also starts it
 * (as root) with extras: download (fetch the local model), watch (seconds), gemini (a key: choose Gemini with it,
 * "" goes back to automatic and forgets it),
 * open (an app: run the open_app tool and log what the agent would get), say (a message: send it in a new chat,
 * which is deleted again), direct (with say: the address of a stand-in service the message goes to, on the direct
 * engine; it is removed again), think (with direct: the next step is thought out while this one is done).
 */
public class VisionCheckActivity extends Activity {
    private TextView out;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        out = new TextView(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        out.setPadding(pad, pad * 2, pad, pad);
        out.setTextSize(15);
        out.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(out);
        setContentView(scroll);
        run();
    }

    private void run() {
        BuddyService svc = BuddyService.get();
        if (svc == null) {
            out.setText(R.string.vision_local_need_service);
            Log.i("BuddyEye", "the accessibility service isn't on");
            return;
        }
        out.setText(R.string.vision_test_running);
        boolean download = getIntent().getBooleanExtra("download", false);
        int watch = getIntent().getIntExtra("watch", 0);
        String gemini = getIntent().getStringExtra("gemini");
        String say = getIntent().getStringExtra("say");
        if (getIntent().getBooleanExtra("spelling", false)) { // Android's own regular expressions, not the JDK's
            String[][] all = {{"que hora es", "¿Qué hora es?"}, {"manda un guasap a Ana manana", "Manda un WhatsApp a Ana mañana."},
                    {"hola qué tal", "Hola, ¿qué tal?"}, {"donde esta la estacion", "¿Dónde está la estación?"},
                    {"haber si llega", "A ver si llega."}, {"escribe a ana@correo.es", "Escribe a ana@correo.es"},
                    {"quiero ir pero no puedo salir", "Quiero ir, pero no puedo salir."}, {"abre calculadora", "Abre Calculadora"}};
            int bad = 0;
            long start = android.os.SystemClock.elapsedRealtime();
            for (String[] t : all) {
                String got;
                try {
                    got = Spelling.fix(t[0], "", "es-ES", java.util.Collections.singletonList("Calculadora"), true);
                } catch (RuntimeException | LinkageError e) {
                    got = String.valueOf(e);
                }
                if (!got.equals(t[1])) {
                    bad++;
                    Log.w("BuddyEye", "spelling: " + t[0] + " -> " + got);
                }
            }
            Log.i("BuddyEye", "spelling wrong=" + bad + " of " + all.length + " in "
                    + (android.os.SystemClock.elapsedRealtime() - start) + " ms");
            finish();
            return;
        }
        if (getIntent().getBooleanExtra("install", false)) { // Buddy's Linux with OpenCode, as its button in Settings does
            Account.OPENCODE.install(this);
            android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            h.postDelayed(new Runnable() {
                int more = 30; // (installed, it still looks who is signed in: that shows as signed out meanwhile)
                @Override public void run() {
                    Account a = Account.OPENCODE;
                    Log.i("BuddyEye", "opencode: " + a.step + " " + a.errorDetail);
                    if (a.step == Account.Step.INSTALLING || a.step == Account.Step.CHECKING
                            || a.step == Account.Step.SIGNED_OUT && more-- > 0) h.postDelayed(this, 5000);
                    else Log.i("BuddyEye", "install over, signed in " + SetupState.signedIn(VisionCheckActivity.this, "opencode"));
                }
            }, 5000);
            return;
        }
        final boolean linux = getIntent().getBooleanExtra("linux", false), directOn = Prefs.direct(this); // the agent in Linux, on the same service
        if (say != null) {
            if (linux) Prefs.setDirect(this, false);
            ChatHub hub = ChatHub.get(this);
            String direct = getIntent().getStringExtra("direct");
            Providers.P service = direct == null ? null : new Providers.P("citest");
            Sessions.Session chat = hub.create(service == null ? Prefs.backend(this) : "opencode", true,
                    service == null && Prefs.devMode(this));
            if (service != null) {
                service.name = "Test";
                service.openai = direct;
                service.model = "stand-in";
                try {
                    Providers.save(this, service, "");
                } catch (Exception e) {
                    Log.w("BuddyEye", "service", e);
                }
                chat.model = Providers.ref(service, service.model);
                Log.i("BuddyEye", "linux installed: " + Linux.installed(this));
            }
            final boolean thought = Prefs.thinkAhead(this);
            final boolean waysOn = Prefs.learnWays(this);
            if (service != null) { // (put back below)
                Prefs.setThinkAhead(this, getIntent().getBooleanExtra("think", false));
                Prefs.setLearnWays(this, getIntent().getBooleanExtra("ways", false));
                String spoil = getIntent().getStringExtra("spoil"); // what was learned names something that isn't there
                if (spoil != null) {
                    android.content.SharedPreferences learned = getSharedPreferences("learned", MODE_PRIVATE);
                    learned.edit().putString("all", learned.getString("all", "[]").replace("\"text\":\"" + spoil + "\"", "\"text\":\"Not there\"")).commit();
                }
            }
            String fix = getIntent().getStringExtra("fix"); // said while it works: how long after (ms), then the words as they come
            if (fix != null) {
                String[] parts = fix.split("\\|");
                android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                Correct[] c = {null};
                for (int i = 1; i < parts.length; i++) {
                    String so = String.join(" ", java.util.Arrays.copyOfRange(parts, 1, i + 1));
                    h.postDelayed(() -> {
                        if (c[0] == null) c[0] = new Correct(svc, chat, s -> Log.i("BuddyEye", "correct: " + s));
                        Log.i("BuddyCorrect", "heard: " + so);
                        c[0].feed(so, false);
                    }, Long.parseLong(parts[0]) + i * 350L);
                }
            }
            String talk = getIntent().getStringExtra("talk"); // the words of a voice as they come, a pause after each |
            if (talk != null && linux) { // its agent starts with the first word, and gets the message when the user has said it
                chat.wantsOwn = false;
                Ready.prepare(this, chat);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> Log.i("BuddyEye", "talk: " + hub.send(chat, say)),
                        getIntent().getIntExtra("gap", 20_000));
            } else if (talk != null && getIntent().getBooleanExtra("control", false)) { // orders done as they are said
                VoiceControl[] vc = {null};
                vc[0] = new VoiceControl(svc, chat, new VoiceControl.Host() {
                    @Override public void status(String text) { Log.i("BuddyEye", "voice control: " + text); }
                    @Override public void send(String text) { Log.i("BuddyEye", "voice control sends: " + text + " " + hub.send(chat, text)); }
                    @Override public void level(float level) { }
                    @Override public void live(boolean on) { }
                    @Override public void ended(String message) { Log.i("BuddyEye", "voice control ended " + message); }
                });
                vc[0].feed(null);
                vc[0].start();
                String[] parts = talk.split("\\|");
                android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                for (int i = 0; i < parts.length; i++) {
                    String so = String.join(" ", java.util.Arrays.copyOf(parts, i + 1));
                    h.postDelayed(() -> vc[0].feed(so), 1000 + i * (long) getIntent().getIntExtra("gap", 1500));
                }
            } else if (talk != null) {
                Ahead ahead = new Ahead(this, chat);
                String[] parts = talk.split("\\|");
                android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                for (int i = 0; i < parts.length; i++) {
                    String so = String.join(" ", java.util.Arrays.copyOf(parts, i + 1));
                    h.postDelayed(() -> ahead.words(so), i * 900L);
                }
                h.postDelayed(() -> {
                    ahead.end(true);
                    Log.i("BuddyEye", "talk: " + hub.send(chat, say));
                }, parts.length * 900L + 600);
            } else Log.i("BuddyEye", "say: " + hub.send(chat, say));
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                for (Sessions.Msg m : chat.messages) Log.i("BuddyEye", "chat " + m.kind + ": " + m.text);
                if (chat.running) hub.stop(chat);
                hub.delete(chat);
                if (service != null) {
                    Providers.remove(this, service.id);
                    Prefs.setThinkAhead(this, thought);
                    Prefs.setLearnWays(this, waysOn);
                }
                if (linux) Prefs.setDirect(this, directOn);
                Log.i("BuddyEye", "check done");
            }, service == null ? 5000 : talk != null && !linux && !getIntent().getBooleanExtra("control", false) ? 8000 : getIntent().getIntExtra("for", 25_000));
            return;
        }
        String open = getIntent().getStringExtra("open");
        boolean marks = getIntent().getBooleanExtra("marks", false);
        if (getIntent().getBooleanExtra("auto", false)) { // the device test's automations: charger, battery, an app
            String[][] made = {{"t1", Automations.CHARGER_OFF, ""}, {"t2", Automations.BATTERY_LOW, ""},
                    {"t3", Automations.APP, "com.android.settings"}};
            for (String[] m : made) {
                Automations.Item item = new Automations.Item();
                item.id = m[0];
                item.type = m[1];
                item.pkg = m[2];
                item.level = 15;
                item.text = "test " + m[1];
                Automations.put(this, item);
            }
            finish();
            return;
        }
        if (getIntent().getBooleanExtra("wake", false)) { // "Buddy" switched on, from the front as the setting does
            Prefs.setWakeWord(this, true);
            WakeService.apply(this);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> moveTaskToBack(true), 1500);
            return;
        }
        String gesture = getIntent().getStringExtra("hands"); // the hands tool with these arguments, on what is behind
        boolean asText = getIntent().getBooleanExtra("astext", false);
        new Thread(() -> {
            try {
                if (gesture != null) {
                    runOnUiThread(() -> moveTaskToBack(true));
                    Thread.sleep(2000);
                    try {
                        logCall(svc, "hands", "hands", new org.json.JSONObject(gesture));
                    } catch (Exception e) {
                        Log.w("BuddyEye", "hands failed", e);
                    }
                    Log.i("BuddyEye", "check done");
                    return;
                }
                if (asText) { // a part of the screen read as numbered text, then a tap by one of those numbers
                    runOnUiThread(() -> moveTaskToBack(true));
                    Thread.sleep(2000);
                    try {
                        logCall(svc, "astext", "read_screen", new org.json.JSONObject()
                                .put("zoom_x", 0).put("zoom_y", 0).put("zoom_width", 720).put("zoom_height", 800));
                        logCall(svc, "astext tap", "tap", new org.json.JSONObject().put("mark", 1));
                    } catch (Exception e) {
                        Log.w("BuddyEye", "reading as text failed", e);
                    }
                    Log.i("BuddyEye", "check done");
                    return;
                }
                if (marks) { // numbered screenshot, tap by number, zoom: of what is behind Buddy
                    runOnUiThread(() -> moveTaskToBack(true));
                    Thread.sleep(2000);
                    try {
                        logCall(svc, "shot", "screenshot", new org.json.JSONObject());
                        logCall(svc, "zoom", "screenshot", new org.json.JSONObject()
                                .put("zoom_x", 0).put("zoom_y", 0).put("zoom_width", 360).put("zoom_height", 400));
                        logCall(svc, "shot again", "screenshot", new org.json.JSONObject());
                        logCall(svc, "tap", "tap", new org.json.JSONObject().put("mark", 1));
                    } catch (Exception e) {
                        Log.w("BuddyEye", "marks failed", e);
                    }
                    Log.i("BuddyEye", "check done");
                    return;
                }
                if (open != null) {
                    try {
                        org.json.JSONObject r = svc.tools().call("open_app", new org.json.JSONObject().put("app", open));
                        org.json.JSONArray parts = r.getJSONArray("content");
                        for (int i = 0; i < parts.length(); i++) {
                            for (String line : parts.getJSONObject(i).optString("text").split("\n")) Log.i("BuddyEye", "open: " + line);
                        }
                    } catch (Exception e) {
                        Log.w("BuddyEye", "open failed", e);
                    }
                    Log.i("BuddyEye", "check done");
                    return;
                }
                if (gemini != null) {
                    String name = Providers.secretName(VisionClient.GEMINI_ID);
                    Prefs.setVisionEngine(this, gemini.isEmpty() ? "" : "gemini");
                    try {
                        if (gemini.isEmpty()) Secrets.remove(this, name);
                        else Secrets.put(this, name, gemini);
                    } catch (Exception e) {
                        Log.w("BuddyEye", "check key", e);
                    }
                }
                if (download) {
                    Florence.download(this);
                    while (Florence.progress() != null) Thread.sleep(1000);
                    Log.i("BuddyEye", "check download: " + (Florence.installed(this) ? "installed" : "failed " + Florence.lastError()));
                }
                runOnUiThread(() -> moveTaskToBack(true)); // look at what is behind Buddy, not at this text
                Thread.sleep(1500);
                String report = watch > 0 ? ScreenEye.watch(svc, watch, null) : ScreenEye.look(svc, null, true);
                for (String line : report.split("\n")) Log.i("BuddyEye", "check: " + line);
                Log.i("BuddyEye", "check done");
                runOnUiThread(() -> {
                    out.setText(report);
                    svc.startActivity(new android.content.Intent(svc, VisionCheckActivity.class)
                            .putExtra("shown", true)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                                    | android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                });
            } catch (InterruptedException ignored) {
            }
        }, "vision-check").start();
    }

    private static void logCall(BuddyService svc, String tag, String tool, org.json.JSONObject args) throws Exception {
        org.json.JSONArray parts = svc.tools().call(tool, args).getJSONArray("content");
        for (int i = 0; i < parts.length(); i++) {
            for (String line : parts.getJSONObject(i).optString("text").split("\n")) {
                if (!line.isEmpty()) Log.i("BuddyEye", tag + ": " + line);
            }
        }
    }
}
