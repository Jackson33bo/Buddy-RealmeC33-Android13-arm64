package app.buddy.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Buddy's own account, to register on web sites while the user is away: an email address made for Buddy, the sites
 * the user approved, and a password per site that the app makes and keeps (Secrets: encrypted, on this phone only,
 * not in backups). Agents never get a password: the app writes it into the page (see BrowserTools.accountFill).
 */
final class BuddyAccount {
    private BuddyAccount() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("account", Context.MODE_PRIVATE);
    }

    static String email(Context c) {
        return sp(c).getString("email", "");
    }

    static void setEmail(Context c, String email) {
        sp(c).edit().putString("email", email.trim()).apply();
    }

    static List<String> sites(Context c) {
        return new ArrayList<>(new TreeSet<>(sp(c).getStringSet("sites", new TreeSet<>())));
    }

    static synchronized void addSite(Context c, String site) {
        TreeSet<String> s = new TreeSet<>(sites(c));
        s.add(site);
        sp(c).edit().putStringSet("sites", s).apply();
    }

    /** No more registering there. Its password stays: the account on the site still exists. */
    static synchronized void removeSite(Context c, String site) {
        TreeSet<String> s = new TreeSet<>(sites(c));
        s.remove(site);
        sp(c).edit().putStringSet("sites", s).apply();
    }

    /** The apps (packages) the user allowed Buddy's account in. */
    static List<String> apps(Context c) {
        return new ArrayList<>(new TreeSet<>(sp(c).getStringSet("apps", new TreeSet<>())));
    }

    static synchronized void setApp(Context c, String pkg, boolean allowed) {
        TreeSet<String> s = new TreeSet<>(apps(c));
        if (allowed) s.add(pkg);
        else s.remove(pkg);
        sp(c).edit().putStringSet("apps", s).apply();
    }

    /** The sites (and "app:" apps) with a password of Buddy's. */
    static List<String> saved(Context c) {
        return new ArrayList<>(new TreeSet<>(sp(c).getStringSet("saved", new TreeSet<>())));
    }

    static String password(Context c, String site) {
        return Secrets.get(c, "account_pw:" + site);
    }

    /** The site's password, made and kept the first time. */
    static synchronized String passwordFor(Context c, String site) throws Exception {
        String p = password(c, site);
        if (p != null) return p;
        p = AccountRules.password(new SecureRandom());
        Secrets.put(c, "account_pw:" + site, p);
        TreeSet<String> s = new TreeSet<>(saved(c));
        s.add(site);
        sp(c).edit().putStringSet("saved", s).apply();
        return p;
    }

    static synchronized void forget(Context c, String site) {
        Secrets.remove(c, "account_pw:" + site);
        TreeSet<String> s = new TreeSet<>(saved(c));
        s.remove(site);
        sp(c).edit().putStringSet("saved", s).apply();
    }

    static List<String> passwords(Context c) {
        List<String> all = new ArrayList<>();
        for (String site : saved(c)) {
            String p = password(c, site);
            if (p != null) all.add(p);
        }
        return all;
    }
}
