package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;

import java.util.*;

/** Lost connections, with an artificial clock. */
public class SessionStreamTest implements MediaEngine.Listener {
    private static final String LIVE = "https://example.org/live", FILM = "https://example.org/film";
    private final MemoryStore store = new MemoryStore();
    private final Library library = store.open();
    private final FakeEngine engine = new FakeEngine(this);
    private final Session session = new Session(library, engine);
    private long now = 1_000_000;

    @Before
    public void setup() {
        for (String uri : List.of(LIVE, FILM, "content://a/film")) library.add(uri, "");
        session.network(1, now);
    }

    @Override
    public void playing() {
        session.playing(now);
    }

    @Override
    public void paused() {}

    @Override
    public void ended() {
        session.completed(now);
    }

    @Override
    public void failed(Failure cause) {
        session.failed(cause, now);
    }

    private void open(String uri, long length) {
        engine.length = length;
        session.start(List.of(uri, "content://a/film"), uri);
        pass(1000);
    }

    private void pass(long milliseconds) {
        for (long end = now + milliseconds; now < end; ) {
            now += 250;
            engine.advance(250);
            session.tick(now);
        }
    }

    /** Lets time go by while the engine hangs. */
    private void hang(long milliseconds) {
        for (long end = now + milliseconds; now < end; ) {
            now += 250;
            session.tick(now);
        }
    }

    @Test
    public void streamWithoutLengthIsLive() {
        open(LIVE, 0);
        assertTrue(session.live());
        open(FILM, 60_000);
        assertFalse(session.live());
        open("content://a/film", 0);
        assertFalse(session.live());
    }

    @Test
    public void endOfLiveStreamReconnects() {
        open(LIVE, 0);
        engine.end();
        assertEquals(LIVE, session.current());
        assertTrue(session.reconnecting());
        assertTrue(session.active());
        assertEquals(1, session.reconnect().attempt());
        hang(750);
        assertEquals(1, engine.loaded.size());
        pass(500);
        assertEquals(List.of(LIVE, LIVE), engine.loaded);
        assertFalse(session.reconnecting());
        assertTrue(engine.playing());
    }

    @Test
    public void reloadGoesOnAtTheSamePosition() {
        open(FILM, 60_000);
        pass(5000);
        library.remove(FILM);
        session.reload();
        assertEquals(List.of(FILM, FILM), engine.loaded);
        assertTrue("Even if the library does not know it", engine.offsets.get(1) >= 5000);
        open(LIVE, 0);
        session.reload();
        assertEquals(0L, (long) engine.offsets.get(3));
        assertTrue(session.active());
    }

    @Test
    public void endOfFilmGoesOn() {
        open(FILM, 60_000);
        engine.end();
        assertEquals("content://a/film", session.current());
    }

    @Test
    public void filmOfUnknownLengthIsRecognizedFromTheLibrary() {
        library.progress(FILM, 5000, 60_000);
        open(FILM, 0);
        assertFalse(session.live());
        assertEquals(5000L, (long) engine.offsets.get(0));
    }

    @Test
    public void waitsLongerEachTimeAndThenGivesUp() {
        open(LIVE, 0);
        List<Long> times = new ArrayList<>();
        long lost = now;
        engine.fail(Failure.NETWORK);
        for (int i = 0; i < 400 && session.failure() == null; i++) {
            int loads = engine.loaded.size();
            hang(250);
            if (engine.loaded.size() == loads) continue;
            times.add(now - lost);
            assertTrue(session.reconnecting());
            lost = now;
            engine.fail(Failure.NETWORK);
        }
        assertEquals(List.of(1000L, 2000L, 4000L, 8000L, 16_000L), times);
        assertEquals(Failure.NETWORK, session.failure());
        assertFalse(session.active());
        assertFalse(session.reconnecting());
    }

    @Test
    public void numberOfAttemptsCanBeChosen() {
        session.reconnect(1, 500);
        open(LIVE, 0);
        engine.fail(Failure.NETWORK);
        hang(500);
        assertEquals(2, engine.loaded.size());
        engine.fail(Failure.NETWORK);
        assertEquals(Failure.NETWORK, session.failure());
    }

    @Test
    public void retryStartsOver() {
        session.reconnect(0, 1000);
        open(LIVE, 0);
        engine.fail(Failure.NETWORK);
        assertEquals(Failure.NETWORK, session.failure());
        session.toggle();
        assertNull(session.failure());
        pass(500);
        assertTrue(engine.playing());
    }

    @Test
    public void livePositionIsNeverSaved() {
        open(LIVE, 0);
        pass(60_000);
        session.checkpoint();
        session.pause();
        engine.fail(Failure.NETWORK);
        assertEquals(0, library.get(LIVE).position());
        session.select(LIVE);
        assertEquals(0L, (long) engine.offsets.get(1));
    }

    @Test
    public void liveStreamStillCountsAsRecentlyWatched() {
        open(LIVE, 0);
        assertEquals(LIVE, library.list("", false).get(0).uri());
    }

    @Test
    public void positionOfAnOlderVersionIsIgnoredForLiveStreams() {
        library.progress(LIVE, 7000, 0);
        open(LIVE, 0);
        assertEquals(0L, (long) engine.offsets.get(0));
    }

    @Test
    public void networkFilmContinuesWhereItWasLost() {
        open(FILM, 60_000);
        pass(9000);
        long position = engine.position();
        engine.fail(Failure.NETWORK);
        assertTrue(library.get(FILM).position() >= position - 250);
        pass(1500);
        assertEquals(FILM, engine.loaded.get(1));
        assertTrue(engine.offsets.get(1) >= position - 250);
    }

    @Test
    public void localFileFailsAtOnce() {
        open("content://a/film", 60_000);
        engine.fail(Failure.FORMAT);
        assertEquals(Failure.FORMAT, session.failure());
        assertFalse(session.active());
    }

    @Test
    public void newNetworkReconnectsLiveStreamAtOnce() {
        open(LIVE, 0);
        session.network(2, now);
        assertTrue(session.reconnecting());
        pass(250);
        assertEquals(2, engine.loaded.size());
        pass(500);
        assertTrue(engine.playing());
    }

    @Test
    public void networkReturningShortensTheWait() {
        open(LIVE, 0);
        for (int i = 0; i < 4; i++) {
            engine.fail(Failure.NETWORK);
            hang(i == 3 ? 1000 : 1000 << i);
        }
        int loads = engine.loaded.size();
        session.network(2, now);
        hang(250);
        assertEquals(loads + 1, engine.loaded.size());
        assertEquals(1, session.reconnect().attempt());
    }

    @Test
    public void networkChangeLeavesOtherPlaybackAlone() {
        open(FILM, 60_000);
        session.network(2, now);
        session.start(List.of(LIVE), LIVE);
        engine.length = 0;
        pass(1000);
        session.pause();
        int loads = engine.loaded.size();
        session.network(3, now);
        session.network(3, now);
        pass(5000);
        assertEquals(loads, engine.loaded.size());
        assertFalse(session.active());
    }

    @Test
    public void silentStreamIsReconnected() {
        open(LIVE, 0);
        hang(StallDetector.LIMIT + 250);
        assertTrue(session.reconnecting());
        hang(1000);
        assertEquals(2, engine.loaded.size());
    }

    @Test
    public void pausedStreamIsNotSilent() {
        open(LIVE, 0);
        session.pause();
        hang(60_000);
        session.toggle();
        hang(1000);
        assertEquals(1, engine.loaded.size());
    }

    @Test
    public void pauseEndsReconnecting() {
        open(LIVE, 0);
        engine.fail(Failure.NETWORK);
        session.toggle();
        assertFalse(session.active());
        pass(60_000);
        assertEquals(1, engine.loaded.size());
        session.toggle();
        assertEquals(2, engine.loaded.size());
    }

    @Test
    public void streamClosedWhilePausedReopensOnPlay() {
        open(LIVE, 0);
        session.pause();
        engine.end();
        assertEquals(LIVE, session.current());
        assertNull(session.failure());
        pass(5000);
        assertEquals(1, engine.loaded.size());
        session.toggle();
        pass(500);
        assertTrue(engine.playing());
    }

    @Test
    public void pauseWhileOpeningIsKept() {
        engine.length = 0;
        session.start(List.of(LIVE), LIVE);
        session.pause();
        pass(1000);
        assertFalse(engine.playing());
    }

    @Test
    public void refusedAddressIsNotTriedAgain() {
        for (Failure cause : List.of(Failure.DENIED, Failure.NOT_FOUND)) {
            int loads = engine.loaded.size();
            session.start(List.of(LIVE), LIVE);
            engine.fail(Failure.NETWORK);
            session.diagnosed(LIVE, cause);
            assertEquals(cause, session.failure());
            pass(60_000);
            assertEquals(loads + 1, engine.loaded.size());
        }
    }

    @Test
    public void unknownFormatIsTriedTwice() {
        session.start(List.of(LIVE), LIVE);
        engine.fail(Failure.NETWORK);
        session.diagnosed(LIVE, Failure.FORMAT);
        assertNull(session.failure());
        hang(1000);
        engine.fail(Failure.NETWORK);
        session.diagnosed(LIVE, Failure.FORMAT);
        assertEquals(Failure.FORMAT, session.failure());
    }

    @Test
    public void streamThatPlayedIsRetriedDespiteTheDiagnosis() {
        open(LIVE, 0);
        engine.fail(Failure.NETWORK);
        session.diagnosed(LIVE, Failure.NOT_FOUND);
        assertNull(session.failure());
        pass(1500);
        assertTrue(engine.playing());
    }

    @Test
    public void lateDiagnosisExplainsTheFailure() {
        session.reconnect(0, 1000);
        session.start(List.of(LIVE), LIVE);
        engine.fail(Failure.NETWORK);
        session.diagnosed(FILM, Failure.DENIED);
        assertEquals(Failure.NETWORK, session.failure());
        session.diagnosed(LIVE, Failure.DENIED);
        assertEquals(Failure.DENIED, session.failure());
    }

    @Test
    public void sourceOptionsReachTheEngine() {
        MediaOptions custom = MediaOptions.DEFAULT.withUserAgent("TV");
        Session other =
                new Session(
                        library,
                        engine,
                        () -> true,
                        uri -> uri.equals(LIVE) ? custom : MediaOptions.DEFAULT);
        other.start(List.of(LIVE), LIVE);
        assertEquals(custom, engine.options);
        other.start(List.of(FILM), FILM);
        assertEquals(MediaOptions.DEFAULT, engine.options);
    }
}
