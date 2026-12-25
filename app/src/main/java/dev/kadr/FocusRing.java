package dev.kadr;

import android.graphics.Outline;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.AbsListView;

/**
 * Marks the focused view of a window, whoever built it. Dialogs get the same mark from the theme.
 */
final class FocusRing {
    private static final int LIGHT = 3, DARK = 1;

    private FocusRing() {}

    static void install(Screen screen) {
        screen.getWindow()
                .getDecorView()
                .getViewTreeObserver()
                .addOnGlobalFocusChangeListener((before, now) -> mark(screen, now));
    }

    /** The mark follows the state of the view, so it can stay where it is. */
    private static void mark(Screen screen, View view) {
        // Lists mark the row instead.
        if (view == null || view instanceof AbsListView || view.getForeground() != null) return;
        view.setForeground(ring(screen, radius(view)));
    }

    /** For views that fill the screen, where a line around the picture would only disturb. */
    static void none(View view) {
        view.setForeground(new ColorDrawable(0));
        view.setDefaultFocusHighlightEnabled(false);
    }

    /** Whether the view is only a stage for others. */
    static boolean absent(View view) {
        return view.getForeground() instanceof ColorDrawable;
    }

    private static float radius(View view) {
        Outline outline = new Outline();
        if (view.getBackground() != null) view.getBackground().getOutline(outline);
        return Math.max(0, outline.getRadius());
    }

    private static Drawable ring(Screen screen, float radius) {
        int light = screen.dp(LIGHT);
        LayerDrawable ring =
                new LayerDrawable(
                        new Drawable[] {
                            line(Screen.WHITE, light, radius),
                            line(Screen.INK, screen.dp(DARK), Math.max(0, radius - light))
                        });
        ring.setLayerInset(1, light, light, light, light);
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[] {android.R.attr.state_focused}, ring);
        return result;
    }

    private static Drawable line(int color, int width, float radius) {
        GradientDrawable line = new GradientDrawable();
        line.setStroke(width, color);
        line.setCornerRadius(radius);
        return line;
    }
}
