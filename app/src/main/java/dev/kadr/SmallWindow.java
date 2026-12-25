package dev.kadr;

import android.app.*;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.util.Rational;
import android.view.View;

import java.util.*;

/** Picture-in-picture: its shape, its buttons and when it starts. */
final class SmallWindow {
    private final PlayerActivity screen;
    private List<Object> shown = List.of();

    SmallWindow(PlayerActivity screen) {
        this.screen = screen;
    }

    private boolean supported() {
        return screen.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    void enter() {
        boolean entered = false;
        try {
            entered = supported() && screen.enterPictureInPictureMode(params());
        } catch (IllegalStateException | IllegalArgumentException refused) {
            // Some devices report the feature but do not allow it.
        }
        if (!entered) screen.toast(R.string.picture_in_picture_unavailable);
    }

    /** Before Android 12 the app itself has to start it when the user goes elsewhere. */
    void leaving() {
        if (Build.VERSION.SDK_INT < 31 && automatic()) enter();
    }

    private boolean automatic() {
        return supported()
                && screen.ready()
                && !screen.isFinishing()
                && screen.service.session.active()
                && !screen.service.kids.active()
                && !screen.service.secret()
                && screen.app().settings.get(Preferences.AUTO_PIP);
    }

    /** Call often; only changes reach the system. */
    void update() {
        if (!supported()) return;
        List<Object> now =
                Arrays.asList(
                        automatic(),
                        screen.service.session.active(),
                        several(),
                        shape(),
                        place());
        if (now.equals(shown)) return;
        shown = now;
        try {
            screen.setPictureInPictureParams(params());
        } catch (IllegalStateException | IllegalArgumentException refused) {
            // See enter().
        }
    }

    PictureInPictureParams params() {
        var builder =
                new PictureInPictureParams.Builder().setAspectRatio(shape()).setActions(actions());
        if (!screen.isInPictureInPictureMode()) builder.setSourceRectHint(place());
        if (Build.VERSION.SDK_INT >= 31)
            builder.setAutoEnterEnabled(automatic()).setSeamlessResizeEnabled(true);
        return builder.build();
    }

    private PictureSize size() {
        if (!screen.ready()) return PictureSize.UNKNOWN;
        PictureSize size = screen.service.engine.size();
        return screen.service.engine.look().rotation() % 180 == 0
                ? size
                : new PictureSize(size.height(), size.width());
    }

    private Rational shape() {
        int[] shape = size().window();
        return new Rational(shape[0], shape[1]);
    }

    /** Lets the transition start from the picture instead of the black around it. */
    private Rect place() {
        View area = screen.videoArea();
        int[] place = size().place(area.getWidth(), area.getHeight());
        return new Rect(place[0], place[1], place[2], place[3]);
    }

    private boolean several() {
        return screen.service.live.channel()
                || screen.service.session.policy().queue().size() > 1;
    }

    private List<RemoteAction> actions() {
        if (!screen.ready()) return List.of();
        Session session = screen.service.session;
        boolean several = several(), playing = session.active();
        List<RemoteAction> result = new ArrayList<>();
        int skip = screen.app().settings.get(Preferences.SKIP);
        var resources = screen.getResources();
        result.add(
                several
                        ? action(R.drawable.ic_prev, "prev", screen.getString(R.string.previous))
                        : action(
                                R.drawable.ic_prev,
                                "back",
                                resources.getQuantityString(R.plurals.skip_back, skip, skip)));
        result.add(
                action(
                        playing ? R.drawable.ic_pause : R.drawable.ic_play,
                        "toggle",
                        screen.getString(playing ? R.string.pause : R.string.play)));
        result.add(
                several
                        ? action(R.drawable.ic_next, "next", screen.getString(R.string.next))
                        : action(
                                R.drawable.ic_next,
                                "forward",
                                resources.getQuantityString(R.plurals.skip_forward, skip, skip)));
        return result;
    }

    private RemoteAction action(int icon, String command, String name) {
        return new RemoteAction(
                Icon.createWithResource(screen, icon),
                name,
                name,
                PlaybackService.command(screen, command));
    }
}
