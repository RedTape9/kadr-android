package dev.kadr;

import static dev.kadr.MediaEngine.Capability.*;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import org.junit.*;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** What the app relies on; every engine has a test class that extends this one. */
public abstract class MediaEngineContract {
    protected final Events events = new Events();
    private MediaEngine engine;

    protected abstract MediaEngine create(MediaEngine.Listener listener);

    protected abstract void release(MediaEngine engine);

    /** At least ten seconds with two audio tracks, a subtitle track and two chapters. */
    protected abstract String media();

    protected abstract String missing();

    protected abstract String recordings();

    /** Runs on the thread the engine belongs to. */
    protected abstract void run(Runnable action);

    /** Lets the engine work until the condition holds, or fails the test. */
    protected abstract void await(String expectation, BooleanSupplier condition);

    protected static final class Events implements MediaEngine.Listener {
        int playing, paused, ended;
        Failure failure;
        String recording;
        boolean started;

        @Override
        public void playing() {
            playing++;
        }

        @Override
        public void paused() {
            paused++;
        }

        @Override
        public void ended() {
            ended++;
        }

        @Override
        public void failed(Failure cause) {
            failure = cause;
        }

        @Override
        public void recording(String file) {
            if (file == null) started = true;
            else recording = file;
        }
    }

    @Before
    public final void createEngine() {
        run(() -> engine = create(events));
    }

    @After
    public final void releaseEngine() {
        run(() -> release(engine));
    }

    private <T> T get(Supplier<T> value) {
        List<T> result = new ArrayList<>();
        run(() -> result.add(value.get()));
        return result.get(0);
    }

    private void needs(MediaEngine.Capability capability) {
        assumeTrue(capability.name(), get(engine::capabilities).contains(capability));
    }

    private void load() {
        run(() -> engine.load(media(), 0, MediaOptions.DEFAULT));
        await("plays", () -> events.playing > 0 && engine.playing());
    }

    private void loadWithTracks() {
        load();
        await("has tracks", () -> engine.tracks(Track.Kind.SUBTITLE).size() == 1);
        await("has two audio tracks", () -> engine.tracks(Track.Kind.AUDIO).size() == 2);
    }

    @Test
    public void isEmptyBeforeLoading() {
        run(
                () -> {
                    assertFalse(engine.playing());
                    assertEquals(-1, engine.position());
                    assertEquals(0, engine.duration());
                    assertFalse(engine.seekable());
                    assertEquals(List.of(), engine.chapters());
                    assertEquals(-1, engine.chapter());
                    assertEquals(Optional.empty(), engine.statistics());
                    assertEquals(List.of(), engine.info().tracks());
                    assertEquals(PictureSize.UNKNOWN, engine.size());
                    assertEquals(0, engine.buffered());
                    assertFalse(engine.startRecording(recordings()));
                    assertFalse(engine.recording());
                    for (Track.Kind kind : Track.Kind.values()) {
                        assertEquals(List.of(), engine.tracks(kind));
                        assertEquals(Track.NONE, engine.selected(kind));
                    }
                });
    }

    @Test
    public void playsLoadedMediaByItself() {
        run(
                () -> {
                    engine.load(media(), 0, MediaOptions.DEFAULT);
                    assertEquals("unknown while opening", -1, engine.position());
                });
        await("plays", () -> events.playing > 0 && engine.playing());
        await("moves on", () -> engine.position() > 0);
        await("knows its length", () -> engine.duration() >= 10_000);
    }

    @Test
    public void knowsTheSizeOfThePicture() {
        load();
        await("knows the size", () -> engine.size().known());
    }

    @Test
    public void startsAtTheOffset() {
        run(() -> engine.load(media(), 6000, MediaOptions.DEFAULT));
        await("starts late", () -> engine.position() >= 5000);
    }

    @Test
    public void pausesAndContinues() {
        load();
        run(engine::pause);
        await("pauses", () -> events.paused > 0 && !engine.playing());
        run(engine::play);
        await("continues", () -> events.playing > 1 && engine.playing());
    }

    @Test
    public void seeks() {
        load();
        await("can seek", engine::seekable);
        run(() -> engine.seek(7000));
        await("jumps", () -> engine.position() >= 6000);
    }

    @Test
    public void reportsTheEndOnce() {
        run(() -> engine.load(media(), 8000, MediaOptions.DEFAULT));
        await("ends", () -> events.ended > 0);
        run(() -> assertFalse(engine.playing()));
        assertEquals(1, events.ended);
        assertNull(events.failure);
    }

    @Test
    public void closesFailedMedia() {
        run(() -> engine.load(missing(), 0, MediaOptions.DEFAULT));
        await("fails", () -> events.failure != null);
        run(
                () -> {
                    assertFalse(engine.playing());
                    assertEquals(-1, engine.position());
                });
        load();
    }

    @Test
    public void settingsOutliveTheMedia() {
        Equalizer loud = Equalizer.flat().withBand(2, 5).withPreamp(3);
        run(
                () -> {
                    engine.speed(1.5f);
                    engine.volume(150);
                    engine.equalizer(loud);
                    engine.sound(new Sound(true, -40));
                    engine.aspect(Aspect.CROP);
                    engine.zoom(new Zoom(2, .1f, 0));
                    engine.look(new Look(90, true, 10, 0, -20, 0));
                    engine.ratio(1.5f);
                });
        load();
        run(
                () -> {
                    assertEquals(1.5f, engine.speed(), 0);
                    assertEquals(150, engine.volume());
                    assertEquals(loud, engine.equalizer());
                    assertEquals(new Sound(true, -40), engine.sound());
                    assertEquals(Aspect.CROP, engine.aspect());
                    assertEquals(new Zoom(2, .1f, 0), engine.zoom());
                    assertEquals(new Look(90, true, 10, 0, -20, 0), engine.look());
                    assertEquals(1.5f, engine.ratio(), 0);
                    engine.equalizer(null);
                    assertNull(engine.equalizer());
                });
    }

    @Test
    public void settingsStayInRange() {
        run(
                () -> {
                    engine.volume(900);
                    assertEquals(MediaEngine.MAX_VOLUME, engine.volume());
                    engine.volume(-1);
                    assertEquals(0, engine.volume());
                    engine.speed(90);
                    assertEquals(4, engine.speed(), 0);
                });
    }

    @Test
    public void selectsTracks() {
        needs(TRACKS);
        loadWithTracks();
        await("selects audio", () -> engine.selected(Track.Kind.AUDIO) != Track.NONE);
        int second = get(() -> engine.tracks(Track.Kind.AUDIO).get(1).id());
        run(() -> assertTrue(engine.select(Track.Kind.AUDIO, second)));
        await("changes audio", () -> engine.selected(Track.Kind.AUDIO) == second);
        run(() -> assertTrue(engine.select(Track.Kind.AUDIO, Track.NONE)));
        await("turns audio off", () -> engine.selected(Track.Kind.AUDIO) == Track.NONE);
        int text = get(() -> engine.tracks(Track.Kind.SUBTITLE).get(0).id());
        run(() -> assertTrue(engine.select(Track.Kind.SUBTITLE, text)));
        await("shows subtitles", () -> engine.selected(Track.Kind.SUBTITLE) == text);
    }

    @Test
    public void delaysBelongToTheMedia() {
        needs(AUDIO_DELAY);
        needs(SUBTITLE_DELAY);
        run(
                () -> {
                    assertFalse(engine.audioDelay(100));
                    assertFalse(engine.subtitleDelay(100));
                });
        load();
        run(
                () -> {
                    assertTrue(engine.audioDelay(250));
                    assertTrue(engine.subtitleDelay(-300));
                });
        await("delays audio", () -> engine.audioDelay() == 250);
        await("delays subtitles", () -> engine.subtitleDelay() == -300);
        events.playing = 0;
        load();
        run(
                () -> {
                    assertEquals(0, engine.audioDelay());
                    assertEquals(0, engine.subtitleDelay());
                });
    }

    @Test
    public void offersEqualizerPresets() {
        needs(EQUALIZER);
        run(
                () -> {
                    assertFalse(engine.equalizerPresets().isEmpty());
                    assertEquals(Equalizer.BANDS, engine.equalizerFrequencies().size());
                    engine.equalizer(engine.equalizerPresets().get(0).equalizer());
                    assertNotNull(engine.equalizer());
                });
    }

    @Test
    public void processesPictureAndSoundAfterReloading() {
        needs(PROCESSING);
        load();
        Processing all = new Processing(150, true, true);
        run(() -> engine.processing(all));
        events.playing = 0;
        load();
        await("goes on", () -> engine.position() > 500);
        run(() -> assertEquals(all, engine.processing()));
    }

    @Test
    public void jumpsToChapters() {
        needs(CHAPTERS);
        load();
        await("has chapters", () -> engine.chapters().size() == 2);
        long start = get(() -> engine.chapters().get(1).start());
        run(() -> engine.chapter(1));
        await("jumps", () -> engine.chapter() == 1 && engine.position() >= start - 1000);
    }

    @Test
    public void countsWhatItDecodes() {
        needs(STATISTICS);
        load();
        await(
                "decodes",
                () ->
                        engine.statistics()
                                .filter(s -> s.decodedAudio() + s.decodedVideo() > 0)
                                .isPresent());
        await("fills its buffer", () -> engine.buffered() == 100);
    }

    @Test
    public void recordsUntilStopped() {
        needs(RECORDING);
        load();
        run(() -> assertTrue(engine.startRecording(recordings())));
        await("records", () -> events.started && engine.recording());
        long begin = get(engine::position);
        await("goes on", () -> engine.position() > begin + 1000);
        run(engine::stopRecording);
        await("names the file", () -> events.recording != null && !engine.recording());
    }

    @Test
    public void severalEnginesPlayIndependently() {
        Events others = new Events();
        MediaEngine other = get(() -> create(others));
        try {
            load();
            run(() -> other.load(media(), 0, MediaOptions.DEFAULT));
            await("both play", () -> others.playing > 0 && engine.playing() && other.playing());
            run(engine::pause);
            await("one pauses", () -> !engine.playing());
            run(() -> assertTrue(other.playing()));
        } finally {
            run(() -> release(other));
        }
    }
}
