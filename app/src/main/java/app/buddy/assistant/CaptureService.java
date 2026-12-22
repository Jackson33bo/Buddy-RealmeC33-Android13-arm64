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

/**
 * Foreground service (Android requires one for MediaProjection) that keeps screen capture running in the background.
 * Its notification says whether capture is connected and offers RECONNECT when Android ended it.
 */
public class CaptureService extends Service {
    static final String CHANNEL = "screen_capture";
    private static final int NOTIF_ID = 42, LOST_ID = 43;
    private static final String ACTION_START = "app.buddy.assistant.CAPTURE_START";
    private static final String ACTION_STOP = "app.buddy.assistant.CAPTURE_STOP";
    private static final String ACTION_PANEL = "app.buddy.assistant.CAPTURE_PANEL";

    private final Runnable changed = this::refresh;

    static void start(Context c) {
        try {
            c.startForegroundService(new Intent(c, CaptureService.class).setAction(ACTION_START));
        } catch (Exception e) {
            Log.w("BuddyCapture", "service not started", e);
        }
    }

    /** Turns capture off. */
    static void stop(Context c) {
        ScreenCapture.stop(c);
        try { c.stopService(new Intent(c, CaptureService.class)); } catch (Exception ignored) {}
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(LOST_ID);
    }

    /** Live mode is over: capture goes off unless the user connected it from the panel. */
    static void stopUnlessHeld(Context c) {
        if (!ScreenCapture.held()) stop(c);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.vp_channel), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        ScreenCapture.listen(changed);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stop(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } catch (Exception e) {
            // Android 14+ refuses this without a consent (a restart of the process): say so, with RECONNECT
            Log.w("BuddyCapture", "no foreground", e);
            ScreenCapture.noticeLost(this);
            if (ScreenCapture.state() == ScreenCapture.State.DISCONNECTED) {
                getSystemService(NotificationManager.class).notify(LOST_ID, notification());
            }
            stopSelf();
            return START_NOT_STICKY;
        }
        getSystemService(NotificationManager.class).cancel(LOST_ID);
        if (ACTION_PANEL.equals(action)) {
            BuddyService svc = BuddyService.get();
            if (svc != null) svc.openPanel();
        }
        if (!ScreenCapture.ensureStarted(this)) ScreenCapture.noticeLost(this);
        refresh();
        return START_STICKY;
    }

    private void refresh() {
        getSystemService(NotificationManager.class).notify(NOTIF_ID, notification());
    }

    private Notification notification() {
        ScreenCapture.State s = ScreenCapture.state();
        boolean lost = s == ScreenCapture.State.DISCONNECTED;
        int text = s == ScreenCapture.State.CONNECTED ? R.string.vp_capture_on
                : lost ? R.string.vp_capture_lost : R.string.vp_capture_connecting;
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setContentTitle(getString(R.string.vp_channel))
                .setContentText(getString(text))
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setContentIntent(PendingIntent.getForegroundService(this, 1,
                        new Intent(this, CaptureService.class).setAction(ACTION_PANEL),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        if (lost) {
            b.addAction(action(R.string.vp_reconnect, PendingIntent.getActivity(this, 2,
                    CaptureConsentActivity.intent(this), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)));
        }
        b.addAction(action(R.string.vp_stop, PendingIntent.getForegroundService(this, 3,
                new Intent(this, CaptureService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)));
        return b.build();
    }

    private Notification.Action action(int label, PendingIntent pi) {
        return new Notification.Action.Builder(null, getString(label), pi).build();
    }

    @Override
    public void onDestroy() {
        ScreenCapture.unlisten(changed);
        // without the service Android doesn't let the projection live on
        if (ScreenCapture.hasPermission()) ScreenCapture.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
