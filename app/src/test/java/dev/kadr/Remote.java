package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.time.Duration;
import java.util.*;

/** Uses the app with nothing but keys, the way the system delivers them to the window on top. */
final class Remote {
    private final Activity activity;

    Remote(Activity activity) {
        this.activity = activity;
        settle();
        assertFalse("Call pickUp() first", window().isInTouchMode());
    }

    /** Nobody touches the screen. Has to be known before the first window opens. */
    static void pickUp() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .setInTouchMode(false);
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
    }

    /** The dialog on top or else the screen. */
    View window() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        boolean on = dialog != null && dialog.isShowing();
        return (on ? dialog.getWindow() : activity.getWindow()).getDecorView();
    }

    private void send(int key) {
        for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            long now = android.os.SystemClock.uptimeMillis();
            KeyEvent event =
                    new KeyEvent(
                            now, now, action, key, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0,
                            InputDevice.SOURCE_DPAD | InputDevice.SOURCE_KEYBOARD);
            Object root = ReflectionHelpers.callInstanceMethod(window(), "getViewRootImpl");
            if (!window().hasWindowFocus()) {
                ReflectionHelpers.callInstanceMethod(
                        root, "windowFocusChanged", ClassParameter.from(boolean.class, true));
                shadowOf(Looper.getMainLooper()).idle();
            }
            // Skips the input method, which has nothing to say about these keys.
            ReflectionHelpers.callInstanceMethod(
                    root, "dispatchKeyFromIme", ClassParameter.from(KeyEvent.class, event));
            shadowOf(Looper.getMainLooper()).idle();
        }
        settle();
    }

    Remote press(int... keys) {
        for (int key : keys) send(key);
        return this;
    }

    View focus() {
        return window().findFocus();
    }

    /** What the user sees marked: the view with the focus, or the row of a list. */
    View marked() {
        View focus = focus();
        return focus instanceof AbsListView list && list.getSelectedView() != null
                ? list.getSelectedView()
                : focus;
    }

    static boolean says(View view, String label) {
        if (view == null || view.getVisibility() != View.VISIBLE) return false;
        if (view.getContentDescription() != null
                && label.contentEquals(view.getContentDescription())) return true;
        if (view instanceof TextView text && label.contentEquals(text.getText())) return true;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                if (says(group.getChildAt(i), label)) return true;
        return false;
    }

    /** Finds a way to the control with the arrow keys alone and presses OK. */
    Remote open(String label) {
        reach(label);
        return press(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    Remote open(int label) {
        return open(activity.getString(label));
    }

    Remote reach(String label) {
        if (on(label)) return this;
        int[] arrows = {
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_LEFT
        };
        Set<String> seen = new HashSet<>();
        List<String> way = new ArrayList<>();
        Random random = new Random(1);
        for (int round = 0; round < 400; round++) {
            boolean moved = false;
            for (int arrow : arrows) {
                if (!seen.add(place(marked()) + arrow)) continue;
                press(arrow);
                assertVisible();
                way.add(name(marked()));
                if (on(label)) return this;
                moved = true;
                break;
            }
            if (!moved) {
                int arrow = arrows[random.nextInt(4)];
                for (int i = random.nextInt(8); i >= 0 && !on(label); i--) press(arrow);
            }
            if (on(label)) return this;
        }
        fail("Cannot be reached with the arrow keys: " + label + ", only " + new LinkedHashSet<>(way));
        return this;
    }

    /** Whether OK would now do what the label says. */
    boolean on(String label) {
        View marked = marked();
        return marked != null
                && (marked.isClickable()
                        || marked instanceof SeekBar
                        || marked.getParent() instanceof AbsListView)
                && says(marked, label);
    }

    private static String place(View view) {
        if (view == null) return "-";
        int[] at = new int[2];
        view.getLocationInWindow(at);
        String row =
                view.getParent() instanceof AbsListView list
                        ? "/" + list.getSelectedItemPosition()
                        : "";
        return System.identityHashCode(view) + "@" + at[0] + "," + at[1] + row + ":";
    }

    /** The mark has to change the picture around the control. */
    void assertVisible() {
        View marked = marked();
        assertNotNull("Nothing has the focus", marked);
        if (marked.getClass().getSimpleName().matches("GestureSurface|KidsLayer")) return;
        String name = name(marked);
        Rect area = new Rect();
        assertTrue(name + " is outside the screen", marked.getGlobalVisibleRect(area));
        assertTrue(name + " is hardly visible", area.width() > 20 && area.height() > 20);
        View focus = focus();
        Bitmap with = picture(focus);
        focus.setSelected(focus.isSelected());
        android.graphics.drawable.Drawable ring =
                focus instanceof AbsListView list ? list.getSelector() : focus.getForeground();
        assertNotNull(name + " has no mark", ring);
        int[] state = ring.getState();
        ring.setState(new int[0]);
        Bitmap without = picture(focus);
        ring.setState(state);
        int different = 0;
        for (int x = 0; x < with.getWidth(); x += 1)
            for (int y = 0; y < with.getHeight(); y += 1)
                if (with.getPixel(x, y) != without.getPixel(x, y)) different++;
        assertTrue(name + " looks the same with the focus", different > 100);
    }

    private static Bitmap picture(View view) {
        Bitmap image =
                Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));
        return image;
    }

    static String name(View view) {
        return view.getClass().getSimpleName() + " " + describe(view).trim();
    }

    private static String describe(View view) {
        if (view.getContentDescription() != null) return view.getContentDescription().toString();
        if (view instanceof TextView text) return text.getText().toString();
        StringJoiner parts = new StringJoiner(" ");
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) parts.add(describe(group.getChildAt(i)));
        return parts.toString();
    }
}
