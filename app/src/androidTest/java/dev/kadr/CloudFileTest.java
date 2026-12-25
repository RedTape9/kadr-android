package dev.kadr;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.util.function.BooleanSupplier;

/** Videos that another app loads piece by piece, as described in docs/cloud.md. */
@RunWith(AndroidJUnit4.class)
public class CloudFileTest implements MediaEngine.Listener {
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private Failure failure;
    private VlcEngine engine;

    public void playing() {}

    public void paused() {}

    public void ended() {}

    public void failed(Failure cause) {
        failure = cause;
    }

    private void load(String name) {
        test.runOnMainSync(
                () -> {
                    engine = new VlcEngine(test.getTargetContext(), this);
                    engine.load(
                            Uri.withAppendedPath(CloudProvider.ROOT, name).toString(),
                            0,
                            MediaOptions.DEFAULT.withHardware(false));
                });
        await("plays", () -> engine.position() > 0);
    }

    private void await(String what, BooleanSupplier condition) {
        long until = SystemClock.elapsedRealtime() + 30_000;
        boolean[] met = new boolean[1];
        while (true) {
            test.runOnMainSync(() -> met[0] = condition.getAsBoolean());
            if (met[0]) return;
            assertNull(what, failure);
            assertTrue(what, SystemClock.elapsedRealtime() < until);
            SystemClock.sleep(50);
        }
    }

    @After
    public void release() {
        if (engine != null) test.runOnMainSync(engine::release);
    }

    @Test
    public void seekableFileIsStreamedAndSeeks() {
        load("seekable");
        await("can seek", () -> engine.seekable());
        test.runOnMainSync(() -> engine.seek(7000));
        await("jumps", () -> engine.position() >= 6000);
        test.runOnMainSync(() -> engine.seek(1000));
        await("jumps back", () -> engine.position() >= 0 && engine.position() < 5000);
        long served =
                test.getTargetContext()
                        .getContentResolver()
                        .call(CloudProvider.ROOT, "", null, null)
                        .getLong(CloudProvider.SERVED);
        assertTrue("Served " + served, served > 0 && served < CloudProvider.SIZE / 4);
    }

    /** Some apps can only send from beginning to end. Then the player must not offer to seek. */
    @Test
    public void pipePlaysWithoutSeeking() {
        load("pipe");
        test.runOnMainSync(
                () -> {
                    assertFalse(engine.seekable());
                    engine.seek(7000);
                });
        long before = position();
        await("goes on", () -> engine.position() > before + 500);
        assertTrue(position() < 6500);
    }

    private long position() {
        long[] now = new long[1];
        test.runOnMainSync(() -> now[0] = engine.position());
        return now[0];
    }
}
