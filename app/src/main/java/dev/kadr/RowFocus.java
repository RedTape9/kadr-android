package dev.kadr;

import android.view.*;
import android.widget.AbsListView;

import java.util.*;

/**
 * Left and right between a row and the buttons in it. Android only looks for views beside the
 * focused one, never inside or around it.
 */
final class RowFocus {
    private RowFocus() {}

    /** Whether the key has moved the focus. */
    static boolean move(View focus, int key) {
        if (focus == null
                || key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT)
            return false;
        boolean right = key == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean inwards = right == (focus.getLayoutDirection() == View.LAYOUT_DIRECTION_LTR);
        View row = row(focus);
        if (row == null) return false;
        List<View> stops = new ArrayList<>(row.getFocusables(View.FOCUS_FORWARD));
        stops.remove(row);
        stops.sort(Comparator.comparingInt(RowFocus::left));
        if (row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) Collections.reverse(stops);
        stops.add(0, row);
        int next = stops.indexOf(focus) + (inwards ? 1 : -1);
        return next >= 0 && next < stops.size() && stops.get(next).requestFocus();
    }

    private static int left(View view) {
        int[] place = new int[2];
        view.getLocationInWindow(place);
        return place[0];
    }

    /** The view itself or the row around it; null if it is neither row nor part of one. */
    private static View row(View view) {
        if (clickable(view))
            return view.getFocusables(View.FOCUS_FORWARD).size() > 1 ? view : null;
        for (ViewParent up = view.getParent(); up instanceof View parent; up = up.getParent())
            if (clickable(parent)) return parent;
        return null;
    }

    private static boolean clickable(View view) {
        return view instanceof ViewGroup
                && !(view instanceof AbsListView)
                && !FocusRing.absent(view)
                && view.isFocusable()
                && view.isClickable();
    }
}
