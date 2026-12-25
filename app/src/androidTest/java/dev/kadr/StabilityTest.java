package dev.kadr;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.app.Instrumentation;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;

import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Leaks and measurements. A few rounds run with all device tests; scripts/measure.sh asks for more
 * and collects what is logged as KadrMeasure. Targets are explained in docs/qualitaet.md.
 */
@RunWith(AndroidJUnit4.class)
public class StabilityTest {
    private static final int GROWTH_KB = 40 << 10, SOAK_GROWTH_KB = 60 << 10;
    /** Much less noisy than the whole, so that even a slow leak stands out. */
    private static final int SOAK_NATIVE_GROWTH_KB = 8 << 10;
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Context context = test.getTargetContext();
    private final Kadr app = (Kadr) context.getApplicationContext();
    private final VideoEngine.Factory factory = app.engines;
    private final List<WeakReference<Object>> engines = new ArrayList<>();
    private final Relay relay = new Relay();

    private static int argument(String name, int fallback) {
        String value = InstrumentationRegistry.getArguments().getString(name);
        return value == null ? fallback : Integer.parseInt(value);
    }

    private static void report(String name, long value) {
        Log.i("KadrMeasure", name + "=" + value);
    }

    @Before
    public void watchEngines() {
        // Otherwise the small player keeps the service alive.
        test.runOnMainSync(
                () -> {
                    app.settings.set(Preferences.MINI_PLAYER, false);
                    app.engines =
                            (screen, listener) -> {
                                VideoEngine engine = factory.create(screen, listener);
                                engines.add(new WeakReference<>(engine));
                                return engine;
                            };
                });
    }

    @After
    public void restore() {
        test.runOnMainSync(
                () -> {
                    app.settings.reset(Preferences.MINI_PLAYER);
                    app.engines = factory;
                });
    }

    private void await(String expectation, long milliseconds, BooleanSupplier condition) {
        long until = SystemClock.elapsedRealtime() + milliseconds;
        boolean[] met = new boolean[1];
        while (true) {
            test.runOnMainSync(() -> met[0] = condition.getAsBoolean());
            if (met[0]) return;
            assertTrue(expectation, SystemClock.elapsedRealtime() < until);
            SystemClock.sleep(20);
        }
    }

    private PlayerActivity open(Uri uri) {
        return (PlayerActivity)
                test.startActivitySync(
                        new Intent(context, PlayerActivity.class)
                                .setData(uri)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static int decoded(PlayerActivity player) {
        if (!player.ready()) return 0;
        return player.service.engine.statistics().map(Statistics::decodedVideo).orElse(0);
    }

    private void playOnce(Uri uri) {
        PlayerActivity player = open(uri);
        await("plays", 30_000, () -> decoded(player) > 0);
        test.runOnMainSync(player::finish);
        await("service ends", 15_000, () -> app.player == null);
        test.waitForIdleSync();
    }

    private static void collect() {
        for (int i = 0; i < 3; i++) {
            Runtime.getRuntime().gc();
            System.runFinalization();
            SystemClock.sleep(200);
        }
    }

    /** Memory of the whole app in kilobytes, native parts included. */
    private static int memory() {
        collect();
        Debug.MemoryInfo info = new Debug.MemoryInfo();
        Debug.getMemoryInfo(info);
        return info.getTotalPss();
    }

    /** What native code has asked for and not given back, in kilobytes. */
    private static int allocated() {
        return (int) (Debug.getNativeHeapAllocatedSize() >> 10);
    }

    /** Where the memory is, for finding a leak. */
    private static void detail(String when) {
        Debug.MemoryInfo info = new Debug.MemoryInfo();
        Debug.getMemoryInfo(info);
        info.getMemoryStats()
                .forEach(
                        (name, value) -> {
                            if (name.startsWith("summary."))
                                report(
                                        "soak_" + when + "_" + name.substring(8).replace('-', '_'),
                                        Long.parseLong(value));
                        });
    }

    private long enginesLeft() {
        return engines.stream().filter(engine -> engine.get() != null).count();
    }

    @Test
    public void closedPlayersLeaveNothingBehind() throws Exception {
        int rounds = argument("rounds", 4);
        Uri uri = Fixtures.open("clip.mp4");
        int warm = Math.min(5, rounds / 2);
        for (int i = 0; i < warm; i++) playOnce(uri);
        int before = memory();
        for (int i = warm; i < rounds; i++) playOnce(uri);
        int after = memory();
        assertEquals(rounds, engines.size());
        long until = SystemClock.elapsedRealtime() + 10_000;
        while (enginesLeft() > 1 && SystemClock.elapsedRealtime() < until) collect();
        report("engines_left", enginesLeft());
        report("memory_after_warmup_kb", before);
        report("memory_after_rounds_kb", after);
        // The system may hold on to the last service for a while.
        assertTrue("Engines left: " + enginesLeft(), enginesLeft() <= 1);
        if (rounds >= 20)
            assertTrue("Grew by " + (after - before) + " kB", after - before < GROWTH_KB);
    }

    @Test
    public void switchingIsMeasured() throws Exception {
        int rounds = argument("rounds", 0);
        assumeTrue("Only for measurements", rounds > 0);
        String[] media = {
            relay.publish(new Whole(sample("tracks.mkv")), "a.mkv"),
            relay.publish(new Whole(sample("tracks.mkv")), "b.mkv")
        };
        Fixtures.open("clip.ts");
        VideoEngine[] engine = new VideoEngine[1];
        test.runOnMainSync(() -> engine[0] = new VlcEngine(context, new Silent()));
        List<Long> times = new ArrayList<>();
        try {
            for (int i = 0; i < rounds; i++) {
                String next = media[i % 2];
                long start = SystemClock.elapsedRealtime();
                test.runOnMainSync(
                        () ->
                                engine[0].load(
                                        next, 0, MediaOptions.DEFAULT.withHardware(false)));
                await("switches", 30_000, () -> engine[0].position() > 0);
                times.add(SystemClock.elapsedRealtime() - start);
            }
        } finally {
            test.runOnMainSync(engine[0]::release);
        }
        Collections.sort(times);
        report("switch_median_ms", times.get(times.size() / 2));
        report("switch_slowest_ms", times.get(times.size() - 1));
    }

    /** Hours of a stream without an end, as a channel is. */
    @Test
    public void longPlaybackNeedsNoMoreMemory() throws Exception {
        int minutes = argument("soakMinutes", 0);
        assumeTrue("Only on request", minutes > 0);
        long lost = GraphicsDriver.lostPerCall();
        report("driver_lost_per_call_bytes", lost);
        Fixtures.open("clip.ts");
        String endless = relay.publish(new Channel(sample("clip.ts")), "live.ts");
        long begin = SystemClock.elapsedRealtime(), end = begin + minutes * 60_000L;
        PlayerActivity player = open(Uri.parse(endless));
        try {
            await("plays", 30_000, () -> decoded(player) > 0);
            SystemClock.sleep(Math.max(60_000, Math.min(600_000, minutes * 6_000L)));
            int before = memory(), after = before;
            int nativeBefore = allocated(), nativeAfter = nativeBefore;
            detail("begin");
            int looks = 100;
            while (SystemClock.elapsedRealtime() < end) {
                long[] position = new long[1];
                test.runOnMainSync(() -> position[0] = player.service.engine.position());
                await(
                        "still plays",
                        60_000,
                        () -> player.service.engine.position() != position[0]);
                SystemClock.sleep(30_000);
                after = memory();
                nativeAfter = allocated();
                report("soak_memory_kb", after);
                if (looks++ % 10 == 0) report("soak_look_" + looks + "_kb", after);
            }
            detail("end");
            report("soak_growth_kb", after - before);
            int growth = after - before, nativeGrowth = nativeAfter - nativeBefore;
            report("soak_native_growth_kb", nativeGrowth);
            String result =
                    String.format(
                            Locale.ROOT,
                            "Grew by %d kB, native by %d kB; the graphics driver alone loses %d"
                                    + " bytes per eglMakeCurrent",
                            growth,
                            nativeGrowth,
                            lost);
            assertTrue(result, growth < SOAK_GROWTH_KB);
            assertTrue(result, nativeGrowth < SOAK_NATIVE_GROWTH_KB);
        } finally {
            test.runOnMainSync(player::finish);
        }
    }

    private byte[] sample(String name) throws IOException {
        try (InputStream in = test.getContext().getAssets().open(name)) {
            return Web.bytes(in, 100 << 20);
        }
    }

    private record Whole(byte[] data) implements Content {
        public Part open(long from, Task task) {
            int start = (int) Math.min(from, data.length);
            return new Part(
                    new ByteArrayInputStream(data, start, data.length - start),
                    start,
                    data.length,
                    "",
                    "");
        }
    }

    /** The sample lasts ten seconds. */
    private record Channel(byte[] data) implements Content {
        public Part open(long from, Task task) {
            return new Part(new EndlessChannel(data, 10 * 90_000), 0, -1, "video/mp2t", "");
        }
    }

    private static final class Silent implements MediaEngine.Listener {
        public void playing() {}

        public void paused() {}

        public void ended() {}

        public void failed(Failure cause) {}
    }
}
