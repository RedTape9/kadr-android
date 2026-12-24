package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.time.Duration;
import java.util.*;

/** Settings and remembered choices reach the player. */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = 34,
        qualifiers = "en",
        instrumentedPackages = "org.videolan.libvlc",
        shadows = {FakeVlc.Core.class, FakeVlc.Player.class})
public class PlayerSettingsTest {
    private static final String A = "https://a.example/a.mkv", B = "https://a.example/b.mkv";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private ServiceController<PlaybackService> service;
    private ActivityController<PlayerActivity> player;

    @Before
    public void prepare() {
        Startup.finish(app);
        app.library.add(A, "A");
        app.library.add(B, "B");
        app.library.progress(A, 20000, 60000);
    }

    private PlaybackService play(String uri) {
        service = Robolectric.buildService(PlaybackService.class).create();
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.get().onBind(new Intent()));
        app.queue = List.of(A, B);
        player =
                Robolectric.buildActivity(
                                PlayerActivity.class,
                                new Intent(app, PlayerActivity.class).setData(Uri.parse(uri)))
                        .setup();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
        assertEquals(uri, service.get().session.current());
        return service.get();
    }

    private void close() {
        player.pause().stop().destroy();
        service.destroy();
    }

    private View view(String label) {
        ArrayList<View> views = new ArrayList<>();
        player.get()
                .getWindow()
                .getDecorView()
                .findViewsWithText(
                        views,
                        label,
                        View.FIND_VIEWS_WITH_TEXT | View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertFalse(label, views.isEmpty());
        return views.get(0);
    }

    @Test
    public void skipLengthAppliesToButtonsKeysAndGestures() {
        app.settings.set(Preferences.SKIP, 25);
        play(A);
        View forward = view("Skip forward 25 seconds");
        assertEquals("+25", ((TextView) forward).getText().toString());
        forward.performClick();
        view("+25\u00a0s");
        player.get().onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, new KeyEvent(0, 0));
        view("−25\u00a0s");

        app.settings.set(Preferences.SKIP, 5);
        player.pause().resume();
        assertEquals("−5", ((TextView) view("Skip back 5 seconds")).getText().toString());
        View surface = new View(player.get());
        surface.layout(0, 0, 1000, 500);
        PlayerGestures gestures = new PlayerGestures(player.get(), surface);
        MotionEvent right = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 900, 100, 0);
        gestures.handle(surface, right);
        gestures.onDoubleTap(right);
        view("+5\u00a0s");
        close();
    }

    @Test
    public void defaultsReachTheEngine() {
        app.settings.set(Preferences.SPEED, 1.5f);
        app.settings.set(Preferences.HARDWARE, false);
        app.settings.set(Preferences.BACKGROUND, true);
        PlaybackService playing = play(A);
        assertEquals(1.5f, playing.engine.speed, 0);
        assertFalse(playing.engine.hardware);
        assertTrue(playing.background());
        close();
    }

    @Test
    public void speedFromTheMenuIsRememberedForThisVideoOnly() {
        play(A);
        view("Speed").performClick();
        ShadowAlertDialog.getLatestAlertDialog()
                .getListView()
                .performItemClick(null, Preferences.SPEED.options().indexOf(2f), 0);
        assertEquals(2f, service.get().engine.speed, 0);
        close();
        assertEquals(1f, play(B).engine.speed, 0);
        close();
        assertEquals(2f, play(A).engine.speed, 0);
        close();
    }

    @Test
    public void recreatedPlayerKeepsTheCurrentVideo() {
        PlaybackService playing = play(A);
        playing.step(1);
        assertEquals(B, playing.session.current());
        player.recreate();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
        assertEquals(B, playing.session.current());
        close();
    }
}
