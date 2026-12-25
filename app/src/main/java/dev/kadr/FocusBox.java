package dev.kadr;

import android.view.FocusFinder;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;

/**
 * Keeps the arrows of a remote control inside while it covers another screen, which would use
 * them for something else.
 */
@SuppressWarnings("ViewConstructor")
class FocusBox extends LinearLayout {
    FocusBox(Screen screen) {
        super(screen);
        setOrientation(VERTICAL);
        // Touches must not reach what is below.
        setClickable(true);
        setFocusable(false);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (super.dispatchKeyEvent(event)) return true;
        int direction =
                switch (event.getKeyCode()) {
                    case KeyEvent.KEYCODE_DPAD_UP -> FOCUS_UP;
                    case KeyEvent.KEYCODE_DPAD_DOWN -> FOCUS_DOWN;
                    case KeyEvent.KEYCODE_DPAD_LEFT -> FOCUS_LEFT;
                    case KeyEvent.KEYCODE_DPAD_RIGHT -> FOCUS_RIGHT;
                    default -> 0;
                };
        if (direction == 0) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            View next =
                    FocusFinder.getInstance().findNextFocus(this, findFocus(), direction);
            if (next != null) next.requestFocus(direction);
        }
        return true;
    }
}
