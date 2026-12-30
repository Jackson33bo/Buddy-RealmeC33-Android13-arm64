package app.buddy.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/**
 * Settings → Voice → "Check the microphone and the voice": what works here and what doesn't, in words the user can send
 * on. The microphone by itself, then the recognizer, then the voice, one after another. Main thread.
 */
final class VoiceCheck {
    private static final int MIC_MS = 2500, HEAR_MS = 7000, SAY_MS = 6000;

    private final Activity a;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final StringBuilder report = new StringBuilder();
    private final AlertDialog d;
    private boolean closed, heard;
    private volatile float peak;

    static void run(Activity a) {
        if (!Voice.micAllowed(a)) {
            a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 0);
            return;
        }
        new VoiceCheck(a).microphone();
    }

    private VoiceCheck(Activity a) {
        this.a = a;
        d = new AlertDialog.Builder(a).setTitle(R.string.voice_check).setMessage("…")
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.voice_check_copy, null).create();
        d.setOnDismissListener(x -> {
            closed = true;
            Voice.stopListening();
            Voice.stopSpeaking();
        });
        d.show();
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> a.getSystemService(android.content.ClipboardManager.class)
                .setPrimaryClip(android.content.ClipData.newPlainText("Buddy", report)));
    }

    private void line(int id, Object... args) {
        report.append(report.length() > 0 ? "\n\n" : "").append(a.getString(id, args));
        d.setMessage(report);
    }

    private void now(int id) {
        d.setMessage((report.length() > 0 ? report + "\n\n" : "") + a.getString(id));
    }

    private void microphone() {
        Voice.stopListening();
        Voice.stopSpeaking();
        now(R.string.voice_check_speak);
        MicServer.Capture k = MicServer.capture(a.getApplicationContext(), v -> peak = Math.max(peak, v));
        main.postDelayed(() -> {
            if (k != null) k.end();
            if (closed) return;
            if (k == null) line(R.string.voice_check_mic_no);
            else line(peak > 0.15f ? R.string.voice_check_mic_ok : R.string.voice_check_mic_silent, Math.round(peak * 100));
            main.postDelayed(this::recognizer, 400); // (the microphone is let go first)
        }, k == null ? 0 : MIC_MS);
    }

    private void recognizer() {
        if (closed) return;
        List<String> all = Voice.recognizers(a);
        line(R.string.voice_check_services, all.isEmpty() ? "–" : String.join(", ", all), Voice.chosenRecognizer(a));
        now(R.string.voice_check_speak);
        String err = Voice.listen(a, new Voice.Listener() {
            @Override
            public void onPartial(String text) {
            }

            @Override
            public void onFinal(String text) {
                hearing(a.getString(R.string.voice_check_heard, text));
            }

            @Override
            public void onEnd(String message) {
                hearing(a.getString(R.string.voice_check_not_heard, message == null ? "–" : message));
            }

            @Override
            public void onLevel(float level) {
            }

            @Override
            public void onStatus(String status) {
            }
        });
        if (err != null) hearing(a.getString(R.string.voice_check_not_heard, err));
        else main.postDelayed(() -> {
            if (heard || closed) return;
            Voice.finishListening();
            main.postDelayed(() -> hearing(a.getString(R.string.voice_check_not_heard, "…")), 3000);
        }, HEAR_MS);
    }

    private void hearing(String said) {
        if (heard || closed) return;
        heard = true;
        report.append("\n\n").append(said);
        d.setMessage(report);
        Voice.stopListening();
        main.postDelayed(this::voice, 300);
    }

    private void voice() {
        if (closed) return;
        StringBuilder names = new StringBuilder();
        for (String[] e : Voice.engines(a)) names.append(names.length() > 0 ? ", " : "").append(e[1]);
        AudioManager am = a.getSystemService(AudioManager.class);
        int volume = Math.round(am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)));
        String engine = Voice.wantedEngine(a);
        line(R.string.voice_check_voices, names.length() == 0 ? "–" : names, engine == null ? "–" : Voice.engineLabel(a, engine), volume);
        Voice.speak(a, a.getString(R.string.setup_voice_sample));
        main.postDelayed(() -> {
            if (closed) return;
            line(Voice.phoneVoiceReady() ? R.string.voice_check_said : R.string.voice_check_not_said);
            if (!Prefs.speakReplies(a)) line(R.string.voice_check_read_off);
        }, SAY_MS);
    }
}
