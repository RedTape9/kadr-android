package dev.kadr;

import android.annotation.SuppressLint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.FrameLayout;

@SuppressLint("ViewConstructor")
final class GestureSurface extends FrameLayout {
    private TouchLayer layer;

    GestureSurface(PlayerActivity screen) {
        super(screen);
        layer = new PlayerGestures(screen, this);
        FocusRing.none(this);
    }

    /** Replaces everything that touches do. */
    void layer(TouchLayer value) {
        layer = value;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return layer.handle(this, event);
    }

    /** The screen decides what keys do, also those that would click other views. */
    @Override
    public boolean onKeyDown(int key, KeyEvent event) {
        return false;
    }

    @Override
    public boolean onKeyUp(int key, KeyEvent event) {
        return false;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
