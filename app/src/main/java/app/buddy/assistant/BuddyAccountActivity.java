package app.buddy.assistant;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import static app.buddy.assistant.Ui.*;

/**
 * Settings → Buddy's account: its email, the sites it may register on, and the passwords the app made (see BuddyAccount).
 * Protected: agents can't press anything here, and the screen can't be captured.
 */
public class BuddyAccountActivity extends Screen {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root = column(this);
        root.setBackgroundColor(BG);
        LinearLayout top = row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPaddingRelative(dp(this, 4), dp(this, 4), dp(this, 16), dp(this, 4));
        ImageButton back = iconButton(this, R.drawable.ms_arrow_back, getString(R.string.perms_back));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView t = title(this, getString(R.string.account_title), 18);
        t.setPaddingRelative(dp(this, 6), 0, 0, 0);
        top.addView(t, weight1());
        root.addView(top, full());
        ScrollView sv = new ScrollView(this);
        body = column(this);
        body.setPaddingRelative(dp(this, 20), dp(this, 4), dp(this, 20), dp(this, 32));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);
        frame.setFitsSystemWindows(true);
        frame.addView(root);
        setContentView(protect(frame));
        render();
    }

    private void render() {
        body.removeAllViews();
        note(R.string.account_info);

        heading(R.string.account_email);
        EditText email = field(BuddyAccount.email(this), "buddy@…",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        body.addView(email, full());
        action(R.string.account_save, () -> {
            String s = email.getText().toString().trim();
            if (!s.isEmpty() && !AccountRules.email(s)) {
                toast(R.string.account_bad_email);
                return;
            }
            BuddyAccount.setEmail(this, s);
            toast(R.string.account_saved);
        });

        heading(R.string.account_sites);
        List<String> sites = BuddyAccount.sites(this);
        if (sites.isEmpty()) note(R.string.account_no_sites);
        for (String site : sites) {
            entry(site, () -> confirmSheet(this, site, getString(R.string.account_remove_text),
                    getString(R.string.account_remove), true, true, () -> {
                        BuddyAccount.removeSite(this, site);
                        render();
                    }));
        }
        EditText add = field("", getString(R.string.account_site_hint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(add, full());
        action(R.string.account_add, () -> {
            String site = AccountRules.site(add.getText().toString());
            if (site == null || AccountRules.money(site)) {
                toast(R.string.account_bad_site);
                return;
            }
            BuddyAccount.addSite(this, site);
            render();
        });

        heading(R.string.account_apps);
        List<String> apps = BuddyAccount.apps(this);
        if (apps.isEmpty()) note(R.string.account_no_sites);
        for (String pkg : apps) {
            entry(label(pkg), () -> confirmSheet(this, label(pkg), getString(R.string.account_remove_text),
                    getString(R.string.account_remove), true, true, () -> {
                        BuddyAccount.setApp(this, pkg, false);
                        render();
                    }));
        }
        action(R.string.account_add_app, this::pickApp);

        List<String> saved = BuddyAccount.saved(this);
        if (saved.isEmpty()) return;
        heading(R.string.account_passwords);
        note(R.string.account_passwords_info);
        for (String site : saved) entry(label(site), () -> show(site));
    }

    /** An app's name for its package (with or without "app:"); a site stays as it is. */
    private String label(String key) {
        String pkg = key.startsWith("app:") ? key.substring(4) : key;
        try {
            return String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return pkg;
        }
    }

    /** The phone's apps, without banking or payment ones and browsers (those go by the list of sites). */
    private void pickApp() {
        LinearLayout c = column(this);
        c.addView(title(this, getString(R.string.account_add_app), 18));
        Dialog d = bottomSheet(this, protect(c));
        java.util.TreeMap<String, String> apps = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(launcher, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || BuddyAccount.apps(this).contains(pkg) || Guard.moneyApp(this, pkg)
                    || AccountRules.money(pkg) || Guard.browser(this, pkg)) continue;
            apps.put(r.loadLabel(getPackageManager()) + "\u0000" + pkg, pkg);
        }
        for (String pkg : apps.values()) {
            LinearLayout r = listRow(this);
            r.setPaddingRelative(0, dp(this, 14), 0, dp(this, 14));
            r.addView(text(this, label(pkg), 15, TEXT), weight1());
            r.setOnClickListener(v -> {
                BuddyAccount.setApp(this, pkg, true);
                d.dismiss();
                render();
            });
            c.addView(r, full());
        }
        d.show();
    }

    private void show(String site) {
        String password = BuddyAccount.password(this, site);
        LinearLayout c = column(this);
        c.addView(title(this, label(site), 18));
        TextView p = text(this, password == null ? "—" : password, 18, TEXT);
        p.setTypeface(mono(this, 400));
        p.setPaddingRelative(0, dp(this, 12), 0, dp(this, 12));
        c.addView(p);
        Button copy = button(this, getString(R.string.account_copy), true);
        c.addView(copy, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48)));
        Button forget = button(this, getString(R.string.account_forget), false);
        forget.setTextColor(ERR);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48));
        fp.topMargin = dp(this, 8);
        c.addView(forget, fp);
        Dialog d = bottomSheet(this, protect(c));
        if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        copy.setOnClickListener(v -> {
            ClipData clip = ClipData.newPlainText(site, password == null ? "" : password);
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
            clip.getDescription().setExtras(extras);
            getSystemService(ClipboardManager.class).setPrimaryClip(clip);
            d.dismiss();
        });
        forget.setOnClickListener(v -> {
            d.dismiss();
            confirmSheet(this, site, getString(R.string.account_forget_text), getString(R.string.account_forget), true,
                    true, () -> {
                        BuddyAccount.forget(this, site);
                        render();
                    });
        });
        d.show();
    }

    private void heading(int id) {
        TextView t = title(this, getString(id), 15);
        t.setPaddingRelative(0, dp(this, 20), 0, dp(this, 8));
        body.addView(t);
    }

    private void note(int id) {
        TextView t = text(this, getString(id), 14, MUTED);
        t.setPaddingRelative(0, dp(this, 4), 0, dp(this, 4));
        body.addView(t);
    }

    private void entry(String site, Runnable tap) {
        LinearLayout r = listRow(this);
        r.setPaddingRelative(0, dp(this, 14), 0, dp(this, 14));
        r.addView(text(this, site, 15, TEXT), weight1());
        r.setOnClickListener(v -> tap.run());
        body.addView(r, full());
    }

    private EditText field(String value, String hint, int type) {
        EditText et = new EditText(this);
        caret(et);
        et.setInputType(type);
        et.setText(value);
        et.setHint(hint);
        et.setHintTextColor(MUTED);
        et.setTextColor(TEXT);
        et.setTextSize(15);
        et.setPaddingRelative(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        et.setBackground(outlined(this, BG, 12, OUTLINE, 1));
        return et;
    }

    private void action(int label, Runnable run) {
        Button b = button(this, getString(label), true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48));
        p.topMargin = dp(this, 8);
        body.addView(b, p);
        b.setOnClickListener(v -> run.run());
    }

    private void toast(int id) {
        Toast.makeText(this, id, Toast.LENGTH_SHORT).show();
    }
}
