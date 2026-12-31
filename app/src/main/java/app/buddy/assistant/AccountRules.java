package app.buddy.assistant;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The rules of Buddy's own account (see Account), in plain Java so they're tested on a computer: which sites the user
 * may approve, when a page is on an approved one, and the passwords Buddy makes.
 */
final class AccountRules {
    /** Banks, payments and gambling: never, even if the user adds them. */
    private static final Pattern MONEY = Pattern.compile("bank|banco|banca|caixa|paypal|bizum|revolut|bbva|santander|"
            + "sabadell|unicaja|kutxa|abanca|ibercaja|openbank|evobanco|cajamar|cajarural|wise\\.com|n26|stripe|klarna|"
            + "wallet|crypto|binance|coinbase|kraken|casino|poker|apuestas|bet365|bwin|codere|trading|broker|"
            + "(^|\\.)(ing|inversis|myinvestor)\\.(es|com)$|pay\\.");
    /** Endings anyone can get a name under: approving one of these alone would approve strangers' sites. */
    private static final Pattern SHARED = Pattern.compile("(com|net|org|edu|gob|gov|co|ac)\\.[a-z]{2}|github\\.io|"
            + "gitlab\\.io|blogspot\\.com|wordpress\\.com|web\\.app|firebaseapp\\.com|herokuapp\\.com|netlify\\.app|"
            + "vercel\\.app|pages\\.dev|workers\\.dev|appspot\\.com|azurewebsites\\.net|cloudfront\\.net|amazonaws\\.com|"
            + "weebly\\.com|wixsite\\.com|000webhostapp\\.com|duckdns\\.org|ngrok\\.io|ngrok-free\\.app");
    private static final Pattern HOST = Pattern.compile("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*"
            + "\\.[a-z][a-z0-9-]*[a-z0-9]");

    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz", UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ", DIGITS = "23456789";
    /** Ones an address or a form body doesn't re-encode, so a password is found wherever it shows up. */
    private static final String SYMBOLS = "-_.*";

    private AccountRules() {
    }

    /** What the user typed ("https://www.Example.com/signup") as a site ("example.com"), or null if it isn't one. */
    static String site(String typed) {
        if (typed == null) return null;
        String s = typed.trim().toLowerCase(Locale.ROOT);
        int i = s.indexOf("://");
        if (i >= 0) s = s.substring(i + 3);
        s = s.split("[/?#]", 2)[0];
        if (s.indexOf('@') >= 0 || s.indexOf(':') >= 0) return null;
        if (s.startsWith("www.")) s = s.substring(4);
        if (!HOST.matcher(s).matches() || SHARED.matcher(s).matches()) return null;
        return s;
    }

    static boolean money(String host) {
        return host != null && MONEY.matcher(host.toLowerCase(Locale.ROOT)).find();
    }

    /** The approved site an address is on, or null: https only, the site itself or a name under it. */
    static String match(String url, Iterable<String> sites) {
        if (url == null) return null;
        String host;
        try {
            java.net.URI u = new java.net.URI(url);
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getRawUserInfo() != null) return null;
            host = u.getHost();
        } catch (Exception e) {
            return null;
        }
        if (host == null) return null;
        host = host.toLowerCase(Locale.ROOT);
        if (money(host)) return null;
        for (String s : sites) {
            if (host.equals(s) || host.endsWith("." + s)) return s;
        }
        return null;
    }

    static boolean email(String s) {
        return s != null && s.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}");
    }

    /** 16 characters with a lower-case letter, a capital, a digit and a symbol, as most sites ask. */
    static String password(SecureRandom random) {
        String all = LOWER + UPPER + DIGITS + SYMBOLS;
        char[] p = new char[16];
        for (int i = 0; i < p.length; i++) p[i] = all.charAt(random.nextInt(all.length()));
        // one of each, at four different places (a letter first: some forms want that)
        p[0] = pick(random, LOWER);
        int a = 1 + random.nextInt(5), b = 6 + random.nextInt(5), c = 11 + random.nextInt(5);
        p[a] = pick(random, UPPER);
        p[b] = pick(random, DIGITS);
        p[c] = pick(random, SYMBOLS);
        return new String(p);
    }

    private static char pick(SecureRandom r, String from) {
        return from.charAt(r.nextInt(from.length()));
    }

    /** The text with every one of these passwords hidden. */
    static String scrub(String text, Iterable<String> passwords) {
        if (text == null) return null;
        for (String p : passwords) {
            if (p != null && !p.isEmpty()) text = text.replace(p, "••••••");
        }
        return text;
    }

    private static final java.util.regex.Pattern VERIFY = java.util.regex.Pattern.compile(
            "https://accounts\\.google\\.com/(?:v\\d+/)?signin/continue\\?[^\\s\"'<>)]+");

    /** Google's page to verify an account, in what Antigravity said when Google refused the sign-in for that; or null. */
    static String verifyPage(String said) {
        java.util.regex.Matcher m = VERIFY.matcher(said == null ? "" : said);
        String last = null;
        while (m.find()) last = m.group();
        return last;
    }
}
