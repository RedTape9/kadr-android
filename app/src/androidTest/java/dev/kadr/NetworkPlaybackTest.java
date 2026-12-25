package dev.kadr;

import static org.junit.Assert.*;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

/** What only the real LibVLC can show about servers and other devices. */
@RunWith(AndroidJUnit4.class)
public class NetworkPlaybackTest implements MediaEngine.Listener {
    private static final String SUBTITLES = "1\n00:00:00,100 --> 00:01:00,000\nHello\n";
    private final Relay relay = new Relay();
    private VlcEngine engine;
    private Failure failure;

    @Before
    public void open() {
        run(() -> engine = new VlcEngine(Fixtures.context(), this));
    }

    @After
    public void release() {
        run(engine::release);
    }

    public void playing() {}

    public void paused() {}

    public void ended() {}

    public void failed(Failure cause) {
        failure = cause;
    }

    private static void run(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }

    private static void await(String expectation, BooleanSupplier condition) {
        long until = SystemClock.elapsedRealtime() + 30_000;
        boolean[] met = new boolean[1];
        while (!met[0]) {
            assertTrue(expectation, SystemClock.elapsedRealtime() < until);
            run(() -> met[0] = condition.getAsBoolean());
            SystemClock.sleep(100);
        }
    }

    private static Content content(byte[] bytes) {
        return (from, task) -> {
            int start = (int) Math.min(from, bytes.length);
            InputStream in = new ByteArrayInputStream(bytes, start, bytes.length - start);
            return new Content.Part(in, start, bytes.length, "", "");
        };
    }

    @Test
    public void playsRelayedVideoWithItsSubtitles() throws Exception {
        byte[] video;
        try (InputStream in =
                InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("clip.mkv")) {
            video = Web.bytes(in, 100 << 20);
        }
        String film = relay.publish(content(video), "clip.mkv");
        String text =
                relay.publish(content(SUBTITLES.getBytes(StandardCharsets.UTF_8)), "clip.srt");
        run(
                () -> {
                    engine.access(new Access(Login.NONE, List.of(text)));
                    engine.load(film, 0, MediaOptions.DEFAULT);
                });
        await("plays", () -> engine.position() > 0);
        assertNull(failure);
        await("finds the subtitles", () -> engine.selected(Track.Kind.SUBTITLE) != Track.NONE);
    }

    @Test
    public void silentShareHasAReason() {
        VlcShares shares = new VlcShares(Fixtures.context());
        SourceException thrown =
                assertThrows(
                        SourceException.class,
                        () -> shares.list("smb://127.0.0.1/x/", new Login("a", "b"), new Task()));
        assertNotNull(thrown.reason());
    }

    @Test
    public void looksForOtherDevicesAndStops() {
        for (int i = 0; i < 2; i++) {
            run(() -> engine.findRenderers(true));
            SystemClock.sleep(1000);
            run(() -> assertNull(engine.renderer()));
            run(() -> engine.findRenderers(false));
        }
    }
}
