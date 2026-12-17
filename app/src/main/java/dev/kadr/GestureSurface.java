package dev.kadr;

import android.view.MotionEvent;
import android.widget.FrameLayout;

final class GestureSurface extends FrameLayout {
    private final PlayerGestures gestures;

    GestureSurface(PlayerActivity screen) {
        super(screen);
        gestures = new PlayerGestures(screen, this);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return gestures.handle(this, event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
