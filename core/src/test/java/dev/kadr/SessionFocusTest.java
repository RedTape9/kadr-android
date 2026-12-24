package dev.kadr;

import static dev.kadr.AudioFocus.Change.*;
import static org.junit.Assert.*;

import org.junit.*;

import java.util.List;

public class SessionFocusTest implements MediaEngine.Listener {
    private static final String LIVE = "https://example.org/live";
    private final Library library = new MemoryStore().open();
    private final FakeEngine engine = new FakeEngine(this);
    private boolean allowed = true;
    private final Session session =
            new Session(library, engine, () -> allowed, uri -> MediaOptions.DEFAULT);

    @Before
    public void setup() {
        library.add("a", "");
        library.add(LIVE, "");
        session.start(List.of("a"), "a");
        engine.advance(1000);
    }

    @Override
    public void playing() {
        session.playing(0);
    }

    @Override
    public void paused() {}

    @Override
    public void ended() {
        session.completed(0);
    }

    @Override
    public void failed(Failure cause) {
        session.failed(cause, 0);
    }

    @Test
    public void callPausesAndPlaybackContinues() {
        session.focus(LOST_BRIEFLY);
        assertFalse(engine.playing());
        assertTrue("has to hear about the end of the call", session.needsAudio());
        session.focus(GAINED);
        assertTrue(engine.playing());
    }

    @Test
    public void announcementLowersTheVolume() {
        session.focus(LOST_CAN_DUCK);
        assertTrue(engine.playing());
        assertTrue(engine.ducked);
        session.focus(GAINED);
        assertFalse(engine.ducked);
    }

    @Test
    public void otherPlayerPausesForGood() {
        session.focus(LOST);
        assertFalse(engine.playing());
        assertFalse(session.needsAudio());
        session.focus(GAINED);
        assertFalse(engine.playing());
    }

    @Test
    public void nothingStartsAfterThePersonPaused() {
        session.pause();
        session.focus(LOST_BRIEFLY);
        session.focus(GAINED);
        assertFalse(engine.playing());
    }

    @Test
    public void pauseDuringACallIsKept() {
        session.focus(LOST_BRIEFLY);
        session.pause();
        assertFalse(session.needsAudio());
        session.focus(GAINED);
        assertFalse(engine.playing());
    }

    @Test
    public void sleepTimerDuringACallIsKept() {
        session.policy().timer(0, 1);
        session.focus(LOST_BRIEFLY);
        session.tick(60_000);
        session.focus(GAINED);
        assertFalse(engine.playing());
    }

    @Test
    public void playDuringAnInterruptionTakesOver() {
        session.focus(LOST_BRIEFLY);
        session.toggle();
        assertTrue(engine.playing());
        session.focus(GAINED);
        assertTrue(engine.playing());
    }

    @Test
    public void refusedPlayStaysPaused() {
        session.pause();
        allowed = false;
        session.toggle();
        assertFalse(engine.playing());
        assertFalse(session.active());
        assertNull(session.failure());
        allowed = true;
        session.toggle();
        assertTrue(engine.playing());
        assertEquals(1, engine.loaded.size());
    }

    @Test
    public void refusedStartCanBeRetried() {
        allowed = false;
        session.start(List.of(LIVE), LIVE);
        assertEquals(Failure.AUDIO_BUSY, session.failure());
        assertEquals(List.of("a"), engine.loaded);
        allowed = true;
        session.toggle();
        assertEquals(List.of("a", LIVE), engine.loaded);
        assertNull(session.failure());
    }

    @Test
    public void callWhileReconnectingContinuesAfterwards() {
        engine.length = 0;
        session.start(List.of(LIVE), LIVE);
        engine.advance(1000);
        engine.fail(Failure.NETWORK);
        session.focus(LOST_BRIEFLY);
        session.tick(60_000);
        assertEquals(2, engine.loaded.size());
        session.focus(GAINED);
        assertEquals(3, engine.loaded.size());
        assertTrue(session.active());
    }

    @Test
    public void callWhileOpeningKeepsQuiet() {
        session.start(List.of(LIVE), LIVE);
        session.focus(LOST_BRIEFLY);
        engine.advance(100);
        assertFalse(engine.playing());
        session.focus(GAINED);
        assertTrue(engine.playing());
    }
}
