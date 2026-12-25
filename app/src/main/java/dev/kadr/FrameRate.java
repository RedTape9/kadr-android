package dev.kadr;

import android.annotation.SuppressLint;
import android.os.Build;
import android.view.*;

import java.util.*;

/**
 * Asks the display for a refresh rate that suits the video. Since Android 11 the system decides on
 * the wish of the picture's surface; before that the window picks one of the display's modes.
 */
final class FrameRate {
    private final PlayerActivity screen;
    private String known = "";
    private float rate, asked;
    private Surface surface;

    FrameRate(PlayerActivity screen) {
        this.screen = screen;
    }

    /** Call often; only changes reach the system. */
    void update() {
        VideoEngine engine = screen.service.engine;
        boolean wanted =
                screen.app().settings.get(PicturePreferences.FRAME_RATE)
                        && engine.renderer() == null
                        && !screen.isInPictureInPictureMode()
                        && screen.service.session.failure() == null
                        && !screen.service.session.ended();
        ask(wanted ? rate(engine) * engine.speed() : 0, engine.surface());
    }

    /** Leaves the display to the rest of the system again. */
    void reset() {
        if (screen.service != null) ask(0, screen.service.engine.surface());
    }

    /** What the media says is asked for only until it is known. */
    private float rate(VideoEngine engine) {
        int track = engine.selected(Track.Kind.VIDEO);
        String current = screen.service.session.current() + " " + track;
        if (!current.equals(known)) rate = 0;
        known = current;
        if (rate == 0 && track != Track.NONE)
            for (Track each : engine.tracks(Track.Kind.VIDEO))
                if (each.id() == track) rate = each.frameRate();
        return rate;
    }

    private void ask(float frames, Surface now) {
        float usable = RefreshRate.known(frames) ? frames : 0;
        if (Build.VERSION.SDK_INT >= 30 && (now == null || !now.isValid())) {
            // The next surface knows nothing of the wish, even if it is the same object.
            surface = null;
            return;
        }
        if (usable == asked && now == surface) return;
        asked = usable;
        surface = now;
        if (Build.VERSION.SDK_INT < 30) mode(usable);
        else wish(now, usable);
    }

    @SuppressLint("NewApi") // Checked by the caller; lint does not follow it.
    private void wish(Surface to, float frames) {
        int fixed =
                frames == 0
                        ? Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
                        : Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE;
        try {
            // A phone must not flicker; on a TV the user's system setting has the last word.
            if (Build.VERSION.SDK_INT >= 31)
                to.setFrameRate(
                        frames,
                        fixed,
                        Tv.is(screen)
                                ? Surface.CHANGE_FRAME_RATE_ALWAYS
                                : Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS);
            else to.setFrameRate(frames, fixed);
        } catch (IllegalArgumentException | IllegalStateException gone) {
            // The surface has disappeared meanwhile and takes the wish with it.
        }
    }

    private void mode(float frames) {
        int wanted = 0;
        if (frames > 0) {
            Display display = screen.getWindowManager().getDefaultDisplay();
            List<RefreshRate.Mode> all = new ArrayList<>();
            for (Display.Mode mode : display.getSupportedModes()) all.add(mode(mode));
            RefreshRate.Mode now = mode(display.getMode());
            wanted = RefreshRate.best(frames, now, all).id();
        }
        WindowManager.LayoutParams window = screen.getWindow().getAttributes();
        if (window.preferredDisplayModeId == wanted) return;
        window.preferredDisplayModeId = wanted;
        screen.getWindow().setAttributes(window);
    }

    private static RefreshRate.Mode mode(Display.Mode mode) {
        return new RefreshRate.Mode(
                mode.getModeId(),
                mode.getPhysicalWidth(),
                mode.getPhysicalHeight(),
                mode.getRefreshRate());
    }
}
