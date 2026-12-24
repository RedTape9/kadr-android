package dev.kadr;

import android.media.AudioManager;
import android.provider.Settings;
import android.view.*;

final class PlayerGestures extends GestureDetector.SimpleOnGestureListener {
    private final PlayerActivity screen;
    private final View surface;
    private final GestureDetector detector;
    private final AudioManager audio;
    private float initial, distance;
    private int width, height;
    private long start, target;

    private enum Mode {
        NONE,
        SEEK,
        BRIGHTNESS,
        VOLUME
    }

    private Mode mode = Mode.NONE;

    PlayerGestures(PlayerActivity screen, View surface) {
        this.surface = surface;
        this.screen = screen;
        detector = new GestureDetector(screen, this);
        audio = screen.getSystemService(AudioManager.class);
    }

    boolean handle(View view, MotionEvent event) {
        width = Math.max(1, view.getWidth());
        height = Math.max(1, view.getHeight());
        detector.onTouchEvent(event);
        boolean done = event.getActionMasked() == MotionEvent.ACTION_UP && mode == Mode.SEEK;
        if (done && zaps()) screen.service.step(distance < 0 ? 1 : -1);
        else if (done && screen.ready() && !broadcast()) screen.service.session.seek(target);
        return true;
    }

    private boolean broadcast() {
        return screen.live() != null && screen.service.live.channel();
    }

    /** A channel has no place to seek to, so the same swipe changes the channel. */
    private boolean zaps() {
        return broadcast() && Math.abs(distance) > width * .15f;
    }

    public boolean onDown(MotionEvent e) {
        distance = 0;
        mode = Mode.NONE;
        start = screen.ready() ? screen.service.engine.position() : 0;
        return true;
    }

    public boolean onSingleTapConfirmed(MotionEvent e) {
        surface.performClick();
        return true;
    }

    public boolean onDoubleTap(MotionEvent e) {
        if (screen.locked() || !screen.ready()) return true;
        if (broadcast()) screen.service.toggle();
        else if (e.getX() < width * .35) screen.jump(-1);
        else if (e.getX() > width * .65) screen.jump(1);
        else screen.service.toggle();
        return true;
    }

    public boolean onScroll(MotionEvent down, MotionEvent next, float dx, float dy) {
        if (down == null || !screen.ready() || screen.locked()) return false;
        int stream = AudioManager.STREAM_MUSIC;
        int max = Math.max(1, audio.getStreamMaxVolume(stream));
        Window window = screen.getWindow();
        WindowManager.LayoutParams lp = window.getAttributes();
        if (mode == Mode.NONE) {
            if (Math.abs(dx) > Math.abs(dy)) mode = Mode.SEEK;
            else if (down.getX() < width / 2f) {
                mode = Mode.BRIGHTNESS;
                initial =
                        lp.screenBrightness < 0
                                ? Settings.System.getInt(
                                                screen.getContentResolver(),
                                                Settings.System.SCREEN_BRIGHTNESS,
                                                128)
                                        / 255f
                                : lp.screenBrightness;
            } else {
                mode = Mode.VOLUME;
                initial = (float) audio.getStreamVolume(stream) / max;
            }
        }
        distance = next.getX() - down.getX();
        if (mode == Mode.SEEK && broadcast()) return true;
        if (mode == Mode.SEEK) {
            target =
                    Controls.scrub(
                            start,
                            (next.getX() - down.getX()) / width,
                            screen.service.engine.duration());
            screen.message(Playback.time(target));
        } else {
            float value = Controls.level(initial, (down.getY() - next.getY()) / height);
            if (mode == Mode.BRIGHTNESS) {
                lp.screenBrightness = Math.max(.02f, value);
                window.setAttributes(lp);
            } else audio.setStreamVolume(stream, Math.round(value * max), 0);
            screen.message(
                    screen.getString(
                            mode == Mode.BRIGHTNESS
                                    ? R.string.brightness_level
                                    : R.string.volume_level,
                            Texts.percent(screen, value)));
        }
        return true;
    }
}
