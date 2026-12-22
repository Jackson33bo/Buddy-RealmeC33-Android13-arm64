package app.buddy.assistant;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** See-through screen that only asks Android's screen capture permission: CONNECT and RECONNECT. */
public class CaptureConsentActivity extends Activity {
    private static final int REQUEST = 1;

    static Intent intent(Context c) {
        return new Intent(c, CaptureConsentActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved == null) ScreenCapture.request(this, REQUEST);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST) {
            ScreenCapture.onPermissionResult(this, result, data);
            if (result == RESULT_OK) ScreenCapture.hold();
        }
        finish();
    }
}
