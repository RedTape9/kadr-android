package dev.kadr;

import android.view.MotionEvent;
import android.view.View;

/**
 * Channels have no place to seek to. Swiping sideways or, in the middle, up and down changes the
 * channel instead; everything else works as with videos.
 */
final class LiveGestures extends PlayerGestures {
    /** Share of the screen a finger has to cross. */
    private static final float ENOUGH = .15f;

    private float across, up;

    LiveGestures(PlayerActivity screen, View surface) {
        super(screen, surface);
    }

    private boolean channel() {
        return screen.live() != null && screen.service.live.channel();
    }

    @Override
    boolean seekable() {
        return !channel();
    }

    @Override
    Mode begin(MotionEvent down, boolean horizontal) {
        boolean zaps = horizontal || Controls.side(down.getX(), width) == 0;
        if (!channel() || !zaps) return super.begin(down, horizontal);
        across = up = 0;
        return clearOfEdges(down) ? Mode.OTHER : Mode.IGNORED;
    }

    @Override
    void swiped(float across, float up) {
        this.across = across;
        this.up = up;
    }

    @Override
    void finished() {
        float way = Math.abs(up) > Math.abs(across) ? up : -across;
        if (Math.abs(way) >= ENOUGH) screen.service.step(way > 0 ? 1 : -1);
    }
}
