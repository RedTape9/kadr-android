package dev.kadr;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.opengl.*;
import android.os.*;
import android.util.Log;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.videolan.libvlc.*;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.*;
import java.util.*;

/** Temporary: compares where native memory grows. */
@RunWith(AndroidJUnit4.class)
public class LeakStudyTest {
    private static final int SAMPLE = 20_000;
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Context context = test.getTargetContext();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable poll;
    private PlayerActivity player;
    private VlcEngine engine;
    private MediaPlayer raw;

    private static String argument(String name) {
        return InstrumentationRegistry.getArguments().getString(name, "");
    }

    private static final MediaEngine.Listener SILENT =
            new MediaEngine.Listener() {
                public void playing() {}

                public void paused() {}

                public void ended() {
                    Log.i("KadrLeak", "ended");
                }

                public void failed(Failure cause) {
                    Log.i("KadrLeak", "failed " + cause);
                }
            };

    private byte[] sample(String name) throws IOException {
        try (InputStream in = test.getContext().getAssets().open(name)) {
            return Web.bytes(in, 100 << 20);
        }
    }

    private String relay() throws Exception {
        byte[] data = sample("clip.ts");
        Content content =
                (from, task) ->
                        new Content.Part(
                                new EndlessChannel(data, 10 * 90_000), 0, -1, "video/mp2t", "");
        return new Relay().publish(content, "live.ts");
    }

    /** Half an hour in one file. */
    private Uri longFile() throws Exception {
        Uri uri = Fixtures.open("clip.ts");
        byte[] data = sample("clip.ts");
        File file = new File(context.getCacheDir(), "fixtures/clip.ts");
        try (InputStream in = new EndlessChannel(data, 10 * 90_000);
                OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
            byte[] packet = new byte[188];
            for (int i = 0; i < data.length / 188 * 180; i++) {
                in.read(packet);
                out.write(packet);
            }
        }
        return uri;
    }

    private FrameLayout stage() {
        Activity activity =
                test.startActivitySync(
                        new Intent(context, LibraryActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        FrameLayout stage = new FrameLayout(activity);
        test.runOnMainSync(
                () -> activity.setContentView(stage, new FrameLayout.LayoutParams(-1, -1)));
        test.waitForIdleSync();
        return stage;
    }

    private void engine(String source, boolean picture, Look look) {
        FrameLayout stage = stage();
        test.runOnMainSync(
                () -> {
                    engine = new VlcEngine(context, SILENT);
                    engine.look(look);
                    if (picture) engine.attach(stage);
                    engine.load(source, 0, MediaOptions.DEFAULT.withHardware(false));
                });
    }

    /** What PlaybackService asks four times a second. */
    private void poll() {
        poll =
                () -> {
                    engine.playing();
                    engine.selected(Track.Kind.VIDEO);
                    engine.statistics();
                    engine.position();
                    engine.size();
                    main.postDelayed(poll, 250);
                };
        main.post(poll);
    }

    private void raw(String source, List<String> instance, boolean picture, String... options) {
        FrameLayout stage = stage();
        test.runOnMainSync(
                () -> {
                    LibVLC vlc = new LibVLC(context, new ArrayList<>(instance));
                    raw = new MediaPlayer(vlc);
                    if (picture) {
                        VLCVideoLayout layout = new VLCVideoLayout(stage.getContext());
                        stage.addView(layout, new FrameLayout.LayoutParams(-1, -1));
                        raw.attachViews(layout, null, false, false);
                    }
                    Media media = new Media(vlc, Uri.parse(source));
                    media.setHWDecoderEnabled(false, false);
                    for (String option : options) media.addOption(option);
                    raw.setMedia(media);
                    media.release();
                    raw.play();
                });
    }

    private String file(String name) throws Exception {
        Fixtures.open(name);
        return Uri.fromFile(new File(context.getCacheDir(), "fixtures/" + name)).toString();
    }

    @Test
    public void study() throws Exception {
        String variant = argument("variant");
        assumeTrue("Only on request", !variant.isEmpty());
        Fixtures.open("clip.ts");
        switch (variant) {
            case "app" -> player =
                    (PlayerActivity)
                            test.startActivitySync(
                                    new Intent(context, PlayerActivity.class)
                                            .setData(Uri.parse(relay()))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            case "engine" -> {
                engine(relay(), true, Look.PLAIN);
                poll();
            }
            case "quiet" -> engine(relay(), true, Look.PLAIN);
            case "file" -> engine(longFile().toString(), true, Look.PLAIN);
            case "texture" -> engine(relay(), true, new Look(0, true, 0, 0, 0, 0));
            case "novideo" -> {
                engine(relay(), true, Look.PLAIN);
                SystemClock.sleep(10_000);
                test.runOnMainSync(() -> engine.select(Track.Kind.VIDEO, Track.NONE));
            }
            case "raw" -> raw(relay(), List.of(), true);
            case "display" -> raw(relay(), List.of("--vout=android_display,none"), true);
            // Decodes, but nothing reaches Android's graphics.
            case "dummy" -> raw(relay(), List.of("--vout=dummy"), false);
            case "sound" -> raw(file("tracks.mkv"), List.of(), true, ":input-repeat=65535");
            case "soundonly" -> raw(
                    file("tracks.mkv"), List.of(), true, ":input-repeat=65535", ":no-video");
            default -> fail(variant);
        }
        long begin = SystemClock.elapsedRealtime();
        long end = begin + Integer.parseInt(argument("minutes")) * 60_000L;
        while (SystemClock.elapsedRealtime() < end) {
            SystemClock.sleep(SAMPLE);
            Debug.MemoryInfo info = new Debug.MemoryInfo();
            Debug.getMemoryInfo(info);
            Log.i(
                    "KadrLeak",
                    "S "
                            + variant
                            + " t=" + (SystemClock.elapsedRealtime() - begin) / 1000
                            + " alloc=" + (Debug.getNativeHeapAllocatedSize() >> 10)
                            + " heap=" + info.getMemoryStat("summary.native-heap")
                            + " graphics=" + info.getMemoryStat("summary.graphics")
                            + " other=" + info.getMemoryStat("summary.private-other")
                            + " java=" + info.getMemoryStat("summary.java-heap")
                            + " pss=" + info.getTotalPss()
                            + " threads=" + new File("/proc/self/task").list().length
                            + " fds=" + new File("/proc/self/fd").list().length);
        }
        test.runOnMainSync(
                () -> {
                    if (player != null) engine = null;
                    IMediaState.log(player, engine, raw);
                });
    }

    /** The graphics driver alone: no player, no LibVLC. */
    @Test
    public void driver() {
        assumeTrue("Only on request", !argument("variant").isEmpty());
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        assertTrue(EGL14.eglInitialize(display, new int[2], 0, new int[2], 1));
        EGLConfig[] configs = new EGLConfig[1];
        int[] wanted = {
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE
        };
        assertTrue(
                EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, new int[1], 0));
        EGLContext gl =
                EGL14.eglCreateContext(
                        display,
                        configs[0],
                        EGL14.EGL_NO_CONTEXT,
                        new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE},
                        0);
        EGLSurface surface =
                EGL14.eglCreatePbufferSurface(
                        display,
                        configs[0],
                        new int[] {EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE},
                        0);
        for (int round = 0; round < 4; round++) {
            long before = Debug.getNativeHeapAllocatedSize();
            for (int i = 0; i < 5000; i++) {
                assertTrue(EGL14.eglMakeCurrent(display, surface, surface, gl));
                assertTrue(
                        EGL14.eglMakeCurrent(
                                display,
                                EGL14.EGL_NO_SURFACE,
                                EGL14.EGL_NO_SURFACE,
                                EGL14.EGL_NO_CONTEXT));
            }
            Log.i(
                    "KadrLeak",
                    "DRIVER bytes per eglMakeCurrent: "
                            + (Debug.getNativeHeapAllocatedSize() - before) / 5000.0);
        }
        EGL14.eglMakeCurrent(display, surface, surface, gl);
        Log.i("KadrLeak", "DRIVER " + android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER)
                + " | " + EGL14.eglQueryString(display, EGL14.EGL_VENDOR)
                + " | extensions " + android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_EXTENSIONS).length());
        EGL14.eglMakeCurrent(
                display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
    }

    /** One look at the end, so that asking does not disturb the measurement. */
    private static final class IMediaState {
        static void log(PlayerActivity player, VlcEngine engine, MediaPlayer raw) {
            String state =
                    player != null
                            ? player.service.engine.position()
                                    + " " + player.service.engine.statistics()
                            : engine != null
                                    ? engine.position() + " " + engine.statistics()
                                    : raw.getTime()
                                            + " decoded " + raw.getMedia().getStats().decodedVideo
                                            + " shown " + raw.getMedia().getStats().displayedPictures
                                            + " audio " + raw.getMedia().getStats().decodedAudio;
            Log.i("KadrLeak", "END " + state);
        }
    }
}
