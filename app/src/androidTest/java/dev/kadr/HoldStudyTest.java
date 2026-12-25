package dev.kadr;

import android.app.Instrumentation;
import android.content.*;
import android.os.*;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.*;

/** Temporary: who holds closed players. */
@RunWith(AndroidJUnit4.class)
public class HoldStudyTest {
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Context context = test.getTargetContext();
    private final Map<String, List<WeakReference<Object>>> seen = new TreeMap<>();

    private void watch(String kind, Object value) {
        seen.computeIfAbsent(kind, k -> new ArrayList<>()).add(new WeakReference<>(value));
    }

    private void count(String when) {
        for (int i = 0; i < 4; i++) {
            Runtime.getRuntime().gc();
            System.runFinalization();
            SystemClock.sleep(300);
        }
        seen.forEach(
                (kind, all) ->
                        Log.i(
                                "KadrHold",
                                when + " " + kind + "="
                                        + all.stream().filter(r -> r.get() != null).count()
                                        + "/" + all.size()));
    }

    private void round() throws Exception {
        Kadr app = (Kadr) context.getApplicationContext();
        PlayerActivity player =
                (PlayerActivity)
                        test.startActivitySync(
                                new Intent(context, PlayerActivity.class)
                                        .setData(Fixtures.open("clip.mp4"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(4000);
        test.runOnMainSync(
                () -> {
                    watch("activity", player);
                    watch("service", player.service);
                    watch("proxy", player.service.engine);
                    player.finish();
                });
        for (int i = 0; i < 100 && app.player != null; i++) SystemClock.sleep(100);
        test.waitForIdleSync();
    }

    @Test
    public void study() throws Exception {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("hold") != null);
        Kadr app = (Kadr) context.getApplicationContext();
        VideoEngine.Factory factory = app.engines;
        test.runOnMainSync(
                () -> {
                    app.settings.set(Preferences.MINI_PLAYER, false);
                    app.engines =
                            (screen, listener) -> {
                                VideoEngine engine = factory.create(screen, listener);
                                watch("engine", engine);
                                return engine;
                            };
                });
        for (int i = 0; i < 6; i++) round();
        count("at_once");
        Debug.dumpHprofData(new File(context.getCacheDir(), "early.hprof").getPath());
        SystemClock.sleep(20_000);
        count("after_20s");
        // The script collects garbage in the system's process meanwhile.
        Log.i("KadrHold", "GC_SYSTEM");
        SystemClock.sleep(30_000);
        count("after_system_gc");
        Debug.dumpHprofData(new File(context.getCacheDir(), "hold.hprof").getPath());
        Log.i("KadrHold", "DUMPED");
        test.runOnMainSync(() -> app.engines = factory);
    }
}
