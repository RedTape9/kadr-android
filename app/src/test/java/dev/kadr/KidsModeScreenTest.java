package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.os.*;
import android.view.*;
import android.widget.EditText;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class KidsModeScreenTest {
    private final PlayerRig rig = new PlayerRig();

    @Before
    public void play() {
        rig.play("content://test/a.mkv");
    }

    @After
    public void close() {
        rig.close();
    }

    private void start() {
        rig.click(R.string.more);
        rig.pick(R.string.kids_mode);
        rig.click(R.string.kids_start);
        rig.pass(10);
    }

    private void type(String pin) {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        find((ViewGroup) dialog.getWindow().getDecorView()).setText(pin);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    }

    private static EditText find(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            EditText field =
                    group.getChildAt(i) instanceof EditText edit
                            ? edit
                            : group.getChildAt(i) instanceof ViewGroup inner ? find(inner) : null;
            if (field != null) return field;
        }
        return null;
    }

    /** Waits for the slow check in the background. */
    private void await(java.util.function.BooleanSupplier condition) {
        long until = System.nanoTime() + 20_000_000_000L;
        while (!condition.getAsBoolean()) {
            assertTrue("Too slow", System.nanoTime() < until);
            rig.pass(100);
            Thread.yield();
        }
    }

    private void press(int key) {
        rig.screen.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        rig.screen.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    }

    @Test
    public void firstStartSetsThePinThatEndsIt() {
        start();
        assertFalse(rig.service.kids.active());
        type("4711");
        type("4712");
        assertFalse("the PINs differ", rig.service.kids.active());
        type("4711");
        await(() -> rig.service.kids.active());
        rig.pass(400);
        assertFalse(rig.shows("Pause"));

        rig.screen.onBackPressed();
        assertFalse(rig.screen.isFinishing());
        press(KeyEvent.KEYCODE_SPACE);
        assertTrue("keys do nothing", rig.service.session.active());
        rig.screen.tap();
        rig.click(R.string.kids_mode);
        rig.click(R.string.unlock);
        type("0000");
        rig.pass(300);
        assertTrue(rig.service.kids.active());
        await(() -> rig.app.pin.waiting() == 0);
        type("4711");
        await(() -> !rig.service.kids.active());
        rig.pass(400);
        assertTrue(rig.shows("Pause"));
    }

    @Test
    public void cornersEndItWithoutAPin() {
        rig.app.settings.set(KidsPreferences.PIN, false);
        start();
        assertTrue(rig.service.kids.active());
        KidsLayer layer = (KidsLayer) rig.view(R.string.kids_mode);
        layer.layout(0, 0, 1000, 500);
        for (int[] corner : new int[][] {{9, 9}, {990, 9}, {990, 490}, {9, 490}}) {
            assertTrue(rig.service.kids.active());
            MotionEvent touch =
                    MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, corner[0], corner[1], 0);
            layer.dispatchTouchEvent(touch);
            touch.setAction(MotionEvent.ACTION_CANCEL);
            layer.dispatchTouchEvent(touch);
        }
        assertFalse(rig.service.kids.active());
    }

    @Test
    public void locksAreOptionalAndSurviveRecreation() {
        rig.app.settings.set(KidsPreferences.PIN, false);
        rig.app.settings.set(KidsPreferences.LOCK_VOLUME, true);
        start();
        assertTrue(
                rig.screen.dispatchKeyEvent(
                        new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)));
        rig.player.recreate();
        rig.screen = rig.player.get();
        rig.pass(700);
        assertFalse(rig.shows("Pause"));
        assertTrue(rig.shows("Kids mode"));
        rig.app.settings.set(KidsPreferences.LOCK_BACK, false);
        rig.screen.onBackPressed();
        assertTrue(rig.screen.isFinishing());
        assertFalse("no way around it", rig.service.mini);
    }

    @Test
    public void endOfTheTimeIsShown() {
        rig.app.settings.set(KidsPreferences.PIN, false);
        rig.app.settings.set(KidsPreferences.EPISODES, 1);
        rig.engine.length = 600_000;
        start();
        rig.engine.time = 599_990;
        rig.pass(400);
        rig.pass(400);
        assertTrue(rig.shows("That’s it for now"));
        assertFalse(rig.service.session.active());
    }
}
