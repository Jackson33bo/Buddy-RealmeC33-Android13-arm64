package app.buddy.assistant;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The user's own automations (Settings → Automations): when something happens (a time, the charger, the battery,
 * headphones, Wi-Fi, an app opened), Buddy tells them something, opens an app, or sends a message to the model in a chat
 * of its own. Only the user makes them: the screen's controls are protected from agents. Only what the saved
 * automations need is watched. Main thread.
 */
final class Automations {
    static final String TIME = "time", CHARGER_ON = "charger_on", CHARGER_OFF = "charger_off", BATTERY_LOW = "battery_low",
            BATTERY_HIGH = "battery_high", HEADSET_ON = "headset_on", HEADSET_OFF = "headset_off", WIFI_ON = "wifi_on",
            WIFI_OFF = "wifi_off", APP = "app";
    static final String NOTIFY = "notify", OPEN = "open", PLAY = "play", ASK = "ask";
    static final List<String> TYPES = java.util.Arrays.asList(TIME, CHARGER_ON, CHARGER_OFF, BATTERY_LOW, BATTERY_HIGH,
            HEADSET_ON, HEADSET_OFF, WIFI_ON, WIFI_OFF, APP);
    static final List<String> ACTIONS = java.util.Arrays.asList(NOTIFY, OPEN, PLAY, ASK);
    private static final String CHANNEL = "automations", TAG = "automation", ACTION = "app.buddy.assistant.AUTOMATION";

    static final class Item {
        String id = Long.toString(System.currentTimeMillis(), 36);
        boolean on = true;
        String type = TIME;
        /** TIME: minutes after midnight, and the days as Schedules.Plan's bits. */
        int minute = 9 * 60, days = Schedules.Plan.EVERY_DAY;
        /** The battery percentage for BATTERY_LOW and BATTERY_HIGH. */
        int level = 20;
        /** APP: the package whose opening starts it. */
        String pkg = "";
        String action = NOTIFY;
        /** OPEN and PLAY: the package to open. */
        String app = "";
        /** NOTIFY: what to tell; PLAY: what to play; ASK: the message for the model. */
        String text = "";
        /** ASK: its chat, once it has one. */
        String chat = "";

        JSONObject toJson() {
            try {
                return new JSONObject().put("id", id).put("on", on).put("type", type).put("minute", minute)
                        .put("days", days).put("level", level).put("pkg", pkg).put("action", action).put("app", app)
                        .put("text", text).put("chat", chat);
            } catch (Exception e) {
                return new JSONObject();
            }
        }

        static Item of(JSONObject o) {
            if (o == null || o.optString("id").isEmpty()) return null;
            Item i = new Item();
            i.id = o.optString("id");
            i.on = o.optBoolean("on");
            i.type = o.optString("type");
            i.minute = Math.max(0, Math.min(24 * 60 - 1, o.optInt("minute")));
            i.days = o.optInt("days") & Schedules.Plan.EVERY_DAY;
            i.level = Math.max(1, Math.min(100, o.optInt("level", 20)));
            i.pkg = o.optString("pkg");
            i.action = o.optString("action");
            i.app = o.optString("app");
            i.text = o.optString("text");
            i.chat = o.optString("chat");
            return i;
        }

        /** "Every day at 9:00", "Battery at 20 % or less", "When YouTube opens". */
        String when(Context c) {
            switch (type) {
                case TIME: {
                    Schedules.Plan p = new Schedules.Plan();
                    p.minutes = new int[]{minute};
                    p.days = days;
                    return p.times(c);
                }
                case CHARGER_ON: return c.getString(R.string.event_charger_on);
                case CHARGER_OFF: return c.getString(R.string.event_charger_off);
                case BATTERY_LOW: return c.getString(R.string.auto_battery_low, level);
                case BATTERY_HIGH: return c.getString(R.string.auto_battery_high, level);
                case HEADSET_ON: return c.getString(R.string.auto_headset_on);
                case HEADSET_OFF: return c.getString(R.string.auto_headset_off);
                case WIFI_ON: return c.getString(R.string.event_wifi_on);
                case WIFI_OFF: return c.getString(R.string.event_wifi_off);
                default: return c.getString(R.string.auto_app_opened, appName(c, pkg));
            }
        }

        /** "Notify: …", "Open Spotify", "Play … in Spotify", "Ask Buddy: …". */
        String what(Context c) {
            if (OPEN.equals(action)) return c.getString(R.string.auto_does_open, appName(c, app));
            if (PLAY.equals(action)) return c.getString(R.string.auto_does_play, text, appName(c, app));
            return c.getString(ASK.equals(action) ? R.string.auto_does_ask : R.string.auto_does_notify, text);
        }

        /** For the model, in English like the rest of its instructions. */
        String english(Context c) {
            switch (type) {
                case TIME: return "it is " + String.format(java.util.Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
                case CHARGER_ON: return "the charger is connected";
                case CHARGER_OFF: return "the charger is disconnected";
                case BATTERY_LOW: return "the battery is down to " + level + "%";
                case BATTERY_HIGH: return "the battery has charged up to " + level + "%";
                case HEADSET_ON: return "headphones are connected";
                case HEADSET_OFF: return "headphones are disconnected";
                case WIFI_ON: return "the phone connects to Wi-Fi";
                case WIFI_OFF: return "the phone disconnects from Wi-Fi";
                default: return "the app " + appName(c, pkg) + " (" + pkg + ") is opened";
            }
        }
    }

    static String appName(Context c, String pkg) {
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    // ------------------------------------------------------------------ store

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("automations", Context.MODE_PRIVATE);
    }

    static List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("items", "[]"));
            for (int i = 0; i < a.length(); i++) {
                Item it = Item.of(a.optJSONObject(i));
                if (it != null) out.add(it);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void store(Context c, List<Item> items) {
        JSONArray a = new JSONArray();
        for (Item i : items) a.put(i.toJson());
        prefs(c).edit().putString("items", a.toString()).apply();
    }

    /** Adds the automation, or replaces the one with its id, and watches for it. */
    static void put(Context c, Item item) {
        List<Item> items = all(c);
        int at = 0;
        while (at < items.size() && !items.get(at).id.equals(item.id)) at++;
        if (at < items.size()) items.set(at, item);
        else items.add(item);
        store(c, items);
        apply(c, item);
    }

    static void delete(Context c, Item item) {
        List<Item> items = all(c);
        items.removeIf(i -> i.id.equals(item.id));
        store(c, items);
        state(c).edit().remove(item.id).apply();
        item.on = false;
        apply(c, item);
    }

    private static void apply(Context c, Item item) {
        arm(c, item, System.currentTimeMillis());
        BuddyService svc = BuddyService.get();
        if (svc != null) watch(svc);
    }

    // ------------------------------------------------------------------ times

    private static PendingIntent alarm(Context c, String id, long at) {
        Intent i = new Intent(c, Alarm.class).setAction(ACTION).setData(Uri.parse("buddy-auto:" + id))
                .putExtra("id", id).putExtra("at", at);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void arm(Context c, Item item, long after) {
        long at = 0;
        if (item.on && TIME.equals(item.type)) {
            Schedules.Plan p = new Schedules.Plan();
            p.minutes = new int[]{item.minute};
            p.days = item.days;
            at = p.next(after);
        }
        if (at == 0) c.getSystemService(AlarmManager.class).cancel(alarm(c, item.id, 0));
        else Schedules.setAlarm(c, at, alarm(c, item.id, at));
    }

    /** Every alarm again: after a boot, an update or a clock change (see Schedules.sync). */
    static void sync(Context c) {
        for (Item i : all(c)) arm(c, i, System.currentTimeMillis());
    }

    public static final class Alarm extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            if (!ACTION.equals(i.getAction())) return;
            Context app = c.getApplicationContext();
            String id = i.getStringExtra("id");
            for (Item item : all(app)) {
                if (!item.id.equals(id) || !item.on || !TIME.equals(item.type)) continue;
                arm(app, item, Math.max(System.currentTimeMillis(), i.getLongExtra("at", 0))); // never this time again
                run(app, item);
            }
        }
    }

    // ----------------------------------------------------------------- events

    private static BuddyService watching;
    private static BroadcastReceiver power;
    private static AudioDeviceCallback audio;
    private static ConnectivityManager.NetworkCallback wifi;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static int battery = -1;
    private static boolean headset;
    private static final Set<Network> networks = new HashSet<>();
    /** The packages whose opening starts something; empty: apps aren't looked at. */
    private static Set<String> apps = new HashSet<>();
    private static AutoRules.Front front = new AutoRules.Front();
    private static Set<String> keyboards = new HashSet<>();
    /** Right after an automation opened an app, that opening starts no other one. */
    private static long quietUntil;

    static void stop() {
        BuddyService svc = watching;
        watching = null;
        apps = new HashSet<>();
        if (svc == null) return;
        try {
            if (power != null) svc.unregisterReceiver(power);
            if (audio != null) svc.getSystemService(AudioManager.class).unregisterAudioDeviceCallback(audio);
            if (wifi != null) svc.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(wifi);
        } catch (Exception ignored) {
        }
        power = null;
        audio = null;
        wifi = null;
    }

    /** Watches what the automations that are on need, and nothing else. */
    static void watch(BuddyService svc) {
        stop();
        watching = svc;
        Set<String> types = new HashSet<>(), pkgs = new HashSet<>();
        for (Item i : all(svc)) {
            if (!i.on) continue;
            types.add(i.type);
            if (APP.equals(i.type)) pkgs.add(i.pkg);
        }
        if (!pkgs.isEmpty()) {
            apps = pkgs;
            front = new AutoRules.Front();
            keyboards = new HashSet<>();
            for (InputMethodInfo m : svc.getSystemService(InputMethodManager.class).getInputMethodList()) {
                keyboards.add(m.getPackageName());
            }
            String now = svc.frontApp();
            if (now != null) front.opened(now, false);
        }
        watchPower(svc, types);
        if (types.contains(HEADSET_ON) || types.contains(HEADSET_OFF)) watchHeadset(svc);
        if (types.contains(WIFI_ON) || types.contains(WIFI_OFF)) watchWifi(svc);
    }

    private static void watchPower(BuddyService svc, Set<String> types) {
        boolean level = types.contains(BATTERY_LOW) || types.contains(BATTERY_HIGH);
        IntentFilter f = new IntentFilter();
        if (types.contains(CHARGER_ON)) f.addAction(Intent.ACTION_POWER_CONNECTED);
        if (types.contains(CHARGER_OFF)) f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        if (level) f.addAction(Intent.ACTION_BATTERY_CHANGED);
        if (f.countActions() == 0) return;
        battery = -1;
        power = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) happened(CHARGER_ON);
                else if (Intent.ACTION_POWER_DISCONNECTED.equals(i.getAction())) happened(CHARGER_OFF);
                else {
                    int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int raw = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    if (raw < 0 || scale <= 0) return;
                    int now = raw * 100 / scale, prev = battery;
                    battery = now;
                    if (now == prev) return; // (temperature and voltage changes: most of these)
                    for (Item item : all(c)) {
                        if (item.on && (BATTERY_LOW.equals(item.type) && AutoRules.wentDownTo(prev, now, item.level)
                                || BATTERY_HIGH.equals(item.type) && AutoRules.wentUpTo(prev, now, item.level))) {
                            run(c, item);
                        }
                    }
                }
            }
        };
        svc.registerReceiver(power, f);
    }

    /** Wired, USB or Bluetooth headphones: told by the audio devices, which needs no permission. */
    private static boolean hasHeadset(AudioManager am) {
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || android.os.Build.VERSION.SDK_INT >= 31 && t == AudioDeviceInfo.TYPE_BLE_HEADSET) return true;
        }
        return false;
    }

    private static void watchHeadset(BuddyService svc) {
        AudioManager am = svc.getSystemService(AudioManager.class);
        headset = hasHeadset(am);
        audio = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                look();
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                look();
            }

            private void look() {
                boolean now = hasHeadset(am);
                if (now == headset) return;
                headset = now;
                happened(now ? HEADSET_ON : HEADSET_OFF);
            }
        };
        am.registerAudioDeviceCallback(audio, main);
    }

    private static void watchWifi(BuddyService svc) {
        ConnectivityManager cm = svc.getSystemService(ConnectivityManager.class);
        networks.clear();
        for (Network n : cm.getAllNetworks()) { // what's connected already isn't news
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) networks.add(n);
        }
        wifi = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network n) {
                if (networks.add(n) && networks.size() == 1) happened(WIFI_ON);
            }

            @Override
            public void onLost(Network n) {
                if (networks.remove(n) && networks.isEmpty()) happened(WIFI_OFF);
            }
        };
        cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build(), wifi, main);
    }

    /** Another app's windows are in front (see BuddyService.onAccessibilityEvent). */
    static void appInFront(Context c, String pkg) {
        if (apps.isEmpty()) return;
        boolean system = "com.android.systemui".equals(pkg) || "android".equals(pkg) || keyboards.contains(pkg);
        if (!front.opened(pkg, system) || !apps.contains(pkg) || SystemClock.elapsedRealtime() < quietUntil) return;
        for (Item item : all(c)) if (item.on && APP.equals(item.type) && item.pkg.equals(pkg)) run(c, item);
    }

    private static void happened(String type) {
        Context c = watching;
        if (c == null) return;
        for (Item item : all(c)) if (item.on && type.equals(item.type)) run(c, item);
    }

    // ------------------------------------------------------------------- runs

    /** When each ran last, and how often today: "time day count". */
    private static SharedPreferences state(Context c) {
        return c.getSharedPreferences("automations_state", Context.MODE_PRIVATE);
    }

    /** The user's "Try it now": what it does, at once, whatever its limits. */
    static void tryNow(Context c, Item item) {
        perform(c.getApplicationContext(), item);
    }

    private static void run(Context c, Item item) {
        Calendar k = Calendar.getInstance();
        long now = k.getTimeInMillis();
        int day = k.get(Calendar.YEAR) * 1000 + k.get(Calendar.DAY_OF_YEAR), count = 0;
        long last = 0;
        String[] s = state(c).getString(item.id, "").split(" ");
        if (s.length == 3) {
            try {
                last = Long.parseLong(s[0]);
                count = Integer.parseInt(s[1]) == day ? Integer.parseInt(s[2]) : 0;
            } catch (NumberFormatException ignored) {
            }
        }
        if (!AutoRules.allowed(ASK.equals(item.action), last, now, count)) return;
        state(c).edit().putString(item.id, now + " " + day + " " + (count + 1)).apply();
        android.util.Log.i("Buddy", "automation " + item.id + " " + item.type + " -> " + item.action);
        perform(c, item);
    }

    private static void perform(Context c, Item item) {
        if (OPEN.equals(item.action)) open(c, item, c.getPackageManager().getLaunchIntentForPackage(item.app));
        else if (PLAY.equals(item.action)) open(c, item, play(c, item));
        else if (ASK.equals(item.action)) ask(c, item);
        else notice(c, item, item.text, new Intent(c, AutomationsActivity.class));
    }

    /** Android's own "play this" request to a music app: no model and no tapping. Null: the app doesn't take it. */
    private static Intent play(Context c, Item item) {
        Intent i = new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(item.app)
                .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                .putExtra(android.app.SearchManager.QUERY, item.text);
        return i.resolveActivity(c.getPackageManager()) != null ? i
                : c.getPackageManager().getLaunchIntentForPackage(item.app); // at least the app opens
    }

    private static void open(Context c, Item item, Intent launch) {
        if (launch == null) {
            notice(c, item, c.getString(R.string.auto_app_gone, item.app), new Intent(c, AutomationsActivity.class));
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // Android lets an app in the background open another only through its accessibility service
        BuddyService svc = BuddyService.get();
        if (svc != null && !Triggers.locked(c)) {
            try {
                quietUntil = SystemClock.elapsedRealtime() + 5000;
                svc.startActivity(launch);
                return;
            } catch (Exception ignored) {
            }
        }
        notice(c, item, c.getString(R.string.auto_tap_to_open, appName(c, item.app)), launch);
    }

    private static void ask(Context c, Item item) {
        ChatHub hub = ChatHub.get(c);
        Sessions.Session s = item.chat.isEmpty() ? null : hub.sessions.find(item.chat);
        if (s == null) {
            s = hub.create(Prefs.backend(c), false);
            s.title = c.getString(R.string.auto_chat_title, item.when(c));
            hub.sessions.save(s);
            List<Item> items = all(c);
            for (Item i : items) if (i.id.equals(item.id)) i.chat = s.id;
            store(c, items);
        }
        Schedules.ask(c, s, item.text, item.english(c));
    }

    private static void notice(Context c, Item item, String text, Intent tap) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.auto_title),
                NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, item.id.hashCode(), tap.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(item.when(c))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(TAG, item.id.hashCode(), n);
        } catch (SecurityException ignored) { // notifications off
        }
    }
}
