package app.buddy.assistant;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A Dynamic Island under the status bar, after Jarvis's (github.com/judejulius/jarvis): a black pill that says what
 * Buddy is doing (listening, working, speaking, done) and opens into a card with the task, its progress and the
 * buttons Stop and Open Buddy. It only reads Buddy's own state (ChatHub, Voice, the service's control and pause).
 *
 * An accessibility overlay: no extra permission. It keeps out of the way of the agent's screenshots and gestures (see
 * setAside), of the lock screen, of Buddy's own screens and of the open chat panel. Main thread only.
 */
final class DynamicIsland implements ChatHub.Listener {
    private enum State { HIDDEN, LISTENING, WAITING, PAUSED, WORKING, LIVE, SPEAKING, DONE, FAILED, STOPPED }

    /** The pill's size is fixed: a window that changed size with its text would look like the app answering. */
    private static final int PILL_WIDTH_DP = 232, PILL_HEIGHT_DP = 36, PAD_DP = 8;
    private static final long TICK_MS = 250, IDLE_TICK_MS = 1000, GRACE_MS = 10_000, DONE_MS = 4_000, AUTO_COLLAPSE_MS = 12_000;
    private static final long PHRASE_MS = 3_000;

    private final BuddyService svc;
    private final Handler main;
    private final WindowManager wm;
    private final float dp;

    private FrameLayout root;
    private IslandViews.Shell shell;
    private WindowManager.LayoutParams lp;
    private LinearLayout compact, expanded;
    private IslandViews.Orb orb, cardOrb;
    private IslandViews.Bars bars, cardBars;
    private TextView text, cardState, cardTask, cardStatus, cardProgress, primary, secondary;
    private ValueAnimator animator;
    private boolean open, aside, asideHides, gone, posted;

    private State state = State.HIDDEN;
    /** The waiting phrase that is up, the last one said and when, and the run they belong to. */
    private String phrase = "", said = "";
    private long saidAt;
    private Sessions.Session phraseChat;
    private int phraseRun;
    /** The chat being worked on, kept for a moment after it ends so the island can say how it went. */
    private Sessions.Session tracked;
    private boolean trackedRunning;
    private State outcome;
    private long outcomeUntil, keepLookingUntil;

    private final Runnable tick = this::update;
    private final Runnable soon = () -> {
        posted = false;
        update();
    };
    private final Runnable autoCollapse = this::collapse;

    DynamicIsland(BuddyService svc) {
        this.svc = svc;
        main = svc.mainHandler();
        wm = svc.getSystemService(WindowManager.class);
        dp = svc.getResources().getDisplayMetrics().density;
    }

    /** Something may have changed (any thread). Cheap: calls close together become one look. */
    void poke() {
        main.post(() -> {
            keepLookingUntil = SystemClock.elapsedRealtime() + GRACE_MS; // (a voice takes a moment to start)
            if (!posted && !gone) {
                posted = true;
                main.post(soon);
            }
        });
    }

    @Override
    public void onChatsChanged() {
        poke();
    }

    @Override
    public void onMessage(Sessions.Session ses, Sessions.Msg msg) {
        poke();
    }

    /** The service is going. */
    void remove() {
        gone = true;
        main.removeCallbacks(tick);
        main.removeCallbacks(soon);
        detach(false);
    }

    // ------------------------------------------------------------------ state

    private State look() {
        ChatHub hub = ChatHub.get(svc);
        Sessions.Session running = hub.latestRunning();
        long now = SystemClock.elapsedRealtime();
        if (running != null) {
            tracked = running;
            trackedRunning = true;
            outcome = null;
        } else if (trackedRunning) { // its run just ended
            trackedRunning = false;
            outcome = "stopped".equals(tracked.outcome) ? State.STOPPED
                    : "failed".equals(tracked.outcome) ? State.FAILED : State.DONE;
            outcomeUntil = now + DONE_MS;
        }
        if (Voice.listening()) return State.LISTENING;
        Bubble b = svc.bubble();
        if (b != null && b.confirming()) return State.WAITING;
        if (svc.paused()) return State.PAUSED;
        // (the control chip outlasts a chat's run by a few seconds: on its own it only counts for an outside session)
        if (running != null || svc.controlActive() && Background.outsideWorkingOnRealScreen()) return State.WORKING;
        if (CodexLive.on()) return State.LIVE;
        boolean speaking = Voice.isSpeaking();
        if (outcome != null) {
            if (speaking || open) outcomeUntil = now + DONE_MS; // it stays while it's being said or read
            if (now < outcomeUntil) return outcome;
            outcome = null;
            tracked = null;
        }
        return speaking ? State.SPEAKING : State.HIDDEN;
    }

    private void update() {
        if (gone) return;
        main.removeCallbacks(tick);
        boolean enabled = Prefs.island(svc);
        state = enabled ? look() : State.HIDDEN;
        if (!enabled) { // nothing is remembered for when it's switched on again
            tracked = null;
            trackedRunning = false;
            outcome = null;
        }
        boolean screenFree = BuddyService.screenOn(svc) && !svc.getSystemService(KeyguardManager.class).isKeyguardLocked();
        Bubble b = svc.bubble();
        // not over the lock screen, Buddy's own screens or its open panel: it would cover their headers
        boolean show = state != State.HIDDEN && screenFree && !Screen.anyOpen() && (b == null || !b.expanded());
        if (show) {
            if (root == null) attach();
            if (root != null) render();
        } else {
            detach(screenFree);
            if (state == State.WORKING && screenFree) { // out of sight (panel or chat open): still heard
                waitingPhrase(tracked);
            }
        }
        if (!enabled) return;
        if (state != State.HIDDEN) main.postDelayed(tick, root != null ? TICK_MS : IDLE_TICK_MS);
        else if (SystemClock.elapsedRealtime() < keepLookingUntil) main.postDelayed(tick, TICK_MS);
    }

    private void render() {
        boolean speaking = Voice.isSpeaking() && state != State.LISTENING;
        IslandViews.Orb.Mode mode = state == State.LISTENING || state == State.LIVE ? IslandViews.Orb.Mode.LISTENING
                : state == State.WORKING ? IslandViews.Orb.Mode.WORKING
                : state == State.DONE ? IslandViews.Orb.Mode.DONE
                : state == State.FAILED || state == State.STOPPED ? IslandViews.Orb.Mode.FAILED
                : IslandViews.Orb.Mode.IDLE;
        orb.setMode(mode);
        cardOrb.setMode(mode);
        shell.setSpeaking(speaking);

        IslandViews.Bars.Level level = state == State.LISTENING ? Voice::heardLevel
                : speaking ? IslandViews::speechLikeLevel : null;
        bars.setVisibility(level == null ? View.GONE : View.VISIBLE);
        cardBars.setVisibility(level == null ? View.GONE : View.VISIBLE);
        bars.setLevel(level);
        cardBars.setLevel(level);

        Sessions.Session s = tracked;
        String heard = state == State.LISTENING ? Voice.heard() : "";
        String step = s == null ? "" : firstLine(s.status);
        String reply = s == null ? "" : firstLine(s.lastReply);
        String label, line, task, detail = "";
        switch (state) {
            case LISTENING:
                label = svc.getString(R.string.island_listening);
                line = heard.isEmpty() ? label : heard;
                task = line;
                break;
            case WAITING:
                label = svc.getString(R.string.island_waiting);
                line = label;
                task = request(s);
                detail = step;
                break;
            case PAUSED:
                label = svc.getString(R.string.island_paused);
                line = label;
                task = request(s);
                break;
            case WORKING:
                label = svc.getString(R.string.island_working);
                // said at each change; shown while it only thinks, when there is no step to report
                String doing = waitingPhrase(s);
                String wait = step.isEmpty() || step.equals(svc.getString(R.string.hub_thinking)) ? doing : "";
                line = !wait.isEmpty() ? wait : step.isEmpty() ? label : step;
                task = request(s);
                detail = wait.isEmpty() ? step : wait;
                break;
            case LIVE:
                label = svc.getString(R.string.island_live);
                line = label;
                task = label;
                break;
            case SPEAKING:
                label = svc.getString(R.string.island_speaking);
                line = reply.isEmpty() ? label : reply;
                task = line;
                break;
            default:
                label = svc.getString(state == State.DONE ? R.string.island_done
                        : state == State.FAILED ? R.string.island_failed : R.string.island_stopped);
                line = reply.isEmpty() || state == State.STOPPED ? label : reply;
                task = request(s);
                detail = reply;
                break;
        }
        if (task.isEmpty()) task = label;
        // two smaller lines while working, so a whole phrase fits in the pill
        text.setMaxLines(state == State.WORKING ? 2 : 1);
        text.setTextSize(state == State.WORKING ? 12 : 13);
        set(text, line);
        set(cardState, label);
        set(cardTask, task);
        set(cardStatus, detail.equals(task) ? "" : detail);
        set(cardProgress, state == State.WORKING || state == State.PAUSED || state == State.WAITING ? progress(s) : "");

        boolean over = state == State.DONE || state == State.FAILED || state == State.STOPPED;
        set(primary, svc.getString(over ? R.string.island_dismiss : R.string.control_stop));
        primary.setTextColor(over ? 0xFFFFFFFF : 0xFFFF6961);
    }

    /**
     * The phrase for what the run is doing now: the order's until a step says more, then the step's. Said when it
     * changes, never twice in a row; empty in languages that have none.
     */
    private String waitingPhrase(Sessions.Session s) {
        int run = s == null ? -1 : s.runId;
        if (s != phraseChat || run != phraseRun) { // a new run: nothing carries over
            phraseChat = s;
            phraseRun = run;
            phrase = said = "";
        }
        WaitPhrase.Topic topic = s == null ? null : WaitPhrase.ofTool(s.tool);
        if (topic == null && phrase.isEmpty()) topic = WaitPhrase.ofOrder(request(s));
        if (topic != null) phrase = words(topic, s);
        long now = SystemClock.elapsedRealtime();
        // they are heard: any closer together would be tiring to listen to
        if (!phrase.isEmpty() && !phrase.equals(said) && (said.isEmpty() || now - saidAt >= PHRASE_MS)
                && Voice.filler(svc, phrase)) {
            said = phrase;
            saidAt = now;
        }
        return phrase;
    }

    private String words(WaitPhrase.Topic topic, Sessions.Session s) {
        int id;
        switch (topic) {
            case MESSAGE: id = R.string.wait_message; break;
            case WRITE: id = R.string.wait_write; break;
            case CALL: id = R.string.wait_call; break;
            case ALARM: id = R.string.wait_alarm; break;
            case MUSIC: id = R.string.wait_music; break;
            case PHOTO: id = R.string.wait_photo; break;
            case SHOP: id = R.string.wait_shop; break;
            case SEARCH: id = R.string.wait_search; break;
            case ROUTE: id = R.string.wait_route; break;
            case CALENDAR: id = R.string.wait_calendar; break;
            case SETTINGS: id = R.string.wait_settings; break;
            case OPEN: id = R.string.wait_open; break;
            case READ: id = R.string.wait_read; break;
            case CREATE: id = R.string.wait_create; break;
            case QUESTION: id = R.string.wait_question; break;
            case SCREEN: id = R.string.wait_screen; break;
            case TYPING: id = R.string.wait_typing; break;
            case PAGE: id = R.string.wait_page; break;
            case NOTIFICATIONS: id = R.string.wait_notifications; break;
            case LOCATION: id = R.string.wait_location; break;
            case FILES: id = R.string.wait_files; break;
            case APP:
                if (s.toolApp.isEmpty()) id = R.string.wait_open;
                else return svc.getString(R.string.wait_app).isEmpty() ? "" : svc.getString(R.string.wait_app, s.toolApp);
                break;
            default: id = R.string.wait_generic;
        }
        return svc.getString(id);
    }

    /** What the user asked for: their last message in the chat. */
    private static String request(Sessions.Session s) {
        if (s == null) return "";
        for (int i = s.messages.size() - 1; i >= 0; i--) {
            Sessions.Msg m = s.messages.get(i);
            if (m.kind == Bubble.Kind.USER) return m.text.trim();
        }
        return "";
    }

    /** The run's real progress: the steps it has taken and how long it has run. */
    private String progress(Sessions.Session s) {
        if (s == null || !s.running || s.runStartedAt <= 0) return "";
        long sec = Math.max(0, (System.currentTimeMillis() - s.runStartedAt) / 1000);
        String time = android.text.format.DateUtils.formatElapsedTime(sec);
        return svc.getString(R.string.island_progress, s.runSteps, time);
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        String t = s.trim();
        int nl = t.indexOf('\n');
        if (nl > 0) t = t.substring(0, nl);
        return t.length() > 200 ? t.substring(0, 199) + "…" : t;
    }

    private static void set(TextView v, String s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
        if (v.getId() == View.NO_ID) return;
        v.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---------------------------------------------------------------- buttons

    private void stopPressed() {
        switch (state) {
            case LISTENING:
                Voice.stopListening();
                break;
            case SPEAKING:
                Voice.stopSpeaking();
                break;
            case LIVE:
                CodexLive.end(null);
                break;
            case DONE:
            case FAILED:
            case STOPPED:
                outcome = null;
                tracked = null;
                open = false;
                break;
            default: // working, paused or waiting: the same as the bubble's Stop
                Voice.stopSpeaking();
                if (svc.controlActive() || svc.paused()) svc.takeBackControl();
                else ChatHub.get(svc).stopAll();
                break;
        }
        collapse();
        poke();
    }

    private void openBuddy() {
        Sessions.Session s = tracked;
        Intent i = s != null ? new Intent(svc, ChatActivity.class).putExtra("id", s.id) : new Intent(svc, MainActivity.class);
        collapse();
        try {
            svc.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (Exception ignored) {
        }
        poke();
    }

    // ------------------------------------------------------ expand / collapse

    private void expand() {
        if (root == null || open) return;
        open = true;
        lp.width = cardWidth();
        lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        expanded.setVisibility(View.VISIBLE);
        expanded.setAlpha(0f);
        relayout();
        animateTo(1f, 520, new IslandViews.Spring(0.68), null);
        main.removeCallbacks(autoCollapse);
        main.postDelayed(autoCollapse, AUTO_COLLAPSE_MS);
        poke();
    }

    private void collapse() {
        main.removeCallbacks(autoCollapse);
        if (root == null || !open) return;
        open = false;
        animateTo(0f, 420, new IslandViews.Spring(0.82), () -> {
            expanded.setVisibility(View.GONE);
            lp.width = pillWindowWidth();
            lp.flags &= ~WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            relayout();
        });
        poke();
    }

    private void animateTo(float target, long ms, android.view.animation.Interpolator curve, Runnable then) {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(shell.expansion(), target);
        animator.setDuration(ms);
        animator.setInterpolator(curve);
        animator.addUpdateListener(a -> {
            float v = (float) a.getAnimatedValue();
            shell.setExpansion(v);
            compact.setAlpha(Math.max(0f, 1f - v * 3f));
            expanded.setAlpha(Math.max(0f, Math.min(1f, (v - 0.45f) / 0.45f)));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator a) {
                if (!cancelled && then != null) then.run();
            }
        });
        animator.start();
    }

    // ----------------------------------------------------------------- aside

    /**
     * Out of the way of the agent, like the bubble (see BuddyService.setBubblePassThrough). stroke null: a screenshot,
     * the island disappears. Otherwise a gesture: touches go through it if the finger's path crosses it.
     * True when the screen needs a moment to show the change.
     */
    boolean setAside(boolean on, java.util.List<float[]> stroke) {
        if (!on) {
            if (!aside) return false;
            aside = false;
            applyAside();
            return false;
        }
        if (root == null) {
            aside = true; // one that comes up meanwhile starts out of the way
            asideHides = stroke == null;
            return false;
        }
        if (stroke != null) {
            int[] at = new int[2];
            root.getLocationOnScreen(at);
            Rect r = new Rect(at[0], at[1], at[0] + root.getWidth(), at[1] + root.getHeight());
            if (root.getWidth() > 0 && !StrokeHit.crosses(stroke, r.left, r.top, r.right, r.bottom)) return false;
        }
        aside = true;
        asideHides = stroke == null;
        applyAside();
        return true;
    }

    private void applyAside() {
        if (root == null) return;
        root.setAlpha(aside && asideHides ? 0f : 1f);
        if (aside) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        relayout();
    }

    // ---------------------------------------------------------------- window

    private int px(float v) {
        return Math.round(v * dp);
    }

    private int pillWindowWidth() {
        return px(PILL_WIDTH_DP + 2 * PAD_DP);
    }

    private int cardWidth() {
        return Math.min(svc.getResources().getDisplayMetrics().widthPixels - px(4), px(420 + 2 * PAD_DP));
    }

    /** A little under the status bar and the camera, so it covers neither. */
    private int top() {
        int top = 0;
        try {
            top = wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
        } catch (Exception ignored) {
        }
        return (top > 0 ? top : px(24)) + px(4 - PAD_DP);
    }

    private void relayout() {
        if (root == null) return;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
    }

    private void attach() {
        build();
        lp = new WindowManager.LayoutParams(pillWindowWidth(), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = top();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setTitle("Buddy Dynamic Island");
        try {
            wm.addView(root, lp);
        } catch (Exception e) { // the service is being switched off
            root = null;
            return;
        }
        if (aside) applyAside();
        // pops out from under the camera
        shell.setPivotX(pillWindowWidth() / 2f);
        shell.setPivotY(0);
        shell.setScaleX(0.5f);
        shell.setScaleY(0.5f);
        shell.setAlpha(0f);
        shell.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(420).setInterpolator(new IslandViews.Spring(0.6)).start();
    }

    private void detach(boolean animate) {
        if (root == null) return;
        View old = root;
        root = null;
        open = false;
        main.removeCallbacks(autoCollapse);
        if (animator != null) animator.cancel();
        Runnable take = () -> {
            try {
                wm.removeView(old);
            } catch (Exception ignored) {
            }
        };
        if (!animate) {
            take.run();
            return;
        }
        shell.setPivotX(shell.getWidth() / 2f);
        shell.animate().scaleX(0.5f).scaleY(0.5f).alpha(0f).setDuration(200).withEndAction(take).start();
    }

    private void build() {
        root = new FrameLayout(svc) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                    collapse();
                    return true;
                }
                return super.dispatchTouchEvent(e);
            }

            @Override
            protected void onConfigurationChanged(android.content.res.Configuration c) {
                super.onConfigurationChanged(c);
                lp.y = top();
                lp.width = open ? cardWidth() : pillWindowWidth();
                relayout();
            }
        };
        shell = new IslandViews.Shell(svc, px(PILL_WIDTH_DP), px(PILL_HEIGHT_DP));
        shell.setPadding(px(PAD_DP), px(PAD_DP), px(PAD_DP), px(PAD_DP));
        root.addView(shell, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));

        // the pill: Buddy's icon, the orb, one line, the sound bars
        compact = row();
        compact.setPaddingRelative(px(7), 0, px(13), 0);
        compact.addView(icon(), size(22, 22, 0));
        orb = new IslandViews.Orb(svc);
        compact.addView(orb, size(20, 20, 6));
        text = label(13, 0xFFFFFFFF, false);
        LinearLayout.LayoutParams grow = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        grow.setMarginStart(px(8));
        compact.addView(text, grow);
        bars = new IslandViews.Bars(svc);
        compact.addView(bars, size(20, 16, 10));
        compact.setOnClickListener(v -> expand());
        shell.addView(compact, new FrameLayout.LayoutParams(px(PILL_WIDTH_DP), px(PILL_HEIGHT_DP),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // the card
        expanded = new LinearLayout(svc);
        expanded.setOrientation(LinearLayout.VERTICAL);
        expanded.setPadding(px(20), px(16), px(20), px(18));
        expanded.setVisibility(View.GONE);
        LinearLayout header = row();
        header.addView(icon(), size(28, 28, 0));
        TextView name = label(15, 0xFFFFFFFF, true);
        name.setText(R.string.app_name);
        header.addView(name, size(LinearLayout.LayoutParams.WRAP_CONTENT, 0, 10));
        cardOrb = new IslandViews.Orb(svc); // Jarvis's orb, next to the name
        header.addView(cardOrb, size(24, 24, 8));
        cardState = label(13, 0xFF8E8E93, false);
        cardState.setGravity(Gravity.END);
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        rest.setMarginStart(px(8));
        header.addView(cardState, rest);
        cardBars = new IslandViews.Bars(svc);
        header.addView(cardBars, size(20, 16, 10));
        header.setOnClickListener(v -> collapse());
        expanded.addView(header);
        cardTask = label(17, 0xFFFFFFFF, true);
        cardTask.setMaxLines(2);
        expanded.addView(cardTask, line(14));
        cardStatus = label(14, 0xFFA1A1A6, false);
        cardStatus.setMaxLines(3);
        cardStatus.setId(View.generateViewId()); // (hidden while empty, see set)
        expanded.addView(cardStatus, line(6));
        cardProgress = label(12, 0xFF8E8E93, false);
        cardProgress.setId(View.generateViewId());
        cardProgress.setFontFeatureSettings("tnum");
        expanded.addView(cardProgress, line(8));
        LinearLayout buttons = row();
        primary = button();
        primary.setOnClickListener(v -> stopPressed());
        buttons.addView(primary, new LinearLayout.LayoutParams(0, px(44), 1));
        secondary = button();
        secondary.setText(R.string.island_open);
        secondary.setOnClickListener(v -> openBuddy());
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, px(44), 1);
        second.setMarginStart(px(10));
        buttons.addView(secondary, second);
        expanded.addView(buttons, line(16));
        shell.addView(expanded, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(svc);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Buddy's own icon, as it is. */
    private ImageView icon() {
        ImageView v = new ImageView(svc);
        v.setImageResource(R.mipmap.ic_launcher);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private TextView label(float sp, int color, boolean medium) {
        TextView t = new TextView(svc);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private TextView button() {
        TextView t = label(15, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        Glass bg = Glass.of(svc, Glass.RAISED, 0xFF2C2C2E, 0);
        bg.setCornerRadius(px(22));
        t.setBackground(new RippleDrawable(new ColorStateList(new int[][]{ // (nothing while a mouse is only over it)
                {android.R.attr.state_hovered, -android.R.attr.state_pressed}, {}}, new int[]{0, 0x33FFFFFF}), bg, null));
        t.setClickable(true);
        return t;
    }

    /** A size in dp (or WRAP_CONTENT for the width, with 0 for a height to wrap too), after a gap. */
    private LinearLayout.LayoutParams size(int w, int h, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w < 0 ? w : px(w),
                h == 0 ? LinearLayout.LayoutParams.WRAP_CONTENT : px(h));
        p.setMarginStart(px(gap));
        return p;
    }

    private LinearLayout.LayoutParams line(int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = px(gap);
        return p;
    }
}
