package app.buddy.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The floating panel for capture, Vision and Mouse: their state and controls. Folds into a small pill; × hides it
 * (the bubble's menu and the capture notification bring it back). Main thread only.
 */
final class BuddyPanel {
    private static final String PREF = "buddy_panel";
    private static final int HIDDEN = 0, PILL = 1, OPEN = 2;
    private static final int GREEN = 0xFF4CAF50, AMBER = 0xFFFFB300, RED = 0xFFEF5350, GREY = 0xFF9E9E9E;

    private final BuddyService svc;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BuddyMouse mouse;
    private final Runnable captureChanged = this::refresh;

    private LinearLayout root;
    private WindowManager.LayoutParams lp;
    private TextView captureState, visionState, mouseState, pillDot;
    private Button captureButton, stopButton, marksButton, dragButton, cursorButton, scanButton, minimizeButton, doubleButton, longButton;
    private Boxes boxes;
    private boolean locked, scanning;
    private int[] dragFrom;
    private BuddyVision.Result last;

    BuddyPanel(BuddyService svc, BuddyMouse mouse) {
        this.svc = svc;
        this.mouse = mouse;
        this.wm = svc.getSystemService(WindowManager.class);
        ScreenCapture.listen(captureChanged);
        render();
    }

    private android.content.SharedPreferences prefs() {
        return svc.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private int mode() {
        return prefs().getInt("mode", PILL);
    }

    private void setMode(int mode) {
        prefs().edit().putInt("mode", mode).apply();
        dragFrom = null;
        render();
    }

    void open() {
        setMode(OPEN);
    }

    /** After a rotation: laid out again for the new shape; what Vision found no longer fits the screen. */
    void onScreenChanged() {
        hideBoxes();
        last = null;
        render();
    }

    private boolean landscape() {
        android.graphics.Rect s = wm.getMaximumWindowMetrics().getBounds();
        return s.width() > s.height();
    }

    void setLocked(boolean on) {
        if (locked == on) return;
        locked = on;
        if (on) hideBoxes();
        render();
    }

    /** Out of the way of a screenshot or a gesture: unseen and untouchable for a moment. */
    /** Would the finger's path hit the panel? */
    boolean blocks(java.util.List<float[]> stroke) {
        if (root == null || !root.isAttachedToWindow() || root.getWidth() <= 0) return root != null;
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        int m = dp(12);
        return StrokeHit.crosses(stroke, at[0] - m, at[1] - m, at[0] + root.getWidth() + m, at[1] + root.getHeight() + m);
    }

    private boolean aside;

    void setAside(boolean on) {
        if (!on && !aside) return;
        aside = on;
        if (on) hideBoxes();
        if (root == null) return;
        root.setAlpha(on ? 0f : 1f);
        if (on) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        update();
    }

    void remove() {
        ScreenCapture.unlisten(captureChanged);
        hideBoxes();
        detach();
    }

    private void detach() {
        if (root != null) {
            try { wm.removeView(root); } catch (Exception ignored) {}
        }
        root = null;
    }

    private void update() {
        if (root != null) {
            try { wm.updateViewLayout(root, lp); } catch (Exception ignored) {}
        }
    }

    private int dp(int n) {
        return Ui.dp(svc, n);
    }

    private String str(int id, Object... args) {
        return svc.getString(id, args);
    }

    private void render() {
        detach();
        pillDot = null;
        captureButton = scanButton = dragButton = minimizeButton = doubleButton = longButton = null;
        int mode = mode();
        if (locked || mode == HIDDEN) return;
        root = new LinearLayout(svc);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF20A1626);
        bg.setStroke(dp(1), 0x9954DFFF);
        bg.setCornerRadius(dp(mode == PILL ? 22 : 16));
        root.setBackground(bg);
        lp = new WindowManager.LayoutParams(
                mode == PILL ? WindowManager.LayoutParams.WRAP_CONTENT : dp(landscape() ? 500 : 264),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs().getInt("x", dp(8));
        lp.y = prefs().getInt("y", dp(120));
        if (mode == PILL) pill();
        else panel();
        try {
            wm.addView(root, lp);
        } catch (Exception e) {
            android.util.Log.w("BuddyPanel", "not shown", e);
            root = null;
            return;
        }
        mouse.raise(); // the pointer is never under the panel
        refresh();
        if (android.util.Log.isLoggable("BuddyPanel", android.util.Log.DEBUG)) main.postDelayed(this::logControls, 700);
    }

    /** Where the controls are, for tests/device.sh (adb shell setprop log.tag.BuddyPanel DEBUG). */
    private void logControls() {
        java.util.Map<String, View> all = new java.util.LinkedHashMap<>();
        all.put("pill", pillDot);
        all.put("connect", captureButton);
        all.put("scan", scanButton);
        all.put("drag", dragButton);
        all.put("double", doubleButton);
        all.put("long", longButton);
        all.put("minimize", minimizeButton);
        for (java.util.Map.Entry<String, View> e : all.entrySet()) {
            View v = e.getValue();
            if (v == null || !v.isShown()) continue;
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            android.util.Log.d("BuddyPanel", "control " + e.getKey() + " " + (at[0] + v.getWidth() / 2) + " "
                    + (at[1] + v.getHeight() / 2));
        }
    }

    private void pill() {
        root.setPadding(dp(12), dp(8), dp(12), dp(8));
        pillDot = label("", 14, 0xFFEAF9FF);
        pillDot.setContentDescription(str(R.string.vp_title));
        root.addView(pillDot);
        movable(pillDot, () -> setMode(OPEN));
    }

    private void panel() {
        root.setPadding(dp(10), dp(8), dp(10), dp(10));
        LinearLayout head = row();
        TextView title = label(str(R.string.vp_title), 14, 0xFFEAF9FF);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        title.setGravity(Gravity.CENTER_VERTICAL);
        movable(title, null);
        minimizeButton = button("–", v -> setMode(PILL));
        minimizeButton.setContentDescription(str(R.string.vp_minimize));
        head.addView(minimizeButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        Button close = button("×", v -> setMode(HIDDEN));
        close.setContentDescription(str(R.string.vp_close));
        head.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(head);

        // in landscape the screen is too low for one column: capture and Vision left, Mouse right
        LinearLayout left = root, right = root;
        if (landscape()) {
            LinearLayout columns = row();
            left = column();
            right = column();
            columns.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            second.setMarginStart(dp(10));
            columns.addView(right, second);
            root.addView(columns);
        }

        captureState = label("", 13, GREY);
        left.addView(captureState);
        captureButton = button("", v -> svc.startActivity(CaptureConsentActivity.intent(svc)));
        stopButton = button(str(R.string.vp_stop), v -> CaptureService.stop(svc));
        left.addView(buttons(captureButton, stopButton));

        visionState = label(str(R.string.vp_vision_ready), 13, 0xFFEAF9FF);
        left.addView(visionState);
        scanButton = button(str(R.string.vp_scan), v -> scan());
        marksButton = button(str(R.string.vp_marks), v -> {
            if (boxes != null) hideBoxes();
            else showBoxes();
        });
        left.addView(buttons(scanButton, marksButton));

        mouseState = label("", 13, 0xFFEAF9FF);
        mouseState.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        right.addView(mouseState);
        TextView pad = label(str(R.string.vp_pad), 12, GREY);
        pad.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable();
        pb.setColor(0xFF182A42);
        pb.setCornerRadius(dp(10));
        pad.setBackground(pb);
        touchpad(pad);
        padActions(pad);
        right.addView(pad, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(104)));
        doubleButton = button(str(R.string.vp_double), v -> mouse.doubleClick(this::gestureDone));
        longButton = button(str(R.string.vp_long), v -> mouse.longPress(this::gestureDone));
        right.addView(buttons(button(str(R.string.vp_click), v -> mouse.click(this::gestureDone)),
                doubleButton, longButton));
        dragButton = button(str(R.string.vp_drag), v -> {
            if (dragFrom == null) {
                dragFrom = new int[]{mouse.x(), mouse.y()};
            } else {
                int[] from = dragFrom;
                dragFrom = null;
                mouse.drag(from[0], from[1], mouse.x(), mouse.y(), this::gestureDone);
            }
            refresh();
        });
        cursorButton = button("", v -> {
            mouse.setVisible(!mouse.visible());
            refresh();
        });
        right.addView(buttons(dragButton, cursorButton));
    }

    private void gestureDone(boolean ok) {
        if (!ok && mouseState != null) mouseState.setText(str(R.string.vp_gesture_failed));
    }

    void refresh() {
        if (root == null) return;
        ScreenCapture.State s = ScreenCapture.state();
        int color = s == ScreenCapture.State.CONNECTED ? GREEN : s == ScreenCapture.State.CONNECTING ? AMBER
                : s == ScreenCapture.State.DISCONNECTED ? RED : GREY;
        if (mode() == PILL) {
            pillDot.setText(s == ScreenCapture.State.DISCONNECTED ? "● RECONNECT" : "● Buddy");
            pillDot.setTextColor(color);
            return;
        }
        captureState.setText("● " + str(s == ScreenCapture.State.CONNECTED ? R.string.vp_capture_on
                : s == ScreenCapture.State.CONNECTING ? R.string.vp_capture_connecting
                : s == ScreenCapture.State.DISCONNECTED ? R.string.vp_capture_lost : R.string.vp_capture_off));
        captureState.setTextColor(color);
        boolean on = s == ScreenCapture.State.CONNECTED || s == ScreenCapture.State.CONNECTING;
        captureButton.setText(str(s == ScreenCapture.State.DISCONNECTED ? R.string.vp_reconnect : R.string.vp_connect));
        captureButton.setVisibility(on ? View.GONE : View.VISIBLE);
        stopButton.setVisibility(s == ScreenCapture.State.OFF ? View.GONE : View.VISIBLE);
        scanButton.setEnabled(s == ScreenCapture.State.CONNECTED && !scanning);
        marksButton.setEnabled(last != null && last.error == null);
        cursorButton.setText(str(mouse.visible() ? R.string.vp_cursor_hide : R.string.vp_cursor_show));
        dragButton.setText(str(dragFrom == null ? R.string.vp_drag : R.string.vp_drop));
        showPosition();
    }

    private void showPosition() {
        if (mouseState == null) return;
        String at = str(R.string.vp_mouse_at, mouse.x(), mouse.y());
        if (dragFrom != null) at += " · " + str(R.string.vp_drag_from, dragFrom[0], dragFrom[1]);
        mouseState.setText(at);
    }

    private void scan() {
        if (scanning) return;
        scanning = true;
        hideBoxes();
        visionState.setText(str(R.string.vp_scanning));
        scanButton.setEnabled(false);
        new Thread(() -> {
            BuddyVision.Result r = BuddyVision.scanScreen(svc);
            main.post(() -> {
                scanning = false;
                last = r;
                if (visionState == null || root == null) return;
                visionState.setText(r.error != null ? r.error
                        : str(R.string.vp_found, r.count("text"), r.count("button"), r.count("icon"), (int) r.ms));
                refresh();
                if (r.error == null) showBoxes();
            });
        }, "buddy-vision-scan").start();
    }

    // ------------------------------------------------------------ marks over the screen

    private final Runnable hideBoxes = this::hideBoxes;

    private void showBoxes() {
        hideBoxes();
        if (last == null || last.error != null || locked) return;
        boxes = new Boxes(svc, last.items);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.setFitInsetsTypes(0);
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        try {
            wm.addView(boxes, p);
            mouse.raise();
            main.postDelayed(hideBoxes, 8000);
        } catch (Exception e) {
            boxes = null;
        }
    }

    private void hideBoxes() {
        main.removeCallbacks(hideBoxes);
        if (boxes != null) {
            try { wm.removeView(boxes); } catch (Exception ignored) {}
        }
        boxes = null;
    }

    private static final class Boxes extends View {
        private final List<BuddyVision.Item> items;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), name = new Paint(Paint.ANTI_ALIAS_FLAG);

        Boxes(Context c, List<BuddyVision.Item> items) {
            super(c);
            this.items = items;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Ui.dp(c, 2));
            name.setTextSize(Ui.dp(c, 10));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int n = 0;
            for (BuddyVision.Item i : items) {
                int color = "text".equals(i.type) ? 0xFF00E676 : "button".equals(i.type) ? 0xFF448AFF : 0xFFFF9100;
                line.setColor(color);
                name.setColor(color);
                canvas.drawRect(i.x, i.y, i.x + i.w, i.y + i.h, line);
                canvas.drawText(String.valueOf(++n), i.x + 2, Math.max(name.getTextSize(), i.y - 2), name);
            }
        }
    }

    // ------------------------------------------------------------ small views and touch

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(svc);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(svc);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView label(String s, int sp, int color) {
        TextView t = new TextView(svc);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(dp(2), dp(3), dp(2), dp(3));
        return t;
    }

    private Button button(String s, View.OnClickListener on) {
        Button b = new Button(svc);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(new android.content.res.ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{0xFF5F7A8E, 0xFFEAF9FF}));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF17395A);
        g.setCornerRadius(dp(8));
        b.setBackground(g);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setOnClickListener(on);
        return b;
    }

    private LinearLayout buttons(Button... all) {
        LinearLayout r = row();
        for (Button b : all) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
            p.setMargins(dp(2), dp(3), dp(2), dp(3));
            r.addView(b, p);
        }
        return r;
    }

    /** Drag to move the panel; a tap runs click. */
    private void movable(View handle, Runnable click) {
        final float[] down = new float[2];
        final int[] at = new int[2];
        final boolean[] moved = {false};
        handle.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                down[0] = e.getRawX();
                down[1] = e.getRawY();
                at[0] = lp.x;
                at[1] = lp.y;
                moved[0] = false;
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                if (Math.hypot(dx, dy) > ViewConfiguration.get(svc).getScaledTouchSlop()) moved[0] = true;
                if (moved[0]) {
                    lp.x = Math.max(0, at[0] + Math.round(dx));
                    lp.y = Math.max(0, at[1] + Math.round(dy));
                    update();
                }
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                if (moved[0]) prefs().edit().putInt("x", lp.x).putInt("y", lp.y).apply();
                else if (click != null) click.run();
            }
            return true;
        });
    }

    /** The pad for TalkBack and switch access, which can't slide on it: move by steps from the actions menu, or click. */
    private void padActions(View pad) {
        final int[] ids = {R.id.vp_move_up, R.id.vp_move_down, R.id.vp_move_left, R.id.vp_move_right};
        final int[] names = {R.string.vp_move_up, R.string.vp_move_down, R.string.vp_move_left, R.string.vp_move_right};
        final int[][] steps = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
        pad.setFocusable(true);
        pad.setOnClickListener(v -> mouse.click(this::gestureDone)); // (touches are handled by touchpad())
        pad.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                for (int i = 0; i < ids.length; i++) {
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(ids[i], str(names[i])));
                }
            }

            @Override
            public boolean performAccessibilityAction(View host, int action, android.os.Bundle args) {
                for (int i = 0; i < ids.length; i++) {
                    if (action != ids[i]) continue;
                    if (!mouse.visible()) mouse.setVisible(true);
                    mouse.moveBy(steps[i][0] * dp(32), steps[i][1] * dp(32));
                    mouse.save();
                    refresh();
                    return true;
                }
                return super.performAccessibilityAction(host, action, args);
            }
        });
    }

    /** Moves the pointer like a laptop's touchpad; a tap on the pad clicks. */
    private void touchpad(View pad) {
        final float[] last = new float[2], down = new float[2];
        final boolean[] moved = {false};
        pad.setOnTouchListener((v, e) -> {
            float x = e.getX(), y = e.getY();
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                last[0] = down[0] = x;
                last[1] = down[1] = y;
                moved[0] = false;
                if (!mouse.visible()) mouse.setVisible(true);
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(x - down[0], y - down[1]) > ViewConfiguration.get(svc).getScaledTouchSlop()) moved[0] = true;
                if (moved[0]) {
                    mouse.moveBy((x - last[0]) * 2.4f, (y - last[1]) * 2.4f);
                    showPosition();
                }
                last[0] = x;
                last[1] = y;
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                if (moved[0]) mouse.save();
                else if (dragFrom == null) mouse.click(this::gestureDone);
            }
            return true;
        });
    }
}
