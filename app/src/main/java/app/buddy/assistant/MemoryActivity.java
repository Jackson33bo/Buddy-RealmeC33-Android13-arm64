package app.buddy.assistant;

import android.app.Dialog;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import static app.buddy.assistant.Ui.*;

/**
 * Settings → Memory: what Buddy remembers, entry by entry: tap one to see it and delete it, or erase all. Protected:
 * agents can't press anything here.
 */
public class MemoryActivity extends Screen {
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
        TextView t = title(this, getString(R.string.memory_title), 18);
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
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        body.removeAllViews();
        note(R.string.memory_manage_info);
        List<Memory.Entry> all = Memory.all(MemoryLog.file(this));
        List<String> facts = Facts.all(MemoryLog.facts(this));
        List<Shortcuts.Entry> shortcuts = Shortcuts.all(MemoryLog.shortcuts(this));
        heading(R.string.memory_facts);
        if (facts.isEmpty()) note(R.string.memory_facts_empty);
        for (String f : facts) {
            item(f, () -> confirmSheet(this, f, null, getString(R.string.memory_delete_one), true, true, () -> {
                try {
                    Facts.remove(MemoryLog.facts(this), f);
                } catch (Exception ignored) {
                }
                render();
            }));
        }
        if (!shortcuts.isEmpty()) heading(R.string.memory_shortcuts);
        for (Shortcuts.Entry s : shortcuts) {
            item(s.task, () -> confirmSheet(this, s.task, null, getString(R.string.memory_delete_one), true, true, () -> {
                try {
                    Shortcuts.remove(MemoryLog.shortcuts(this), s.task);
                } catch (Exception ignored) {
                }
                render();
            }));
        }
        if (!all.isEmpty()) heading(R.string.memory_tasks);
        if (all.isEmpty() && facts.isEmpty() && shortcuts.isEmpty()) {
            note(R.string.memory_empty);
            return;
        }
        List<Memory.Entry> shown = new ArrayList<>(all);
        Collections.reverse(shown); // newest first
        DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Ui.locale(this));
        for (Memory.Entry e : shown) {
            LinearLayout r = listRow(this);
            r.setPaddingRelative(0, dp(this, 12), 0, dp(this, 12));
            LinearLayout col = column(this);
            col.addView(text(this, e.task, 15, TEXT));
            String sub = df.format(new Date(e.at)) + (e.ok() ? " · " + getString(R.string.memory_worked_tag) : "");
            col.addView(text(this, sub, 12, MUTED));
            r.addView(col, weight1());
            r.setOnClickListener(v -> manage(e));
            body.addView(r, full());
        }
        Button erase = button(this, getString(R.string.memory_clear), false);
        erase.setOnClickListener(v -> confirmSheet(this, getString(R.string.memory_clear),
                getString(R.string.memory_clear_text), getString(R.string.auto_delete), true, true, () -> {
                    MemoryLog.clear(this);
                    render();
                }));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 48));
        ep.topMargin = dp(this, 16);
        body.addView(erase, ep);
    }

    private void heading(int res) {
        TextView t = title(this, getString(res), 15);
        t.setPaddingRelative(0, dp(this, 16), 0, dp(this, 4));
        body.addView(t, full());
    }

    private void item(String label, Runnable tap) {
        LinearLayout r = listRow(this);
        r.setPaddingRelative(0, dp(this, 12), 0, dp(this, 12));
        r.addView(text(this, label, 15, TEXT), weight1());
        r.setOnClickListener(v -> tap.run());
        body.addView(r, full());
    }

    private void note(int res) {
        TextView t = text(this, getString(res), 13, MUTED);
        t.setPaddingRelative(0, dp(this, 4), 0, dp(this, 8));
        body.addView(t, full());
    }

    private void manage(Memory.Entry e) {
        LinearLayout c = column(this);
        c.addView(title(this, e.task, 18));
        if (!e.done.isEmpty()) c.addView(text(this, getString(R.string.memory_worked, e.done), 14, MUTED));
        if (!e.failed.isEmpty()) c.addView(text(this, getString(R.string.memory_failed, e.failed), 14, MUTED));
        if (!e.reply.isEmpty()) c.addView(text(this, getString(R.string.memory_reply, e.reply), 14, MUTED));
        if (!e.complaint.isEmpty()) c.addView(text(this, getString(R.string.memory_complaint, e.complaint), 14, MUTED));
        ScrollView sv = new ScrollView(this);
        sv.addView(c);
        Dialog d = bottomSheet(this, protect(sv));
        LinearLayout r = listRow(this);
        r.setPaddingRelative(0, dp(this, 14), 0, dp(this, 14));
        r.addView(text(this, getString(R.string.memory_delete_one), 16, TEXT), weight1());
        r.setOnClickListener(v -> {
            d.dismiss();
            MemoryLog.remove(this, e.at);
            render();
        });
        c.addView(r, full());
        d.show();
    }
}
