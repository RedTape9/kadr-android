package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.*;
import android.widget.SeekBar;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import org.junit.*;
import org.robolectric.shadows.*;

import java.io.*;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import java.util.function.BooleanSupplier;

public class TvEngineTest extends Layouts {
    private static final String FILM = "Filme/Film.mkv";
    private final PlayerRig rig = new PlayerRig();
    private FakeTelevision tv;
    private FakeDocuments documents;
    private byte[] content;

    public TvEngineTest(String language) {
        super(language);
    }

    private static final class Finder extends TvFinder {
        private final String address;
        private boolean searching;

        Finder(Context context, String address) {
            super(context);
            this.address = address;
        }

        @Override
        void start() {
            searching = true;
            try {
                add(Television.connect(new Web(2000, 2000), address, new Task()));
            } catch (SourceException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        void stop() {
            searching = false;
        }
    }

    private Finder finder;

    @Before
    public void play() throws Exception {
        tv = new FakeTelevision();
        rig.app.televisions = context -> finder = new Finder(context, tv.address);
        documents = FakeDocuments.install(FILM);
        File file = new File(rig.app.getCacheDir(), "film.mkv");
        try (InputStream in = FakeEngine.class.getResourceAsStream("/text.mkv")) {
            content = in.readAllBytes();
        }
        Files.write(file.toPath(), content);
        documents.contents.put(FILM, file);
        rig.app.library.add(FakeDocuments.uri(FILM), "Film & <Co>");
        rig.play(FakeDocuments.uri(FILM));
        rig.pass(20_000);
    }

    @After
    public void close() {
        rig.close();
        tv.close();
    }

    /** Both clocks go on: that of the app and the real one of the network. */
    private void until(BooleanSupplier done) {
        long end = System.nanoTime() + 60_000_000_000L;
        while (!done.getAsBoolean()) {
            assertTrue("Too slow " + tv.actions + tv.state, System.nanoTime() < end);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
            java.util.concurrent.locks.LockSupport.parkNanos(3_000_000);
        }
    }

    private void choose(String picture) throws Exception {
        find(rig.screen.getWindow().getDecorView(), CastButton.class).performClick();
        layout(rig.screen, 320, 568, picture);
    }

    private void handOver() {
        find(rig.screen.getWindow().getDecorView(), CastButton.class).performClick();
        PanelRows.pick(rig.screen, 1);
        until(() -> rig.service.engine.playing());
    }

    @Test
    public void televisionTakesOverAndGivesBack() throws Exception {
        choose("panel-cast-dlna");
        rig.screen.panel.close();
        handOver();
        assertArrayEquals(content, tv.fetched);
        assertTrue(tv.metadata, tv.metadata.contains("Film &amp; &lt;Co&gt;"));
        assertFalse("Its own address stays here", tv.uri.contains("content"));
        assertEquals("The engine lets go of the file", 1, rig.engine.unloaded);
        assertEquals("One video, once", 1, rig.engine.loaded.size());
        until(() -> tv.position >= 20);
        assertTrue(rig.service.engine.position() >= 20_000);
        assertEquals(7_200_000, rig.service.engine.duration());
        choose("panel-cast-dlna-volume");
        rig.screen.panel.close();

        rig.service.toggle();
        until(() -> tv.state.equals("PAUSED_PLAYBACK") && !rig.service.engine.playing());
        rig.service.toggle();
        until(() -> rig.service.engine.playing());
        rig.service.session.seek(3_600_000);
        until(() -> tv.position == 3600);
        assertTrue(rig.service.engine.position() >= 3_600_000);

        choose("panel-cast-dlna-back");
        PanelRows.pick(rig.screen, 0);
        until(() -> tv.state.equals("STOPPED"));
        assertEquals(2, rig.engine.loaded.size());
        assertTrue("Goes on here", rig.engine.offsets.get(1) >= 3_600_000);
    }

    @Test
    public void volumeIsThatOfTheTelevision() throws Exception {
        oneLanguageIsEnough();
        handOver();
        until(() -> rig.service.engine.remoteVolume() == 30);
        rig.screen.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP));
        until(() -> tv.volume == 35);
        choose("panel-cast-dlna-changed");
        SeekBar bar = (SeekBar) find(rig.screen.panel, SeekBar.class);
        assertEquals(35, bar.getProgress());
    }

    @Test
    public void whatIsNotPossibleThereIsSaid() {
        handOver();
        Renderer device = rig.service.engine.renderer();
        assertEquals(new Renderer("TV <Wohnzimmer>", TvFinder.TYPE), device);
        rig.screen.reveal();
        for (int[] each :
                new int[][] {
                    {R.string.subtitles, R.string.cast_no_subtitles},
                    {R.string.speed, R.string.cast_unavailable},
                    {R.string.scale, R.string.cast_unavailable}
                }) {
            click(rig.screen, each[0]);
            assertEquals(rig.text(each[1], device.name()), ShadowToast.getTextOfLatestToast());
        }
        assertFalse("No menu", rig.screen.panel.open());
    }

    @Test
    public void unknownFormatsAreRefused() {
        tv.sink = "http-get:*:video/mp4:*";
        find(rig.screen.getWindow().getDecorView(), CastButton.class).performClick();
        PanelRows.pick(rig.screen, 1);
        until(() -> rig.service.session.failure() != null);
        assertEquals(Failure.REMOTE_FORMAT, rig.service.session.failure());
        assertEquals("Never sent", List.of(), tv.actions);
        rig.pass(400);
        assertTrue(rig.shows(rig.text(R.string.failure_remote_format)));
    }

    @Test
    public void endAndSilenceAreNoticed() {
        oneLanguageIsEnough();
        handOver();
        tv.silent = true;
        until(() -> rig.service.session.failure() != null);
        assertEquals(Failure.REMOTE_LOST, rig.service.session.failure());
        tv.silent = false;
        rig.service.toggle();
        until(() -> rig.service.engine.playing());
        tv.position = 7199;
        until(() -> rig.service.engine.position() > 7_198_000);
        tv.state = "STOPPED";
        until(() -> rig.service.session.ended());
        assertNull(rig.service.session.failure());
    }

    @Test
    public void searchEndsWithTheScreen() {
        oneLanguageIsEnough();
        assertTrue(finder.searching);
        rig.player.pause().stop();
        assertFalse(finder.searching);
        rig.player.start().resume();
    }

    @Test
    public void streamsThatCannotBeSentAreRefused() {
        oneLanguageIsEnough();
        for (String address : List.of("rtsp://h/a", "udp://@239.1.1.1:1234", "smb://nas/a.mkv"))
            assertThrows(
                    SourceException.class,
                    () -> TvContent.of(rig.app, address, MediaOptions.DEFAULT, new Task()));
        assertThrows(
                SourceException.class,
                () ->
                        TvContent.of(
                                rig.app,
                                "http://h/a.mkv",
                                MediaOptions.DEFAULT.withProxy("p:1"),
                                new Task()));
    }
}
