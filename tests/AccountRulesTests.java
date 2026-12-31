package app.buddy.assistant;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;

public final class AccountRulesTests {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        check("example.com".equals(AccountRules.site(" https://www.Example.com/signup?a=1 ")), "site from address");
        check("foro.example.es".equals(AccountRules.site("foro.example.es")), "plain site");
        for (String bad : new String[]{"com", "co.uk", "com.es", "github.io", "localhost", "192.168.1.1",
                "a@b.com", "example.com:8080", "", null}) {
            check(AccountRules.site(bad) == null, "not a site: " + bad);
        }
        List<String> sites = Arrays.asList("example.com", "mybank.com", "paypal.com");
        check("example.com".equals(AccountRules.match("https://example.com/x", sites)), "exact");
        check("example.com".equals(AccountRules.match("https://login.example.com/", sites)), "subdomain");
        for (String bad : new String[]{"http://example.com/", "https://example.com.evil.net/", "https://badexample.com/",
                "https://example.com@evil.net/", "https://evil.net/?u=https://example.com", "about:blank",
                "https://mybank.com/", "https://paypal.com/"}) {
            check(AccountRules.match(bad, sites) == null, "no match: " + bad);
        }
        check(AccountRules.money("www.caixabank.es") && AccountRules.money("ing.es") && AccountRules.money("pay.google.com"), "money");
        check(!AccountRules.money("booking.com") && !AccountRules.money("duolingo.com") && !AccountRules.money("steampowered.com"), "not money");
        check(AccountRules.email("buddy.de.jose@gmail.com") && !AccountRules.email("jose@") && !AccountRules.email("a b@c.de"), "email");
        SecureRandom r = new SecureRandom();
        String last = "";
        for (int i = 0; i < 2000; i++) {
            String p = AccountRules.password(r);
            check(p.length() == 16 && p.matches("[a-z].*") && p.matches(".*[A-Z].*") && p.matches(".*[0-9].*")
                    && p.matches(".*[-_.*].*") && p.matches("[A-Za-z0-9._*-]+") && !p.equals(last), "password " + p);
            last = p;
        }
        check("u=••••••&x".equals(AccountRules.scrub("u=Ab3-secret&x", Arrays.asList("Ab3-secret", ""))), "scrub");
        String page = "https://accounts.google.com/v3/signin/continue?plt=Ab-1_x&continue=https://developers.google.com/gemini-code-assist/auth/auth_success_gemini&authuser";
        check(page.equals(AccountRules.verifyPage("Error: verify your account (" + page + ")\r\n")), "Google's account check");
        check(AccountRules.verifyPage("https://accounts.google.com/o/oauth2/auth?x=1") == null && AccountRules.verifyPage(null) == null
                && AccountRules.verifyPage("https://accounts.google.com.evil.com/signin/continue?x=1") == null, "not any page");
        System.out.println("AccountRulesTests ok");
    }
}
