package dev.kadr;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.*;

/** An encrypted copy plays, seeks and stays closed while the area is locked. */
@RunWith(AndroidJUnit4.class)
public class PrivatePlaybackTest {
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Kadr app = (Kadr) test.getTargetContext().getApplicationContext();
    private PrivateVideos.Entry entry;

    private void await(String what, java.util.function.BooleanSupplier condition) {
        long until = SystemClock.elapsedRealtime() + 30_000;
        AtomicBoolean met = new AtomicBoolean();
        while (!met.get()) {
            assertTrue(what, SystemClock.elapsedRealtime() < until);
            test.runOnMainSync(() -> met.set(condition.getAsBoolean()));
            SystemClock.sleep(100);
        }
    }

    @Before
    public void seal() throws Exception {
        String source = Fixtures.open("tracks.mkv").toString();
        await("list", () -> app.privacy.videos.ready());
        AtomicReference<Privacy.Result> result = new AtomicReference<>();
        test.runOnMainSync(
                () -> app.privacy.seal(source, "tracks.mkv", percent -> {}, result::set));
        await("sealed", () -> result.get() != null);
        assertEquals(Privacy.Result.DONE, result.get());
        entry = app.privacy.videos.all().get(app.privacy.videos.all().size() - 1);
    }

    @After
    public void remove() {
        AtomicBoolean gone = new AtomicBoolean();
        test.runOnMainSync(() -> app.privacy.drop(entry, gone::set));
        await("removed", gone::get);
    }

    @Test
    public void playsAndSeeksDecrypted() {
        MediaEngine.Listener silent =
                new MediaEngine.Listener() {
                    public void playing() {}

                    public void paused() {}

                    public void ended() {}

                    public void failed(Failure cause) {}
                };
        AtomicReference<VlcEngine> engine = new AtomicReference<>();
        String address = app.privacy.address(entry);
        test.runOnMainSync(
                () -> {
                    app.privacy.unlock();
                    engine.set(new VlcEngine(app, silent));
                    engine.get().load(address, 0, MediaOptions.DEFAULT);
                });
        try {
            await("plays", () -> engine.get().playing() && engine.get().position() > 0);
            await("can seek", () -> engine.get().seekable());
            test.runOnMainSync(() -> engine.get().seek(7000));
            await("jumps", () -> engine.get().position() >= 6000);
        } finally {
            test.runOnMainSync(
                    () -> {
                        engine.get().release();
                        app.privacy.lock();
                    });
        }
        assertThrows(
                java.io.FileNotFoundException.class,
                () -> app.getContentResolver().openFileDescriptor(Uri.parse(address), "r"));
    }
}
