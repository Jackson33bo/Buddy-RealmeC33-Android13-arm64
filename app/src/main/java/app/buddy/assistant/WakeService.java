package app.buddy.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.util.Log;

/** Keeps the microphone usable for "Buddy" (WakeWord), with a notification that can switch it off. */
public final class WakeService extends Service {
    private static final String CHANNEL = "wake", STOP = "app.buddy.assistant.WAKE_OFF";
    private static final int NOTIF_ID = 44;

    private WakeWord listener;

    /** Starts or stops it as the switch and the microphone permission say. */
    static void apply(Context c) {
        try {
            if (Prefs.wakeWord(c) && c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                c.startForegroundService(new Intent(c, WakeService.class));
            } else {
                c.stopService(new Intent(c, WakeService.class));
            }
        } catch (Exception e) {
            Log.w(WakeWord.TAG, "service not started", e); // (Android refuses it from the background at times)
        }
    }

    /** It can't listen: switched off, and the user is told. */
    static void failed(Context c) {
        Prefs.setWakeWord(c, false);
        c.stopService(new Intent(c, WakeService.class));
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                android.widget.Toast.makeText(c, WakePhrase.named(c, R.string.wake_word_failed), android.widget.Toast.LENGTH_LONG).show());
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel(CHANNEL, WakePhrase.named(this, R.string.wake_word), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean off = intent != null && STOP.equals(intent.getAction());
        if (off) Prefs.setWakeWord(this, false);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle(WakePhrase.named(this, R.string.wake_word))
                .setContentText(WakePhrase.named(this, R.string.wake_word_on))
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, getString(R.string.wake_word_off),
                        PendingIntent.getForegroundService(this, 1, new Intent(this, WakeService.class).setAction(STOP),
                                PendingIntent.FLAG_IMMUTABLE)).build())
                .build();
        try {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } catch (Exception e) {
            Log.w(WakeWord.TAG, "no foreground", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (off || !Prefs.wakeWord(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (listener == null) {
            listener = new WakeWord(this);
            new Thread(listener, "wake-word").start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (listener != null) listener.stop();
        listener = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
