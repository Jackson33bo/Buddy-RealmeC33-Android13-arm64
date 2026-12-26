package app.buddy.assistant;

import android.app.Dialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import static app.buddy.assistant.Ui.*;

/**
 * Settings → Automations: the user's own "when this happens, do that" (see Automations). A new one is picked in steps:
 * when, its detail, what Buddy does, its detail. Tap one to try or delete it. Protected: agents can't press anything.
 */
public class AutomationsActivity extends Screen {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column(this);
        root.setBackgroundColor(BG);
        LinearLayout top = row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPaddingRelative(dp(this, 4), dp(this, 4), dp(this, 16), dp(this, 4));
        ImageButton back = iconButton(this, R.drawable.ms_arrow_back, getString(R.string.perms_back));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView t = title(this, getString(R.string.auto_title), 18);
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
        setContentView(protect(frame)); // only the user makes, changes and runs them
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        body.removeAllViews();
        note(R.string.auto_info);
        if (BuddyService.get() == null) note(R.string.auto_no_service);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled()) note(R.string.auto_no_notifications);
        Button add = button(this, getString(R.string.auto_new), true);
        add.setOnClickListener(v -> pickWhen());
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48));
        ap.topMargin = dp(this, 8);
        ap.bottomMargin = dp(this, 12);
        body.addView(add, ap);
        List<Automations.Item> items = Automations.all(this);
        if (items.isEmpty()) note(R.string.auto_empty);
        for (Automations.Item item : items) {
            LinearLayout r = switchRow(this, item.when(this), item.what(this), item.on, on -> {
                item.on = on;
                Automations.put(this, item);
            });
            // the switch turns it on and off; holding the row opens it
            r.setOnLongClickListener(v -> {
                manage(item);
                return true;
            });
            body.addView(r, full());
        }
        if (!items.isEmpty()) note(R.string.auto_hold);
    }

    private void note(int res) {
        TextView t = text(this, getString(res), 13, MUTED);
        t.setPaddingRelative(0, dp(this, 4), 0, dp(this, 4));
        body.addView(t, full());
    }

    private void manage(Automations.Item item) {
        LinearLayout c = column(this);
        c.addView(title(this, item.when(this), 18));
        c.addView(text(this, item.what(this), 14, MUTED));
        Dialog d = sheet(c);
        choice(c, getString(R.string.auto_try), () -> {
            d.dismiss();
            Automations.tryNow(this, item);
        });
        choice(c, getString(R.string.auto_delete), () -> {
            d.dismiss();
            Automations.delete(this, item);
            render();
        });
        d.show();
    }

    /** A protected sheet around the content; the caller adds its rows and shows it. */
    private Dialog sheet(LinearLayout c) {
        ScrollView sv = new ScrollView(this);
        sv.addView(c);
        return bottomSheet(this, protect(sv));
    }

    private void choice(LinearLayout into, String label, Runnable picked) {
        LinearLayout r = listRow(this);
        r.setPaddingRelative(0, dp(this, 14), 0, dp(this, 14));
        r.addView(text(this, label, 16, TEXT), weight1());
        r.setOnClickListener(v -> picked.run());
        into.addView(r, full());
    }

    /** A sheet of choices: labels and, in the same order, what each does. */
    private void pick(int heading, List<String> labels, List<Runnable> actions) {
        LinearLayout c = column(this);
        c.addView(title(this, getString(heading), 18));
        Dialog d = sheet(c);
        for (int i = 0; i < labels.size(); i++) {
            Runnable a = actions.get(i);
            choice(c, labels.get(i), () -> {
                d.dismiss();
                a.run();
            });
        }
        d.show();
    }

    private void pickWhen() {
        String[] types = {Automations.TIME, Automations.CHARGER_ON, Automations.CHARGER_OFF, Automations.BATTERY_LOW,
                Automations.BATTERY_HIGH, Automations.HEADSET_ON, Automations.HEADSET_OFF, Automations.WIFI_ON,
                Automations.WIFI_OFF, Automations.APP};
        int[] names = {R.string.auto_time, R.string.event_charger_on, R.string.event_charger_off, R.string.auto_low,
                R.string.auto_high, R.string.auto_headset_on, R.string.auto_headset_off, R.string.event_wifi_on,
                R.string.event_wifi_off, R.string.auto_app};
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (int i = 0; i < types.length; i++) {
            String type = types[i];
            labels.add(getString(names[i]));
            actions.add(() -> detail(type));
        }
        pick(R.string.auto_when, labels, actions);
    }

    private void detail(String type) {
        Automations.Item item = new Automations.Item();
        item.type = type;
        if (Automations.TIME.equals(type)) {
            Calendar now = Calendar.getInstance();
            new TimePickerDialog(this, (v, h, m) -> {
                item.minute = h * 60 + m;
                pickDays(item);
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE),
                    android.text.format.DateFormat.is24HourFormat(this)).show();
        } else if (Automations.BATTERY_LOW.equals(type) || Automations.BATTERY_HIGH.equals(type)) {
            int[] levels = Automations.BATTERY_LOW.equals(type) ? new int[]{10, 15, 20, 30, 50} : new int[]{80, 90, 100};
            List<String> labels = new ArrayList<>();
            List<Runnable> actions = new ArrayList<>();
            for (int level : levels) {
                labels.add(level + " %");
                actions.add(() -> {
                    item.level = level;
                    pickWhat(item);
                });
            }
            pick(R.string.auto_level, labels, actions);
        } else if (Automations.APP.equals(type)) {
            pickApp(R.string.auto_which_app, pkg -> {
                item.pkg = pkg;
                pickWhat(item);
            });
        } else pickWhat(item);
    }

    private void pickDays(Automations.Item item) {
        LinearLayout c = column(this);
        c.addView(title(this, getString(R.string.auto_days), 18));
        Dialog d = sheet(c);
        String[] names = new java.text.DateFormatSymbols(Ui.locale(this)).getWeekdays();
        int[] days = {Schedules.Plan.EVERY_DAY};
        Button next = button(this, getString(R.string.auto_next), true);
        for (int day : Schedules.week()) {
            int bit = 1 << (day - 1);
            c.addView(switchRow(this, names[day], null, true, on -> {
                days[0] = on ? days[0] | bit : days[0] & ~bit;
                next.setEnabled(days[0] != 0);
            }), full());
        }
        c.addView(next, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48)));
        next.setOnClickListener(v -> {
            d.dismiss();
            item.days = days[0];
            pickWhat(item);
        });
        d.show();
    }

    private void pickWhat(Automations.Item item) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.auto_notify));
        actions.add(() -> {
            item.action = Automations.NOTIFY;
            write(item, R.string.auto_notify_hint);
        });
        labels.add(getString(R.string.auto_open));
        actions.add(() -> {
            item.action = Automations.OPEN;
            pickApp(R.string.auto_which_app, pkg -> {
                item.app = pkg;
                save(item);
            });
        });
        labels.add(getString(R.string.auto_play));
        actions.add(() -> {
            item.action = Automations.PLAY;
            pickApp(R.string.auto_which_app, pkg -> {
                item.app = pkg;
                write(item, R.string.auto_play_hint);
            });
        });
        labels.add(getString(R.string.auto_ask));
        actions.add(() -> {
            item.action = Automations.ASK;
            write(item, R.string.auto_ask_hint);
        });
        pick(R.string.auto_what, labels, actions);
    }

    private interface Picked {
        void app(String pkg);
    }

    private void pickApp(int heading, Picked picked) {
        android.content.pm.PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        for (ResolveInfo ri : AppNames.launchables(pm)) {
            if (getPackageName().equals(ri.activityInfo.packageName)) continue;
            apps.add(new String[]{AppNames.of(pm, ri), ri.activityInfo.packageName});
        }
        java.text.Collator order = java.text.Collator.getInstance(Ui.locale(this));
        apps.sort((a, b) -> order.compare(a[0], b[0]));
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (String[] a : apps) {
            labels.add(a[0]);
            actions.add(() -> picked.app(a[1]));
        }
        pick(heading, labels, actions);
    }

    private void write(Automations.Item item, int hint) {
        LinearLayout c = column(this);
        c.addView(title(this, getString(hint), 18));
        EditText in = new EditText(this);
        in.setTextColor(TEXT);
        in.setHintTextColor(MUTED);
        in.setMinLines(2);
        in.setMaxLines(5);
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
        caret(in);
        c.addView(in, full());
        Button ok = button(this, getString(R.string.auto_save), true);
        c.addView(ok, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48)));
        Dialog d = sheet(c);
        ok.setOnClickListener(v -> {
            String s = in.getText().toString().trim();
            if (s.isEmpty()) return;
            d.dismiss();
            item.text = s;
            save(item);
        });
        d.show();
    }

    private void save(Automations.Item item) {
        Automations.put(this, item);
        render();
    }
}
