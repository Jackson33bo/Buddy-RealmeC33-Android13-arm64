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

            private float far, line, lastX, lastY;
            private double angle;
            private int most;

            /** What the fingers did, told when the last one goes: how many, how far apart they went, how they turned, how long a line. */
            private void fingers(MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    most = 1;
                    line = 0;
                } else if (e.getPointerCount() == 1) line += (float) Math.hypot(e.getX() - lastX, e.getY() - lastY);
                lastX = e.getX();
                lastY = e.getY();
                if (e.getPointerCount() == 2 && (a == MotionEvent.ACTION_POINTER_DOWN || a == MotionEvent.ACTION_POINTER_UP)) {
                    float dx = e.getX(1) - e.getX(0), dy = e.getY(1) - e.getY(0), d = (float) Math.hypot(dx, dy);
                    double t = Math.toDegrees(Math.atan2(dy, dx));
                    if (a == MotionEvent.ACTION_POINTER_DOWN) {
                        most = 2;
                        far = d;
                        angle = t;
                    } else Log.i("BuddyDrawn", "two fingers: size x" + Math.round(d / far * 10) / 10f + " turned " + Math.round((t - angle + 540) % 360 - 180));
                }
                if (a == MotionEvent.ACTION_UP) Log.i("BuddyDrawn", "up: fingers " + most + " line " + Math.round(line));
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                fingers(e);
                for (int i = 0; e.getAction() == MotionEvent.ACTION_DOWN && i < NAMES.length; i++) {
                    if (e.getY() >= top(i) && e.getY() < top(i) + getHeight() * .075f) Log.i("BuddyDrawn", "pressed " + NAMES[i]);
                }
                return true;
            }
        });
    }
}
