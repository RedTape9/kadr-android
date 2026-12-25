package dev.kadr;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.media.MediaDrm;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Runs the engine contract against ExoPlayer and opens protected samples; see docs/media3.md. */
@RunWith(AndroidJUnit4.class)
@UnstableApi
public class Media3EngineTest extends MediaEngineContract {
    private static final String TYPE = "inputstream.adaptive.license_type",
            KEY = "inputstream.adaptive.license_key";
    private static final String CLEAR_KEY =
            "a7e61c373e219033c21091fa607bf3b8:00112233445566778899aabbccddeeff";
    private String media;

    @Before
    public void copyMedia() throws IOException {
        media = Fixtures.open("tracks.mkv").toString();
    }

    @Override
    protected MediaEngine create(MediaEngine.Listener listener) {
        return new Media3Engine(Fixtures.context(), listener);
    }

    @Override
    protected void release(MediaEngine engine) {
        ((Media3Engine) engine).release();
    }

    @Override
    protected String media() {
        return media;
    }

    @Override
    protected String missing() {
        return Fixtures.missing().toString();
    }

    @Override
    protected String recordings() {
        return new File(Fixtures.context().getCacheDir(), "recordings").getPath();
    }

    @Override
    protected void run(Runnable action) {
        Throwable[] problem = new Throwable[1];
        InstrumentationRegistry.getInstrumentation()
                .runOnMainSync(
                        () -> {
                            try {
                                action.run();
                            } catch (Throwable thrown) {
                                problem[0] = thrown;
                            }
                        });
        if (problem[0] instanceof Error error) throw error;
        if (problem[0] instanceof RuntimeException exception) throw exception;
    }

    @Override
    protected void await(String expectation, BooleanSupplier condition) {
        long until = SystemClock.elapsedRealtime() + 30_000;
        boolean[] met = new boolean[1];
        while (true) {
            run(() -> met[0] = condition.getAsBoolean());
            if (met[0]) return;
            assertTrue(expectation, SystemClock.elapsedRealtime() < until);
            SystemClock.sleep(100);
        }
    }

    private void playProtected(String address, Protection protection) {
        Media3Engine[] engine = new Media3Engine[1];
        run(
                () -> {
                    engine[0] = new Media3Engine(Fixtures.context(), events);
                    engine[0].protect(protection, MimeTypes.APPLICATION_MPD);
                    engine[0].load(address, 0, MediaOptions.DEFAULT);
                });
        try {
            await(
                    "plays",
                    () -> events.failure != null || engine[0].position() > 1000);
            assertNull(engine[0].problem, events.failure);
        } finally {
            run(engine[0]::release);
        }
    }

    @Test
    public void clearKeyFromTheListOpensTheStream() throws Exception {
        assumeTrue(MediaDrm.isCryptoSchemeSupported(C.CLEARKEY_UUID));
        Fixtures.open("clearkey.mp4");
        String address = Fixtures.open("clearkey.mpd").toString();
        playProtected(address, Protection.of(Map.of(TYPE, "org.w3.clearkey", KEY, CLEAR_KEY)));
    }

    /** Google's public test stream; needs the internet and a device with Widevine. */
    @Test
    public void officialWidevineSamplePlays() {
        String wanted = InstrumentationRegistry.getArguments().getString("widevine");
        assumeTrue("Only on request", "true".equals(wanted));
        assumeTrue("Widevine", MediaDrm.isCryptoSchemeSupported(C.WIDEVINE_UUID));
        playProtected(
                "https://storage.googleapis.com/wvmedia/cenc/h264/tears/tears.mpd",
                Protection.of(
                        Map.of(
                                TYPE,
                                "com.widevine.alpha",
                                KEY,
                                "https://proxy.uat.widevine.com/proxy"
                                        + "?provider=widevine_test&video_id=2015_tears||R{SSM}|")));
        android.util.Log.i("KadrMeasure", "widevine_sample=1");
    }

    @Test
    public void readsWhatProvidersWrite() {
        Protection widevine =
                Protection.of(
                        Map.of(
                                TYPE,
                                "com.widevine.alpha",
                                KEY,
                                "https://l.example/x|X-A=1%202&User-Agent=B|R{SSM}|"));
        assertEquals("https://l.example/x", widevine.license());
        assertEquals(Map.of("X-A", "1 2", "User-Agent", "B"), widevine.headers());
        Protection clear = Protection.of(Map.of(TYPE, "clearkey", KEY, CLEAR_KEY));
        assertEquals(1, clear.keys().size());
        assertNull(Protection.of(Map.of()));
        assertNull(Protection.of(Map.of(TYPE, "com.microsoft.playready", KEY, "https://l.example")));
        assertNull(Protection.of(Map.of(TYPE, "clearkey", KEY, "zz:1")));
        assertNull(Protection.of(Map.of(TYPE, "com.widevine.alpha", KEY, "file:///x")));
    }
}
