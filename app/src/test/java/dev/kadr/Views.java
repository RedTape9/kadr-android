package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Finds visible views the way a person or a screen reader does. */
final class Views {
    private Views() {}

    static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** For work that is done in the background. */
    static void until(BooleanSupplier done) {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!done.getAsBoolean()) {
            assertTrue("Did not happen in time", System.nanoTime() < end);
            idle();
            Thread.yield();
        }
        idle();
    }

    static List<View> all(View root, String label) {
        idle();
        List<View> found = new ArrayList<>();
        collect(root, found, label);
        return found;
    }

    private static void collect(View view, List<View> found, String label) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (label.contentEquals(
                view.getContentDescription() != null
                        ? view.getContentDescription()
                        : view instanceof TextView text ? text.getText() : "")) found.add(view);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                collect(group.getChildAt(i), found, label);
    }

    static boolean shows(View root, String label) {
        return !all(root, label).isEmpty();
    }

    /** Clicks the last match, because shelves are above lists. */
    static View row(View root, String label) {
        List<View> found = all(root, label);
        assertFalse(label, found.isEmpty());
        View view = found.get(found.size() - 1);
        while (!view.hasOnClickListeners()) view = (View) view.getParent();
        return view;
    }

    static AlertDialog dialog() {
        idle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    static void choose(int row) {
        dialog().getListView().performItemClick(null, row, row);
        idle();
    }

    static void press(int button) {
        dialog().getButton(button).performClick();
        idle();
    }

    static EditText input() {
        return find(dialog().getWindow().getDecorView(), EditText.class);
    }

    static <T extends View> T find(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                T result = find(group.getChildAt(i), type);
                if (result != null) return result;
            }
        return null;
    }
}
