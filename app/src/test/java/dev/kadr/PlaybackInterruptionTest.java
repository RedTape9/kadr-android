package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Notification;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.os.Looper;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

import java.time.Duration;
import java.util.List;

/** The service connects the rules in core with Android's audio, network and notifications. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlaybackInterruptionTest {
    private static final String LIVE = "rtsp://example.org/live";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private final ShadowAudioManager audio = shadowOf(app.getSystemService(AudioManager.class));
    private ServiceController<PlaybackService> controller;
    private PlaybackService service;
    private FakeVideoEngine engine;

    @Before
    public void play() {
        Startup.finish(app);
        app.engines = (context, listener) -> engine = new FakeVideoEngine(listener);
        app.library.add(LIVE, "News");
        controller = Robolectric.buildService(PlaybackService.class).create();
        service = controller.get();
        service.prepare();
        engine.length = 0;
        service.session.start(List.of(LIVE), LIVE);
        controller.startCommand(0, 1);
        pass(500);
        assertTrue(engine.playing());
    }

    @After
    public void stop() {
        controller.destroy();
        assertTrue(engine.released);
    }

    private void pass(long milliseconds) {
        engine.advance(milliseconds);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
        engine.advance(0);
    }

    private void focus(int change) {
        audio.getLastAudioFocusRequest().listener.onAudioFocusChange(change);
    }

    private String status() {
        CharSequence text =
                shadowOf(service)
                        .getLastForegroundNotification()
                        .extras
                        .getCharSequence(Notification.EXTRA_TEXT);
        return text == null ? "" : text.toString();
    }

    @Test
    public void keepsListeningDuringACallAndContinues() {
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        pass(500);
        assertFalse(engine.playing());
        assertNull("focus was given up", audio.getLastAbandonedAudioFocusRequest());
        focus(AudioManager.AUDIOFOCUS_GAIN);
        assertTrue(engine.playing());
    }

    @Test
    public void lowersVolumeForAnnouncements() {
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertTrue(engine.playing());
        assertTrue(engine.ducked);
        focus(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(engine.ducked);
    }

    @Test
    public void givesUpFocusAfterPermanentLossAndPause() {
        focus(AudioManager.AUDIOFOCUS_LOSS);
        assertFalse(engine.playing());
        assertNotNull(audio.getLastAbandonedAudioFocusRequest());
    }

    @Test
    public void refusedPlayIsExplained() {
        service.toggle();
        pass(500);
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED);
        service.toggle();
        assertFalse(engine.playing());
        assertEquals(app.getString(R.string.failure_audio_busy), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void notificationShowsReconnectingAndFailure() {
        assertEquals("", status());
        engine.fail(Failure.NETWORK);
        assertEquals(app.getString(R.string.reconnecting, 1, Reconnect.ATTEMPTS), status());
        pass(1500);
        pass(500);
        assertTrue(engine.playing());
        assertEquals("", status());
        service.session.reconnect(0, 1000);
        engine.fail(Failure.NETWORK);
        assertEquals(app.getString(R.string.failure_network), status());
    }

    @Test
    public void newNetworkReopensTheStream() {
        ConnectivityManager manager = app.getSystemService(ConnectivityManager.class);
        var callbacks = shadowOf(manager).getNetworkCallbacks();
        assertEquals(1, callbacks.size());
        for (var callback : callbacks) callback.onAvailable(ShadowNetwork.newInstance(7));
        pass(500);
        int loads = engine.loaded.size();
        for (var callback : callbacks) callback.onAvailable(ShadowNetwork.newInstance(8));
        pass(500);
        assertEquals(loads + 1, engine.loaded.size());
        assertTrue(service.session.active());
    }
}
