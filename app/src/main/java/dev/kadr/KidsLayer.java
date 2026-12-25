package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;

/** Lies above everything in kids mode and lets nothing through but the way out. */
@SuppressLint("ViewConstructor")
final class KidsLayer extends FrameLayout {
    private static final int SHOWN = 3000;
    private final PlayerActivity screen;
    private final CornerCode corners = new CornerCode();
    private final ImageButton lock;
    private final TextView over;
    private final Runnable hide = this::hideLock;

    KidsLayer(PlayerActivity screen) {
        super(screen);
        this.screen = screen;
        setClickable(true);
        // Keys would otherwise reach the buttons below.
        setFocusable(true);
        FocusRing.none(this);
        over = screen.heading(screen.getString(R.string.kids_over), 22);
        addView(over, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        lock = screen.icon(R.drawable.ic_lock, R.string.unlock, this::ask);
        lock.setBackground(screen.tile(screen.palette.surface(), 30));
        LayoutParams place =
                new LayoutParams(
                        screen.dp(54), screen.dp(54), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        place.bottomMargin = screen.dp(28);
        addView(lock, place);
        setOnClickListener(v -> showLock());
        setContentDescription(screen.getString(R.string.kids_mode));
        screen.safeArea(this);
        setVisibility(GONE);
    }

    private boolean withPin() {
        return screen.app().settings.get(KidsPreferences.PIN) && screen.app().pin.exists();
    }

    boolean active() {
        return getVisibility() == VISIBLE;
    }

    /** Follows the state, which outlives the screen. */
    void render(KidsMode kids) {
        if (kids.active() != active()) {
            setVisibility(kids.active() ? VISIBLE : GONE);
            hideLock();
            if (kids.active()) requestFocus();
            screen.kidsChanged();
        }
        over.setVisibility(kids.expired() ? VISIBLE : GONE);
        setBackgroundColor(kids.expired() ? 0xf0101314 : 0);
    }

    private void showLock() {
        if (!withPin()) return;
        lock.setVisibility(VISIBLE);
        if (!isInTouchMode()) lock.requestFocus();
        removeCallbacks(hide);
        postDelayed(hide, SHOWN);
    }

    private void hideLock() {
        lock.setVisibility(GONE);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                && !withPin()
                && corners.touch(
                        event.getX(),
                        event.getY(),
                        getWidth(),
                        getHeight(),
                        SystemClock.uptimeMillis())) end();
        return super.onInterceptTouchEvent(event);
    }

    private void ask() {
        new PinDialog(screen).unlock(this::end);
    }

    private void end() {
        if (!screen.ready()) return;
        screen.service.kids.stop();
        render(screen.service.kids);
    }
}
