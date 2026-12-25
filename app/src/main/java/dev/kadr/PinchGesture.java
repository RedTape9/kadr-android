package dev.kadr;

import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

/** Two fingers enlarge and move the picture. */
final class PinchGesture extends ScaleGestureDetector.SimpleOnScaleGestureListener {
    private final PlayerActivity screen;
    private final ScaleGestureDetector detector;
    private Zoom.Pinch pinch;
    private int width, height;
    private float focusX, focusY;
    private boolean active;

    PinchGesture(PlayerActivity screen) {
        this.screen = screen;
        detector = new ScaleGestureDetector(screen, this);
        detector.setQuickScaleEnabled(false);
    }

    /** From the second finger until the last one leaves the screen. */
    boolean active() {
        return active;
    }

    void handle(MotionEvent event, int width, int height) {
        this.width = width;
        this.height = height;
        int action = event.getActionMasked();
        active = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
        if (screen.app().settings.get(Gestures.ZOOM) != Gestures.OFF)
            detector.onTouchEvent(event);
    }

    @Override
    public boolean onScaleBegin(ScaleGestureDetector d) {
        pinch = new Zoom.Pinch(screen.service.engine.zoom());
        focusX = d.getFocusX();
        focusY = d.getFocusY();
        return true;
    }

    @Override
    public boolean onScale(ScaleGestureDetector d) {
        float strength = screen.app().settings.get(Gestures.ZOOM) / 100f;
        pinch.pinch(
                (float) Math.pow(d.getScaleFactor(), strength),
                d.getFocusX() / width - .5f,
                d.getFocusY() / height - .5f);
        Zoom zoom =
                pinch.move((d.getFocusX() - focusX) / width, (d.getFocusY() - focusY) / height);
        focusX = d.getFocusX();
        focusY = d.getFocusY();
        screen.service.engine.zoom(zoom);
        screen.message(
                screen.getString(R.string.zoom_level, Texts.percent(screen, zoom.factor())));
        return true;
    }
}
