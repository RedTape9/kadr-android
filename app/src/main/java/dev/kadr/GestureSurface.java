package dev.kadr;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.widget.FrameLayout;

@SuppressLint("ViewConstructor")
final class GestureSurface extends FrameLayout {
    private TouchLayer layer;

    GestureSurface(PlayerActivity screen) {
        super(screen);
        layer = new PlayerGestures(screen, this);
    }

    /** Replaces everything that touches do. */
    void layer(TouchLayer value) {
        layer = value;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return layer.handle(this, event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
