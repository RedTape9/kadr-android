package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.FrameLayout;

/** Covers the player with the guide and shrinks the running picture into its corner. */
final class PictureGuide {
    private final PlayerActivity screen;
    private final FrameLayout stage;
    private final View picture;
    private final GuidePanel panel;

    /**
     * @param stage of the player, whose first view shows the picture
     * @param leave called when the user goes back or has chosen something to watch
     */
    PictureGuide(PlayerActivity screen, FrameLayout stage, LiveTv live, Runnable leave) {
        this.screen = screen;
        this.stage = stage;
        picture = stage.getChildAt(0);
        panel =
                new GuidePanel(
                        screen,
                        new GuidePanel.Owner() {
                            public void close() {
                                leave.run();
                            }

                            public void play(LiveRequest request) {
                                live.play(request);
                                leave.run();
                            }
                        },
                        true);
        stage.addView(panel.view, MATCH_PARENT, MATCH_PARENT);
        panel.hole.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, h) -> v.post(this::fit));
        LiveRequest request = live.request();
        boolean listed = request.filter() != null;
        panel.show(
                listed ? request.filter() : IptvFilter.of(IptvKind.CHANNEL),
                screen.getString(listed ? R.string.iptv_channels_tab : R.string.iptv_all),
                listed ? request : null);
        panel.resume();
        panel.view.requestApplyInsets();
    }

    /** Puts the picture where the guide leaves room for it. */
    @android.annotation.SuppressLint("RtlHardcoded") // Places in a window are not mirrored.
    private void fit() {
        if (panel.view.getParent() == null) return;
        int[] corner = new int[2], hole = new int[2];
        stage.getLocationInWindow(corner);
        panel.hole.getLocationInWindow(hole);
        FrameLayout.LayoutParams place =
                new FrameLayout.LayoutParams(
                        panel.hole.getWidth(),
                        panel.hole.getHeight(),
                        Gravity.TOP | Gravity.LEFT);
        place.leftMargin = hole[0] - corner[0];
        place.topMargin = hole[1] - corner[1];
        resize(place);
    }

    private void resize(FrameLayout.LayoutParams place) {
        picture.setLayoutParams(place);
        picture.post(
                () -> {
                    if (screen.ready()) screen.service.engine.resized();
                });
    }

    /** One step back, which may be out of the guide. */
    void back() {
        panel.back();
    }

    void close() {
        panel.pause();
        stage.removeView(panel.view);
        resize(new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
    }
}
