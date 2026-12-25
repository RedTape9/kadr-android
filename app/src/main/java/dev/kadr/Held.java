package dev.kadr;

import android.graphics.Rect;
import android.view.*;
import android.widget.*;

/** Other ways to say what a long press says: the menu key and the right mouse button. */
final class Held {
    private Held() {}

    /** Whether the focused view had something to offer. */
    static boolean press(View view) {
        if (view instanceof EditText) return false;
        if (view instanceof AbsListView list) {
            var listener = list.getOnItemLongClickListener();
            int index = list.getSelectedItemPosition();
            return listener != null
                    && list.getSelectedView() != null
                    && listener.onItemLongClick(
                            list, list.getSelectedView(), index, list.getSelectedItemId());
        }
        return view != null && view.isLongClickable() && view.performLongClick();
    }

    static boolean click(View root, MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_BUTTON_PRESS
                || event.getActionButton() != MotionEvent.BUTTON_SECONDARY) return false;
        View target = find(root, Math.round(event.getRawX()), Math.round(event.getRawY()));
        return target != null && !(target instanceof EditText) && target.performLongClick();
    }

    /** The innermost view at this place that can be pressed for longer. */
    private static View find(View view, int x, int y) {
        Rect area = new Rect();
        int[] place = new int[2];
        view.getLocationOnScreen(place);
        area.set(place[0], place[1], place[0] + view.getWidth(), place[1] + view.getHeight());
        if (!view.isShown() || !area.contains(x, y)) return null;
        if (view instanceof ViewGroup group)
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = find(group.getChildAt(i), x, y);
                if (found != null) return found;
            }
        return view.isLongClickable() ? view : null;
    }
}
