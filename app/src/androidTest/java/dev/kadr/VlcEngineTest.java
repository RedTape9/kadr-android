package dev.kadr;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.Assert.*;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Runs the engine contract against the real LibVLC. */
@RunWith(AndroidJUnit4.class)
public class VlcEngineTest extends MediaEngineContract {
    private String media;

    @Before
    public void copyMedia() throws IOException {
        media = Fixtures.open("tracks.mkv").toString();
    }

    @Override
    protected MediaEngine create(MediaEngine.Listener listener) {
        return new VlcEngine(Fixtures.context(), listener);
    }

    @Override
    protected void release(MediaEngine engine) {
        ((VlcEngine) engine).release();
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
        File folder = new File(Fixtures.context().getCacheDir(), "recordings");
        folder.mkdirs();
        return folder.getPath();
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

    private VlcEngine play(MediaOptions options) {
        VlcEngine[] engine = new VlcEngine[1];
        run(
                () -> {
                    engine[0] = new VlcEngine(Fixtures.context(), events);
                    engine[0].load(media, 0, options);
                });
        return engine[0];
    }

    @Test
    public void describesTracks() {
        VlcEngine engine = play(MediaOptions.DEFAULT);
        try {
            await(
                    "knows the audio format",
                    () ->
                            engine.info().tracks().stream()
                                    .anyMatch(
                                            t ->
                                                    t.kind() == Track.Kind.AUDIO
                                                            && t.channels() == 1
                                                            && t.sampleRate() == 44100
                                                            && !t.codec().isEmpty()
                                                            && !t.language().isEmpty()));
        } finally {
            run(engine::release);
        }
    }

    @Test
    public void playsWithEveryDeinterlaceSetting() {
        for (var setting : MediaOptions.Deinterlace.values()) {
            VlcEngine engine = play(MediaOptions.DEFAULT.withDeinterlace(setting));
            try {
                await(setting.name(), () -> engine.playing() && engine.position() > 0);
            } finally {
                run(engine::release);
            }
        }
    }

    /** LibVLC refuses to start with an option it does not know. */
    @Test
    public void playsWithEveryCaptionOption() {
        VlcEngine[] engine = new VlcEngine[1];
        CaptionStyle style =
                new CaptionStyle("serif", 150, 0xffff00, 50, true, 10, 0xff, 0, 0, 60, 90);
        run(
                () -> {
                    engine[0] = new VlcEngine(Fixtures.context(), events);
                    engine[0].captions(style, "windows-1251");
                    engine[0].load(media, 0, MediaOptions.DEFAULT);
                });
        try {
            await("plays", () -> engine[0].playing() && engine[0].position() > 0);
        } finally {
            run(engine[0]::release);
        }
    }

    @Test
    public void sendsTheHeadersOfTheSource() throws Exception {
        List<String> request = Collections.synchronizedList(new ArrayList<>());
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread thread = new Thread(() -> answer(server, request));
            thread.start();
            media = "http://127.0.0.1:" + server.getLocalPort() + "/live.ts";
            VlcEngine engine =
                    play(
                            MediaOptions.DEFAULT
                                    .withUserAgent("KadrTest/1.0")
                                    .withReferer("https://a.example/"));
            try {
                await("asks the server", () -> request.contains(""));
            } finally {
                run(engine::release);
            }
        }
        assertTrue(request.toString(), request.contains("User-Agent: KadrTest/1.0"));
        assertTrue(request.toString(), request.contains("Referer: https://a.example/"));
    }

    private static void answer(ServerSocket server, List<String> request) {
        try (Socket client = server.accept()) {
            var in =
                    new BufferedReader(
                            new InputStreamReader(client.getInputStream(), ISO_8859_1));
            for (String line; (line = in.readLine()) != null; ) {
                request.add(line);
                if (line.isEmpty()) break;
            }
            client.getOutputStream()
                    .write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes(ISO_8859_1));
        } catch (IOException ignored) {
            // The test notices the missing request.
        }
    }
}
