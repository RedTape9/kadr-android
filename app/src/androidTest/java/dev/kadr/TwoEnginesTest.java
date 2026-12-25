package dev.kadr;

import static org.junit.Assert.*;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.function.BooleanSupplier;

/** Several pictures at once need engines that do not get in each other's way. */
@RunWith(AndroidJUnit4.class)
public class TwoEnginesTest {
    private static final MediaEngine.Listener SILENT =
            new MediaEngine.Listener() {
                public void playing() {}

                public void paused() {}

                public void ended() {}

                public void failed(Failure cause) {}
            };

    private static void run(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }

    private static void await(String expectation, BooleanSupplier condition) {
        long until = SystemClock.elapsedRealtime() + 30_000;
        boolean[] met = new boolean[1];
        while (!met[0]) {
            assertTrue(expectation, SystemClock.elapsedRealtime() < until);
            run(() -> met[0] = condition.getAsBoolean());
            SystemClock.sleep(50);
        }
    }

    @Test
    public void bothPlayAndOnlyOneIsHeard() throws Exception {
        String media = Fixtures.open("tracks.mkv").toString();
        MediaOptions options = MediaOptions.DEFAULT.withHardware(false);
        VlcEngine[] engines = new VlcEngine[2];
        run(
                () -> {
                    for (int i = 0; i < 2; i++) {
                        engines[i] = new VlcEngine(Fixtures.context(), SILENT);
                        engines[i].load(media, 0, options);
                        engines[i].volume(i == 0 ? 100 : 0);
                    }
                });
        try {
            await(
                    "Both play at the same time",
                    () ->
                            engines[0].playing()
                                    && engines[1].playing()
                                    && engines[0].position() > 0
                                    && engines[1].position() > 0);
            run(
                    () -> {
                        assertEquals(100, engines[0].volume());
                        assertEquals(0, engines[1].volume());
                        engines[0].close();
                    });
            long[] place = new long[1];
            run(() -> place[0] = engines[1].position());
            await(
                    "The other one goes on",
                    () -> engines[1].position() > place[0] || !engines[1].playing());
            run(() -> assertEquals("Closed", -1, engines[0].position()));
        } finally {
            run(
                    () -> {
                        for (VlcEngine each : engines) each.release();
                    });
        }
    }
}
