package app.buddy.assistant;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Lite mode, for small models (a model on this phone, issue #63): the agent starts with a dozen phone tools and
 * a short prompt instead of all of them, and loads a group of the others with more_tools when the task needs it. A
 * small model reads its whole prompt again at every step: 24k tokens made each step take minutes on a phone. Only
 * OpenCode chats (buddy-run also leaves out its own tools, skills and the user's MCP servers there).
 */
final class Lite {
    static final String MORE = "more_tools";

    /** The warm-up's run (WarmUp): a fresh lite chat of its own, never in Buddy's list, so it gets a new chat's tools. */
    static final String WARM_ID = "warmup-chat";
    static volatile Sessions.Session warm;

    /** Always there. */
    private static final Set<String> CORE = new HashSet<>(Arrays.asList("read_screen", "tap", "type_text", "scroll",
            "swipe", "press", "open_app", "do_steps", "wait_for", "ask", "confirm", "notify", "device_status", "lessons", MORE));

    /** The direct engine's model is a big one: these are at hand too, so a common order needs no step to load them. */
    private static final Set<String> DIRECT_EXTRA = new HashSet<>(Arrays.asList("long_press", "find", "open_url",
            "screenshot", "notifications", "reply_notification", "media", "set_alarm", "set_timer", "list_apps"));

    /** {name, what it's for, its tools}; a tool in none of them goes with "advanced". */
    private static final String[][] GROUPS = {
            {"screen", "more screen tools: two fingers at once and drawing (zoom, resize, turn: maps, Canva and other design apps), long press, screenshot, scroll until some text shows or gather a long list, "
                    + "saved routines, open a link, list the apps, point something out to the user",
                    "hands", "long_press", "screenshot", "find", "collect", "routine", "wait", "open_url", "list_apps", "point_out",
                    "describe_screen", "watch_screen", "visual_find", "account_fill"},
            {"info", "the phone's status, its notifications (read them, reply to one), location, calendar events, "
                    + "recent calls and SMS (when the user allowed them), what's playing, the clipboard",
                    "device_status", "notifications", "reply_notification", "location", "calendar_events", "call_log",
                    "sms_list", "media",
                    "clipboard_read", "clipboard_write"},
            {"quick", "set an alarm or a timer, add a calendar event, share something, take a photo, make a game or "
                    + "other project as files in Downloads",
                    "set_alarm", "set_timer", "add_calendar_event", "share", "take_photo", "save_project"},
            {"browser", "the background browser, for web pages",
                    "browser_open", "browser_read", "browser_click", "browser_type", "browser_scroll", "browser_back",
                    "browser_screenshot", "browser_tabs", "browser_account_fill"},
            {"schedule", "messages to yourself at a later time, rules for incoming notifications, automations (when "
                    + "headphones connect, at a time, when an app opens…)",
                    "schedule_message", "list_scheduled", "cancel_scheduled", "add_notification_rule", "add_automation"},
            {"advanced", "a team of other agents, phone commands, installing an app, saving a file to Downloads, updating Vexa"},
    };

    /** Set while a call loaded tools: the reply tells the agent's client the list changed (see McpServer). */
    static final ThreadLocal<Boolean> CHANGED = new ThreadLocal<>();

    /** How many times each chat's agent asked for its tool list (see McpServer: more_tools waits for the next). */
    private static final java.util.Map<String, Long> LISTED = new java.util.concurrent.ConcurrentHashMap<>();

    static void listing(String chat) {
        if (chat != null) LISTED.merge(chat, 1L, Long::sum);
    }

    static long listed(String chat) {
        Long n = chat == null ? null : LISTED.get(chat);
        return n == null ? 0 : n;
    }

    private Lite() {
    }

    /**
     * Is this chat in lite mode? Automatic: an OpenCode chat on a model on this phone (OnPhone). One on the user's own
     * computer can be a big model that does fine with everything (and with Linux tools): there it's the user's pick.
     */
    static boolean on(Sessions.Session ses) {
        if (Direct.on(ses)) return true; // (the direct engine: the same short tool list, and the chat before in words)
        if (ses == null || !"opencode".equals(ses.backend)) return false;
        Providers.P p = Providers.of(Models.effective(ses));
        if (p == null) return false; // (OpenCode's own models: see auto)
        if (ses.lite != null) return ses.lite;
        if (ses.liteRun && !ses.dev && ses.team == null) return true; // (an order for the phone: see auto)
        return OnPhone.ID.equals(p.id);
    }

    /**
     * Can an order for the phone in this chat run in lite mode by itself (the rest of the chat doesn't)? OpenCode,
     * without Linux tools, a team, or MCP servers of the user's own, which lite leaves out. Only on a service saved in
     * Vexa: OpenCode's own free models refuse a run with the short tool list, and call it "Free usage limit reached"
     * (seen on 2026-12-31: every order in lite mode refused, the ones between them with all the tools answered).
     */
    static boolean auto(Context c, Sessions.Session ses) {
        if (ses == null || !"opencode".equals(ses.backend) || ses.lite != null || ses.dev || ses.team != null || !ses.parent.isEmpty()
                || ses.persist || !Prefs.liteOrders(c) || Direct.on(ses)) return false;
        if (Providers.of(Models.effective(ses)) == null) return false;
        for (McpServers.S s : McpServers.all()) if (s.on) return false;
        return true;
    }

    private static final java.util.regex.Pattern MORE_THAN_TAPS = java.util.regex.Pattern.compile("(?iu)\\?|\\b(internet|web|p[aá]ginas?|"
            + "c[oó]digo|program[aá]\\p{L}*|archivos?|carpetas?|pdf|investig\\p{L}*|resum\\p{L}*|expl[ií]c\\p{L}*|anali[sz]\\p{L}*|compar[ae]\\b|traduc\\p{L}*|"
            + "cada|todos los d[ií]as|cuando|github|website|online|code|files?|folders?|research|summar\\p{L}*|explain|translat\\p{L}*|every|whenever)\\b");

    /** Is this only an order for the phone ("abre Ajustes y activa el wifi")? */
    static boolean order(String said) {
        return DirectCore.acts(said) && said.length() < 300 && !MORE_THAN_TAPS.matcher(said).find();
    }

    /** The calling chat, when it's in lite mode; else null. */
    static Sessions.Session caller(Context c) {
        String chat = McpServer.CALLER_CHAT.get();
        Sessions.Session w = warm;
        if (w != null && WARM_ID.equals(chat)) return w; // (the warm-up's chat, not in Buddy's list: see WarmUp)
        ChatHub hub = chat == null ? null : ChatHub.get(c);
        Sessions.Session ses = hub == null ? null : hub.sessions.find(chat);
        if (ses != null && !ses.running && Ready.lite(chat)) return ses; // (its agent waits for the message)
        return on(ses) ? ses : null;
    }

    private static String group(String tool) {
        for (String[] g : GROUPS) for (int i = 2; i < g.length; i++) if (g[i].equals(tool)) return g[0];
        return "advanced";
    }

    /**
     * Qwen4 on the phone's own engine gets one fixed list (see buddy-run): the core without more_tools, and what
     * installing a built app takes. The engine starts every step from a saved state of the prompt; a list that grows
     * during a chat made it read the whole prompt again.
     */
    static boolean fixed(Sessions.Session ses) {
        String ref = Models.effective(ses);
        Providers.P p = Providers.of(ref);
        return p != null && OnPhone.ID.equals(p.id) && BuddyEngine.ID.equals(Providers.model(ref));
    }

    private static final Set<String> FIXED_EXTRA = new HashSet<>(Arrays.asList("install_apk", "wait_for_install"));

    /** What a lite chat's agent sees of all: the core, the groups it loaded, more_tools; read_screen without "screen". */
    static JSONArray filter(JSONArray all, Sessions.Session ses) throws JSONException {
        JSONArray out = new JSONArray();
        if (fixed(ses)) {
            boolean team = ses.team != null;
            for (int i = 0; i < all.length(); i++) {
                JSONObject t = all.getJSONObject(i);
                String n = t.optString("name");
                if (MORE.equals(n) || !(CORE.contains(n) || FIXED_EXTRA.contains(n) || (team && "team".equals(n)))) continue;
                if ("read_screen".equals(n)) { // it reads its own screen, never the user's
                    t = new JSONObject(t.toString());
                    JSONObject props = t.getJSONObject("inputSchema").optJSONObject("properties");
                    if (props != null) props.remove("screen");
                }
                out.put(t);
            }
            return out;
        }
        Set<String> loaded;
        synchronized (ses.liteGroups) {
            loaded = new HashSet<>(ses.liteGroups);
        }
        boolean direct = Direct.on(ses);
        StringBuilder groups = new StringBuilder();
        // every group, loaded ones too: the list (and so this tool's text) stays the same in every chat, so the engine
        // on the phone can start a new chat from the saved start of an earlier one (a loaded group's tools come in
        // their place among the others; this text changing too would part the chats sooner)
        for (String[] g : GROUPS) {
            boolean any = false; // (the browser's group only while the browser is on)
            for (int i = 0; i < all.length() && !any; i++) {
                String n = all.getJSONObject(i).optString("name");
                any = !CORE.contains(n) && group(n).equals(g[0]);
            }
            if (any) groups.append(groups.length() > 0 ? "; " : "").append(g[0]).append(": ").append(g[1]);
        }
        // a chat with a team has the team's tool at hand: a small model didn't load "advanced" for it, and gave its
        // hand-off to "ask" instead (the user's question card), so no member ever started
        boolean team = ses.team != null;
        for (int i = 0; i < all.length(); i++) {
            JSONObject t = all.getJSONObject(i);
            String n = t.optString("name");
            if (!CORE.contains(n) && !(direct && DIRECT_EXTRA.contains(n)) && !loaded.contains(group(n)) && !(team && "team".equals(n))) continue;
            if ("read_screen".equals(n) || "screenshot".equals(n) || "describe_screen".equals(n)) { // it reads its own screen, never the user's
                t = new JSONObject(t.toString());
                JSONObject props = t.getJSONObject("inputSchema").optJSONObject("properties");
                if (props != null) props.remove("screen");
            }
            if (team && "team".equals(n)) { // the full description is about splitting work: a small leader named nobody
                t = new JSONObject(t.toString());
                t.put("description", "Hand a task or a question to members of this chat's team, which you lead, and get "
                        + "their answers: to (their names) and message. Members named in one call work at the same "
                        + "time. This is how you ask or tell a member anything.");
                JSONObject props = t.getJSONObject("inputSchema").optJSONObject("properties");
                if (props != null) {
                    props.remove("workspace");
                    props.remove("wait");
                    props.put("to", new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "string"))
                            .put("description", "The members' names"));
                }
            }
            out.put(t);
        }
        if (groups.length() > 0) {
            out.put(Tools.tool(MORE, "Load more phone tools when the task needs something the tools you have don't "
                            + "do. They are ready from your next step (a group you loaded already is in your tools). Groups: " + groups + ".",
                    new JSONObject().put("group", Tools.strProp("The group's name")), "group"));
        }
        return out;
    }

    /** more_tools: adds the group to the chat's tools. */
    static String more(Context c, JSONObject a) {
        Sessions.Session ses = caller(c);
        if (ses == null) return "Every tool is already there in this chat.";
        String want = a.optString("group").trim().toLowerCase(java.util.Locale.ROOT);
        String[] g = null;
        for (String[] x : GROUPS) if (x[0].equals(want)) g = x;
        // small models copy more of the description ("quick: set an alarm…"): the group named first
        if (g == null) for (String w : want.split("[^a-z]+")) {
            for (String[] x : GROUPS) if (g == null && x[0].equals(w)) g = x;
            if (g != null || !w.isEmpty()) break;
        }
        if (g == null) {
            StringBuilder names = new StringBuilder();
            for (String[] x : GROUPS) names.append(names.length() > 0 ? ", " : "").append(x[0]);
            return "No group \"" + want + "\". The groups: " + names + ".";
        }
        if ("browser".equals(g[0]) && !Browser.available(c)) {
            return "The background browser is off in Vexa's Settings, so there are no browser tools. Open web pages "
                    + "in the phone's browser with phone_open_app instead.";
        }
        // the group's tools that are on for this chat (Settings, or its Chat options → Tools); "advanced" is every
        // tool in no other group
        StringBuilder names = new StringBuilder();
        java.util.List<String> members = new java.util.ArrayList<>();
        if (g.length > 2) {
            for (int i = 2; i < g.length; i++) members.add(g[i]);
        } else {
            for (String[] sg : ToolSwitch.GROUPS) {
                for (int i = 1; i < sg.length; i++) {
                    if (!CORE.contains(sg[i]) && group(sg[i]).equals(g[0])) members.add(sg[i]);
                }
            }
        }
        for (String t : members) {
            if (!ToolSwitch.offered(c, t, ses)) continue;
            if ("browser".equals(g[0]) || !t.startsWith("browser_")) {
                names.append(names.length() > 0 ? ", " : "").append("phone_").append(t);
            }
        }
        if (names.length() == 0) {
            return "The user turned the " + g[0] + " tools off (Vexa's Settings → Tools and connections → Tools, or "
                    + "this chat's Chat options → Tools).";
        }
        boolean added = ses.liteGroups.add(g[0]);
        if (added) { // saved where the chat is (the main thread owns its messages)
            final ChatHub hub = ChatHub.get(c);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> hub.sessions.save(ses));
            CHANGED.set(true); // (only then: an already loaded group answers at once)
        }
        return (added ? "Loaded the " : "Already loaded: the ") + g[0] + " tools: " + names
                + (added ? ". They are ready from your next step." : ".");
    }
}
