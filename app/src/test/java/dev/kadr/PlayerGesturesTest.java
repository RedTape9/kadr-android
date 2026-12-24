package dev.kadr;

import static org.junit.Assert.*;

import android.media.AudioManager;
import android.os.SystemClock;
import android.view.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w800dp-h400dp-mdpi")
public class PlayerGesturesTest {
    private static final String FILM = "content://test/film.mkv";
    private final PlayerRig rig = new PlayerRig();
    private View surface;
    private PlayerGestures gestures;
    private long down;

    @Before
    public void play() {
        rig.play(FILM);
        rig.engine.length = 600_000;
        rig.engine.time = 100_000;
        rig.service.pause();
        rig.pass(300);
        surface = new View(rig.screen);
        surface.layout(0, 0, 1000, 500);
        gestures = new PlayerGestures(rig.screen, surface);
    }

    @After
    public void close() {
        rig.close();
    }

    private void touch(int action, float... points) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) down = now;
        int count = points.length / 2;
        var ids = new MotionEvent.PointerProperties[count];
        var places = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            ids[i] = new MotionEvent.PointerProperties();
            ids[i].id = i;
            places[i] = new MotionEvent.PointerCoords();
            places[i].x = points[2 * i];
            places[i].y = points[2 * i + 1];
            places[i].pressure = places[i].size = 1;
        }
        MotionEvent event =
                MotionEvent.obtain(
                        down, now, action, count, ids, places, 0, 0, 1, 1, 0, 0,
                        InputDevice.SOURCE_TOUCHSCREEN, 0);
        gestures.handle(surface, event);
        event.recycle();
    }

    private void swipe(float fromX, float fromY, float toX, float toY) {
        touch(MotionEvent.ACTION_DOWN, fromX, fromY);
        for (int i = 1; i <= 10; i++) {
            rig.pass(16);
            touch(
                    MotionEvent.ACTION_MOVE,
                    fromX + (toX - fromX) * i / 10,
                    fromY + (toY - fromY) * i / 10);
        }
    }

    private void tap(float x) {
        touch(MotionEvent.ACTION_DOWN, x, 250);
        rig.pass(20);
        touch(MotionEvent.ACTION_UP, x, 250);
        rig.pass(60);
    }

    @Test
    public void swipingSeeksWhenTheFingerLeaves() {
        swipe(400, 250, 600, 250);
        assertEquals(100_000, rig.engine.time);
        touch(MotionEvent.ACTION_UP, 600, 250);
        assertEquals(124_000, rig.engine.time, 1000);
    }

    @Test
    public void raisedFingerSeeksFinely() {
        swipe(400, 450, 420, 450);
        swipe(400, 450, 400, 450);
        touch(MotionEvent.ACTION_UP, 400, 450);
        rig.engine.time = 100_000;
        touch(MotionEvent.ACTION_DOWN, 400, 450);
        rig.pass(16);
        touch(MotionEvent.ACTION_MOVE, 440, 450);
        rig.pass(16);
        touch(MotionEvent.ACTION_MOVE, 440, 100);
        rig.pass(16);
        touch(MotionEvent.ACTION_MOVE, 640, 100);
        assertTrue(rig.shows("fine 10%"));
        touch(MotionEvent.ACTION_UP, 640, 100);
        assertEquals(100_000 + 4800 + 2400, rig.engine.time, 50);
    }

    @Test
    public void swipesFromTheEdgeAndSwitchedOffOnesDoNothing() {
        AudioManager audio = rig.app.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0);
        swipe(5, 250, 300, 250);
        touch(MotionEvent.ACTION_UP, 300, 250);
        swipe(800, 495, 800, 100);
        touch(MotionEvent.ACTION_UP, 800, 100);
        rig.app.settings.set(Gestures.SEEK, Gestures.OFF);
        swipe(400, 250, 600, 250);
        touch(MotionEvent.ACTION_UP, 600, 250);
        rig.app.settings.set(Gestures.VOLUME, Gestures.OFF);
        swipe(800, 400, 800, 100);
        touch(MotionEvent.ACTION_UP, 800, 100);
        assertEquals(100_000, rig.engine.time);
        assertEquals(3, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        rig.app.settings.set(Gestures.VOLUME, 100);
        swipe(800, 400, 800, 100);
        assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 3);
    }

    @Test
    public void furtherTapsAddUp() {
        tap(900);
        tap(900);
        assertEquals(110_000, rig.engine.time);
        tap(900);
        assertEquals(120_000, rig.engine.time);
        tap(900);
        tap(900);
        assertEquals(140_000, rig.engine.time);
        assertTrue(rig.shows("+40\u00a0s"));
        rig.pass(1500);
        assertFalse("taps must not reach the controls", rig.shows("+40\u00a0s"));
        rig.app.settings.set(Gestures.DOUBLE_TAP, false);
        tap(900);
        tap(900);
        assertEquals(140_000, rig.engine.time);
    }

    @Test
    public void holdingPlaysFasterUntilReleased() {
        rig.service.toggle();
        rig.pass(100);
        rig.service.preferences.chooseSpeed(1.25f);
        rig.app.settings.set(Gestures.HOLD, 3f);
        touch(MotionEvent.ACTION_DOWN, 500, 250);
        rig.pass(2000);
        assertEquals(3, rig.engine.speed(), 0);
        assertTrue(rig.shows("3×"));
        touch(MotionEvent.ACTION_UP, 500, 250);
        assertEquals(1.25f, rig.engine.speed(), 0);
        rig.app.settings.set(Gestures.HOLD, 0f);
        touch(MotionEvent.ACTION_DOWN, 500, 250);
        rig.pass(2000);
        assertEquals(1.25f, rig.engine.speed(), 0);
        touch(MotionEvent.ACTION_CANCEL, 500, 250);
    }

    private void pinch() {
        touch(MotionEvent.ACTION_DOWN, 400, 250);
        rig.pass(16);
        int second = 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        touch(MotionEvent.ACTION_POINTER_DOWN | second, 400, 250, 600, 250);
        for (int i = 1; i <= 20; i++) {
            rig.pass(16);
            touch(MotionEvent.ACTION_MOVE, 400 - 10 * i, 250, 600 + 10 * i, 250);
        }
        touch(MotionEvent.ACTION_POINTER_UP | second, 200, 250, 800, 250);
        touch(MotionEvent.ACTION_UP, 200, 250);
    }

    @Test
    public void pinchingEnlargesWithoutSeeking() {
        pinch();
        assertTrue(rig.engine.zoom().toString(), rig.engine.zoom().factor() > 1.5f);
        assertEquals(100_000, rig.engine.time);
        rig.engine.zoom(Zoom.NONE);
        rig.app.settings.set(Gestures.ZOOM, Gestures.OFF);
        pinch();
        assertEquals(Zoom.NONE, rig.engine.zoom());
    }

    @Test
    public void anotherLayerCanTakeOver() {
        int[] touches = new int[1];
        rig.screen.touches(
                (view, event) -> {
                    touches[0]++;
                    return true;
                });
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 500, 200, 0);
        // The controls are hidden, so that the touch reaches the video.
        rig.screen.tap();
        rig.screen.getWindow().getDecorView().dispatchTouchEvent(event);
        assertEquals(1, touches[0]);
    }
}
