package app.buddy.assistant;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * "Buddy": while the switch is on, the screen is on and unlocked and nothing else is using the voice, the
 * microphone goes to a small keyword spotter on this phone (native/kws.c, sherpa-onnx), a process of its own. Nothing
 * is kept or sent. Hearing the phrase starts listening as the assistant button does.
 */
final class WakeWord implements Runnable {
    static final String TAG = "BuddyWake";
    /** The sherpa-onnx release tools/kws.sh takes; the helper checks it. */
    private static final String SHERPA = "2.0.1";
    private static final String THRESHOLD = "0.1";
    private static final String[] FILES = {"libsherpa-onnx-c-api.so", "libonnxruntime.so", "encoder.int8.onnx",
            "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt", "keywords.txt"};

    private final Context c;
    private volatile boolean stopped;
    private volatile boolean heard;
    private Process helper;
    /** The word the helper is listening for. */
    private String spoken = "";

    /** Whether this build carries the model (tools/kws.sh): a Gradle build doesn't. */
    static boolean built(Context c) {
        try {
            String[] in = c.getAssets().list("kws");
            return in != null && java.util.Arrays.asList(in).contains("encoder.int8.onnx");
        } catch (java.io.IOException e) {
            return false;
        }
    }

    WakeWord(Context c) {
        this.c = c.getApplicationContext();
    }

    void stop() {
        stopped = true;
        end();
    }

    @Override
    public void run() {
        AudioRecord mic = null;
        byte[] buf = new byte[3200]; // 100 ms
        long blocks = 0;
        try {
            File dir = unpack();
            while (!stopped) {
                if (heard) {
                    heard = false;
                    release(mic);
                    mic = null;
                    wake();
                    continue;
                }
                if (!free()) {
                    release(mic);
                    mic = null;
                    end(); // no memory held while it can't be used for long
                    Thread.sleep(1500);
                    continue;
                }
                if (!spoken.equals(Prefs.wakeName(c))) { // changed in Settings: listen for the new one
                    end();
                    writeKeywords(dir);
                }
                if (helper == null || !helper.isAlive()) start(dir);
                if (mic == null) {
                    mic = open();
                    if (mic == null) {
                        Thread.sleep(3000);
                        continue;
                    }
                }
                int n = mic.read(buf, 0, buf.length);
                if (n < 0) {
                    release(mic);
                    mic = null;
                    continue;
                }
                OutputStream out = helper.getOutputStream();
                out.write(buf, 0, n);
                out.flush();
                if (++blocks == 30) {
                    android.media.AudioRecordingConfiguration now = mic.getActiveRecordingConfiguration();
                    Log.i(TAG, "listening, silenced=" + (now == null ? "unknown" : now.isClientSilenced()));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            if (!stopped) {
                Log.w(TAG, "stopped", e);
                WakeService.failed(c); // the switch mustn't stay on with nothing listening
            }
        } finally {
            release(mic);
            end();
        }
    }

    /** Is the microphone ours to take now? Screen on and unlocked, no call, no voice of Buddy's own going on. */
    private boolean free() {
        android.os.PowerManager pm = c.getSystemService(android.os.PowerManager.class);
        android.app.KeyguardManager lock = c.getSystemService(android.app.KeyguardManager.class);
        AudioManager audio = c.getSystemService(AudioManager.class);
        return BuddyService.get() != null && pm.isInteractive() && !lock.isKeyguardLocked()
                && audio.getMode() == AudioManager.MODE_NORMAL && !Voice.listening() && !CodexLive.on();
    }

    private AudioRecord open() {
        if (c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
        int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        try {
            AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 32000));
            if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                r.release();
                return null;
            }
            r.startRecording();
            return r;
        } catch (Exception e) {
            Log.w(TAG, "microphone", e);
            return null;
        }
    }

    private static void release(AudioRecord r) {
        if (r == null) return;
        try {
            r.stop();
        } catch (Exception ignored) {
        }
        r.release();
    }

    /** The model and libraries, copied out of the APK once per version into Buddy's own folder. */
    private File unpack() throws java.io.IOException {
        File dir = new File(c.getNoBackupFilesDir(), "kws-" + BuildInfo.VERSION_CODE);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("can't create " + dir);
        byte[] buf = new byte[64 * 1024];
        for (String name : FILES) {
            File to = new File(dir, name);
            if ("keywords.txt".equals(name)) continue; // written from the user's word (writeKeywords)
            if (to.isFile()) continue;
            File part = new File(dir, name + ".part");
            try (InputStream in = c.getAssets().open("kws/" + name); OutputStream out = new FileOutputStream(part)) {
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (name.endsWith(".so")) part.setReadOnly();
            if (!part.renameTo(to)) throw new java.io.IOException("can't write " + to);
        }
        return dir;
    }

    private void writeKeywords(File dir) throws java.io.IOException {
        java.util.Map<String, Double> scores = new java.util.HashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getAssets().open("wake-pieces.txt"),
                StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                int space = line.indexOf(' ');
                scores.put(line.substring(0, space), Double.parseDouble(line.substring(space + 1)));
            }
        }
        spoken = Prefs.wakeName(c);
        java.util.List<String> pieces = WakePhrase.pieces(spoken, scores);
        if (pieces == null) pieces = WakePhrase.pieces("Vexa", scores);
        try (OutputStream out = new FileOutputStream(new File(dir, "keywords.txt"))) {
            out.write((android.text.TextUtils.join(" ", pieces) + " :2.0 #" + THRESHOLD + " @WAKE\n")
                    .getBytes(StandardCharsets.UTF_8));
            // "Vexa" as the English model takes it from Spanish speakers
            if (WakePhrase.clean(spoken).equals("VEXA")) for (String as : new String[]{"VIXA", "BEXA", "BIXA", "VEXER"}) {
                java.util.List<String> p = WakePhrase.pieces(as, scores);
                if (p != null) out.write((android.text.TextUtils.join(" ", p) + " :2.0 #" + THRESHOLD + " @WAKE\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private void start(File dir) throws Exception {
        end();
        ProcessBuilder pb = new ProcessBuilder(c.getApplicationInfo().nativeLibraryDir + "/libbuddykws.so",
                dir.getAbsolutePath(), THRESHOLD, SHERPA).redirectError(new File(dir, "log.txt"));
        pb.environment().put("LD_LIBRARY_PATH", dir.getAbsolutePath() + ":/system/lib64");
        Process p = pb.start();
        BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        String first = in.readLine(); // (the model loads in under a second)
        if (!"READY".equals(first)) {
            p.destroy();
            throw new java.io.IOException("the keyword helper didn't start: " + first);
        }
        Log.i(TAG, "ready");
        helper = p;
        new Thread(() -> {
            try {
                String line;
                while ((line = in.readLine()) != null) if ("WAKE".equals(line)) heard = true;
            } catch (java.io.IOException ignored) {
            }
        }, "wake-words").start();
    }

    private synchronized void end() {
        Process p = helper;
        helper = null;
        if (p != null) p.destroy();
    }

    /** The phrase was heard: a short beep, listen, and wait until that is over. */
    private void wake() throws InterruptedException {
        Log.i(TAG, "heard");
        try {
            android.media.ToneGenerator tone = new android.media.ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 120);
            Thread.sleep(200);
            tone.release();
        } catch (RuntimeException e) {
            Log.w(TAG, "beep", e);
        }
        BuddyService svc = BuddyService.get();
        if (svc == null) return;
        String hello = c.getString(R.string.wake_greeting);
        if (!hello.isEmpty()) {
            svc.runOnMain(() -> Voice.filler(svc, hello));
            // listening would cut it off: wait for it to start (a voice takes a moment) and to end
            for (int i = 0; i < 20 && !Voice.isSpeaking(); i++) Thread.sleep(100);
            for (int i = 0; i < 40 && Voice.isSpeaking(); i++) Thread.sleep(100);
        }
        svc.runOnMain(() -> {
            Bubble bubble = svc.bubble();
            if (bubble != null) bubble.assist();
        });
        end(); // (what it heard so far is behind us)
        Thread.sleep(4000);
    }
}
