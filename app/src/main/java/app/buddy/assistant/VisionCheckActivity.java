package app.buddy.assistant;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * "Test screen vision" in Settings: steps aside, describes the screen behind with what is installed, comes back. Not exported; CI also starts it
 * (as root) with extras: download (fetch the local model), watch (seconds), gemini (a key: choose Gemini with it,
 * "" goes back to automatic and forgets it).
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
            return;
        }
        out.setText(R.string.vision_test_running);
        boolean download = getIntent().getBooleanExtra("download", false);
        int watch = getIntent().getIntExtra("watch", 0);
        String gemini = getIntent().getStringExtra("gemini");
        new Thread(() -> {
            try {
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
}
