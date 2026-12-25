package dev.kadr;

import android.graphics.Insets;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.*;

/** The gestures for videos. Each one follows its setting in {@link Gestures}. */
class PlayerGestures extends GestureDetector.SimpleOnGestureListener implements TouchLayer {
    /** Width of the system's own area before Android can tell it. */
    private static final int EDGE = 24;

    final PlayerActivity screen;
    private final View surface;
    private final GestureDetector detector;
    private final PinchGesture pinch;
    private final AudioManager audio;
    private final Scrub scrub = new Scrub();
    private float initial;
    int width = 1, height = 1;
    private long target;
    private Float speedBefore;
    private boolean chained;

    enum Mode {
        NONE,
        /** Left to a subclass. */
        OTHER,
        IGNORED,
        SEEK,
        BRIGHTNESS,
        VOLUME
    }

    private Mode mode = Mode.NONE;

    PlayerGestures(PlayerActivity screen, View surface) {
        this.surface = surface;
        this.screen = screen;
        detector = new GestureDetector(screen, this);
        pinch = new PinchGesture(screen);
        audio = screen.getSystemService(AudioManager.class);
    }

    @Override
    public boolean handle(View view, MotionEvent event) {
        width = Math.max(1, view.getWidth());
        height = Math.max(1, view.getHeight());
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_DOWN) cancel(event);
        boolean pinching = event.getPointerCount() > 1 || pinch.active();
        if (pinching && usable()) pinch.handle(event, width, height);
        if (!pinching) detector.onTouchEvent(event);
        if (action == MotionEvent.ACTION_UP && mode == Mode.SEEK && usable())
            screen.service.session.seek(target);
        if (action == MotionEvent.ACTION_UP && mode == Mode.OTHER && usable()) finished();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            mode = Mode.NONE;
            release();
        }
        return true;
    }

    /** A second finger means zooming, not whatever the first one has begun. */
    private void cancel(MotionEvent event) {
        MotionEvent end = MotionEvent.obtain(event);
        end.setAction(MotionEvent.ACTION_CANCEL);
        detector.onTouchEvent(end);
        end.recycle();
        mode = Mode.IGNORED;
        release();
    }

    /** The finger of a swipe that began as {@link Mode#OTHER} has left the screen. */
    void finished() {}

    /** Whether there is a place to skip to and a speed to change. */
    boolean seekable() {
        return true;
    }

    boolean usable() {
        return screen.ready() && !screen.locked();
    }

    private <T> T setting(Setting<T> setting) {
        return screen.app().settings.get(setting);
    }

    @Override
    public boolean onDown(MotionEvent e) {
        mode = Mode.NONE;
        chained =
                usable()
                        && seekable()
                        && setting(Gestures.DOUBLE_TAP)
                        && screen.skips.continues(
                                Controls.side(e.getX(), width), SystemClock.uptimeMillis());
        return true;
    }

    /** After a double tap every further tap on that side skips again. */
    @Override
    public boolean onSingleTapUp(MotionEvent e) {
        if (chained) screen.jump(Controls.side(e.getX(), width));
        return true;
    }

    @Override
    public boolean onSingleTapConfirmed(MotionEvent e) {
        if (!chained) surface.performClick();
        return true;
    }

    @Override
    public boolean onDoubleTap(MotionEvent e) {
        if (!usable() || !setting(Gestures.DOUBLE_TAP)) return true;
        int side = seekable() ? Controls.side(e.getX(), width) : 0;
        if (side == 0) screen.service.toggle();
        else screen.jump(side);
        return true;
    }

    @Override
    public void onLongPress(MotionEvent e) {
        float speed = setting(Gestures.HOLD);
        if (speed == 0 || !usable() || !seekable() || !screen.service.engine.playing()) return;
        surface.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        speedBefore = screen.service.engine.speed();
        screen.service.engine.speed(speed);
        screen.hold("▶▶  " + Texts.speed(screen, speed));
    }

    private void release() {
        if (speedBefore == null) return;
        if (screen.ready()) screen.service.engine.speed(speedBefore);
        speedBefore = null;
        screen.hold(null);
    }

    @Override
    public boolean onScroll(MotionEvent down, MotionEvent next, float dx, float dy) {
        if (down == null || !usable()) return false;
        if (mode == Mode.NONE) mode = begin(down, Math.abs(dx) > Math.abs(dy));
        float up = (down.getY() - next.getY()) / height;
        switch (mode) {
            case SEEK -> seek(-dx / width, up);
            case BRIGHTNESS -> brightness(up);
            case VOLUME -> volume(up);
            case OTHER -> swiped((next.getX() - down.getX()) / width, up);
            default -> {}
        }
        return true;
    }

    /** A swipe that began as {@link Mode#OTHER} has reached this far, as shares of the screen. */
    void swiped(float across, float up) {}

    Mode begin(MotionEvent down, boolean horizontal) {
        if (!clearOfEdges(down)) return Mode.IGNORED;
        if (horizontal) {
            if (setting(Gestures.SEEK) == Gestures.OFF || !screen.service.engine.seekable())
                return Mode.IGNORED;
            target = Math.max(0, screen.service.engine.position());
            scrub.begin(target);
            return Mode.SEEK;
        }
        boolean left = down.getX() < width / 2f;
        if (setting(left ? Gestures.BRIGHTNESS : Gestures.VOLUME) == Gestures.OFF)
            return Mode.IGNORED;
        initial = left ? currentBrightness() : currentVolume();
        return left ? Mode.BRIGHTNESS : Mode.VOLUME;
    }

    final boolean clearOfEdges(MotionEvent down) {
        int edge = screen.dp(EDGE), left = edge, top = edge, right = edge, bottom = edge;
        WindowInsets insets = surface.getRootWindowInsets();
        if (Build.VERSION.SDK_INT >= 29 && insets != null) {
            Insets system = insets.getSystemGestureInsets();
            left = Math.max(left, system.left);
            top = Math.max(top, system.top);
            right = Math.max(right, system.right);
            bottom = Math.max(bottom, system.bottom);
        }
        return Controls.inside(
                down.getX(), down.getY(), width, height, left, top, right, bottom);
    }

    private void seek(float across, float up) {
        target =
                scrub.move(
                        across, up, setting(Gestures.SEEK), screen.service.engine.duration());
        String time = Playback.time(target);
        screen.message(
                scrub.precision() == 1
                        ? time
                        : screen.getString(
                                R.string.seek_fine, time, Texts.percent(screen, scrub.precision())));
    }

    private float currentBrightness() {
        float own = screen.getWindow().getAttributes().screenBrightness;
        if (own >= 0) return own;
        return Settings.System.getInt(
                        screen.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128)
                / 255f;
    }

    private void brightness(float up) {
        float value = Controls.level(initial, up * setting(Gestures.BRIGHTNESS) / 100);
        WindowManager.LayoutParams lp = screen.getWindow().getAttributes();
        lp.screenBrightness = Math.max(.02f, value);
        screen.getWindow().setAttributes(lp);
        screen.message(
                screen.getString(R.string.brightness_level, Texts.percent(screen, value)));
    }

    private int steps() {
        return Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    private float currentVolume() {
        int remote = screen.service.engine.remoteVolume();
        if (remote >= 0) return remote / 100f;
        int step = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        return new Loudness(step, screen.service.engine.volume()).level(steps());
    }

    private void volume(float up) {
        if (screen.service.engine.renderer() != null) {
            int level = Math.round((initial + up * setting(Gestures.VOLUME) / 100) * 100);
            if (screen.service.engine.remoteVolume() >= 0)
                screen.service.engine.remoteVolume(level);
            screen.volumeElsewhere();
            return;
        }
        boolean boost = setting(SoundPreferences.BOOST);
        float level = Math.max(0, initial + up * setting(Gestures.VOLUME) / 100);
        Loudness loudness = Loudness.of(level, steps(), boost);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, loudness.step(), 0);
        if (boost) screen.app().settings.set(SoundPreferences.VOLUME, loudness.percent());
        screen.message(
                screen.getString(
                        R.string.volume_level,
                        Texts.percent(screen, Math.min(boost ? 2 : 1, level))));
    }
}
