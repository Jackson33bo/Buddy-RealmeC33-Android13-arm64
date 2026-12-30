package app.buddy.drawn;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

/** For tests/device.sh: a menu painted as games paint theirs, with nothing for accessibility. It logs what is pressed. */
public final class Drawn extends Activity {
    private static final String[] NAMES = {"PLAY", "Settings", "Buy", "Exit"};
    private static final int[] COLOURS = {0xFF2EA043, 0xFFD63C3C, 0xFF286EDC, 0xFF5A5A6E};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            private float top(int i) {
                return getHeight() * (.36f + .12f * i);
            }

            @Override
            protected void onDraw(Canvas c) {
                c.drawColor(0xFF18103C);
                p.setTextAlign(Paint.Align.CENTER);
                p.setFakeBoldText(true);
                for (int i = 0; i < NAMES.length; i++) {
                    float w = getWidth(), h = getHeight() * .075f;
                    p.setColor(COLOURS[i]);
                    c.drawRoundRect(w * .2f, top(i), w * .8f, top(i) + h, 30, 30, p);
                    p.setColor(0xFFFFFFFF);
                    p.setTextSize(h * .37f);
                    c.drawText(NAMES[i], w / 2, top(i) + h * .63f, p);
                }
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                for (int i = 0; e.getAction() == MotionEvent.ACTION_DOWN && i < NAMES.length; i++) {
                    if (e.getY() >= top(i) && e.getY() < top(i) + getHeight() * .075f) Log.i("BuddyDrawn", "pressed " + NAMES[i]);
                }
                return true;
            }
        });
    }
}
