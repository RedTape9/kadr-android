package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.View;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.time.Duration;
import java.util.*;

public class CastTest extends Layouts {
    private static final String FILM = "https://a.example/a.mkv";
    private static final Renderer TV = new Renderer("Wohnzimmer", "chromecast");
    private Kadr app;
    private FakeVideoEngine engine;
    private ServiceController<PlaybackService> service;
    private ActivityController<PlayerActivity> player;

    public CastTest(String language) {
        super(language);
    }

    @Before
    public void play() {
        app = (Kadr) RuntimeEnvironment.getApplication();
        app.engines = (context, listener) -> engine = new FakeVideoEngine(listener);
        app.library.add(FILM, "A");
        service = Robolectric.buildService(PlaybackService.class).create();
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.get().onBind(new Intent()));
        app.queue = List.of(FILM);
        player =
                Robolectric.buildActivity(
                                PlayerActivity.class,
                                new Intent(app, PlayerActivity.class).setData(Uri.parse(FILM)))
                        .setup();
        pass(1000);
    }

    @After
    public void close() {
        player.destroy();
        service.destroy();
    }

    private void pass(long milliseconds) {
        engine.advance(milliseconds);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
        engine.advance(0);
    }

    private View button() {
        return find(player.get().getWindow().getDecorView(), CastButton.class);
    }

    private AlertDialog choose() {
        button().performClick();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    @Test
    public void handsPlaybackOverAndTakesItBack() throws Exception {
        assertTrue(engine.searching);
        assertEquals("Nothing to offer", View.GONE, button().getVisibility());
        engine.renderers.add(TV);
        pass(20_000);
        assertEquals(View.VISIBLE, button().getVisibility());
        AlertDialog dialog = choose();
        layout(dialog, "dialog-cast");
        dialog.getListView().performItemClick(null, 1, 1);
        pass(400);
        assertEquals(TV, engine.renderer());
        assertEquals(List.of(FILM, FILM), engine.loaded);
        assertTrue("Goes on at its position", engine.offsets.get(1) >= 20_000);
        assertTrue(service.get().continues());
        player.pause().stop();
        assertFalse(engine.searching);
        assertTrue("The phone is not needed for watching", service.get().session.active());
        player.start().resume();
        pass(400);
        choose().getListView().performItemClick(null, 0, 0);
        pass(400);
        assertNull(engine.renderer());
        assertEquals(3, engine.loaded.size());
        assertFalse(service.get().continues());
    }
}
