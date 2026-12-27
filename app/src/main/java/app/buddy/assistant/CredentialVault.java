package app.buddy.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Local credential vault. Metadata contains no password; username and password are encrypted by Secrets
 * with an Android Keystore AES-GCM key. Matching credentials are supplied to Android's Autofill framework for a suggestion; the target app receives
 * field values only if the user selects Buddy's suggestion. They are never exposed to the AI agent or MCP tools.
 */
final class CredentialVault {
    private static final String PREFS = "credential_vault";
    private static final String INDEX = "entries";

    static final class Entry {
        final String id, label, scope;
        Entry(String id, String label, String scope) {
            this.id = id; this.label = label; this.scope = scope;
        }
    }

    private CredentialVault() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static synchronized List<Entry> entries(Context c) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(INDEX, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Entry(o.getString("id"), o.getString("label"), o.getString("scope")));
            }
        } catch (Exception ignored) {}
        return out;
    }

    static synchronized void add(Context c, String label, String scope, String username, String password) throws Exception {
        String id = UUID.randomUUID().toString();
        JSONObject secret = new JSONObject();
        secret.put("username", username);
        secret.put("password", password);
        Secrets.put(c, "credential:" + id, secret.toString());

        JSONArray a = new JSONArray();
        for (Entry e : entries(c)) {
            JSONObject o = new JSONObject();
            o.put("id", e.id); o.put("label", e.label); o.put("scope", e.scope);
            a.put(o);
        }
        JSONObject meta = new JSONObject();
        meta.put("id", id); meta.put("label", label); meta.put("scope", scope.toLowerCase(java.util.Locale.ROOT));
        a.put(meta);
        prefs(c).edit().putString(INDEX, a.toString()).commit();
    }

    static synchronized JSONObject secret(Context c, String id) {
        String value = Secrets.get(c, "credential:" + id);
        if (value == null) return null;
        try { return new JSONObject(value); } catch (Exception e) { return null; }
    }

    static synchronized void remove(Context c, String id) {
        Secrets.remove(c, "credential:" + id);
        JSONArray a = new JSONArray();
        for (Entry e : entries(c)) {
            if (e.id.equals(id)) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("id", e.id); o.put("label", e.label); o.put("scope", e.scope);
                a.put(o);
            } catch (Exception ignored) {}
        }
        prefs(c).edit().putString(INDEX, a.toString()).commit();
    }
}
