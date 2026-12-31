package app.buddy.assistant;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.provider.AlarmClock;
import android.view.KeyEvent;

/** Carries out a LocalOrder on the phone. Main thread. Goes by the same tool switches as an agent would. */
final class LocalActions {
    private LocalActions() {
    }

    /** Straight to a page of Settings or an app's results (Places.order): what was done, or null: the agent gets the message. */
    static String go(BuddyService svc, String[] place) {
        try {
            Intent i;
            String did;
            if ("page".equals(place[0])) {
                i = new Intent(place[1]);
                did = svc.getString(R.string.local_page, place[2]);
            } else {
                java.util.List<String> names = new java.util.ArrayList<>(), packages = new java.util.ArrayList<>();
                EarlyVoice.list(svc, names, packages);
                int at = QuickOpen.only("abre " + place[2], names);
                String link = at < 0 ? null : Places.search(packages.get(at), place[1]);
                if (link == null) return null;
                i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link)).setPackage(packages.get(at));
                did = svc.getString(R.string.local_searched, place[1], names.get(at));
            }
            if (svc.getPackageManager().resolveActivity(i, 0) == null) return null;
            svc.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return did;
        } catch (RuntimeException e) { // (a page this phone keeps to itself)
            android.util.Log.w("BuddyLocal", e);
            return null;
        }
    }

    /** What was done, for the chat, or null: not done here, the agent gets the message as before. */
    static String run(BuddyService svc, LocalOrder o, Sessions.Session chat) {
        String tool = tool(o.kind);
        if (tool != null && !ToolSwitch.on(svc, tool, chat)) return null;
        try {
            AudioManager am = svc.getSystemService(AudioManager.class);
            switch (o.kind) {
                case VOLUME_STEP:
                case VOLUME_SET: {
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), was = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    int to = Math.round(o.value / 100f * max);
                    if (o.kind == LocalOrder.Kind.VOLUME_STEP) to = was + (to == 0 ? Integer.signum(o.value) : to);
                    to = Math.max(0, Math.min(max, to));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, to, AudioManager.FLAG_SHOW_UI);
                    // (as it is now: Android may hold it lower, for the user's ears)
                    int now = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    return svc.getString(R.string.local_volume, Math.round(now * 100f / Math.max(1, max)));
                }
                case PLAY: return key(svc, am, KeyEvent.KEYCODE_MEDIA_PLAY);
                case PAUSE: return key(svc, am, KeyEvent.KEYCODE_MEDIA_PAUSE);
                case NEXT: return key(svc, am, KeyEvent.KEYCODE_MEDIA_NEXT);
                case PREVIOUS: return key(svc, am, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                case TORCH: {
                    CameraManager cm = svc.getSystemService(CameraManager.class);
                    for (String id : cm.getCameraIdList()) {
                        CameraCharacteristics c = cm.getCameraCharacteristics(id);
                        if (!Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) continue;
                        cm.setTorchMode(id, o.value == 1);
                        return svc.getString(o.value == 1 ? R.string.local_torch_on : R.string.local_torch_off);
                    }
                    return null;
                }
                case HOME: return press(svc, AccessibilityService.GLOBAL_ACTION_HOME);
                case BACK: return press(svc, AccessibilityService.GLOBAL_ACTION_BACK);
                case RECENTS: return press(svc, AccessibilityService.GLOBAL_ACTION_RECENTS);
                case NOTIFICATIONS: return press(svc, AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
                case QUICK_SETTINGS: return press(svc, AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS);
                case SCREENSHOT: return press(svc, AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT);
                case TIMER: {
                    Intent i = new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, o.value)
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (i.resolveActivity(svc.getPackageManager()) == null) return null;
                    svc.startActivity(i);
                    return svc.getString(R.string.local_timer, android.text.format.DateUtils.formatElapsedTime(o.value));
                }
                default: return null;
            }
        } catch (Exception e) {
            android.util.Log.w("BuddyLocal", e);
            return null;
        }
    }

    private static String tool(LocalOrder.Kind k) {
        switch (k) {
            case VOLUME_STEP: case VOLUME_SET: case PLAY: case PAUSE: case NEXT: case PREVIOUS: return "media";
            case HOME: case BACK: case RECENTS: case NOTIFICATIONS: case QUICK_SETTINGS: return "press";
            case SCREENSHOT: return "screenshot";
            case TIMER: return "set_timer";
            default: return null;
        }
    }

    private static String key(BuddyService svc, AudioManager am, int code) {
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        return svc.getString(R.string.local_done);
    }

    private static String press(BuddyService svc, int action) {
        return svc.performGlobalAction(action) ? svc.getString(R.string.local_done) : null;
    }
}
