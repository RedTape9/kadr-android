package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;

import java.util.List;

public class KidsModeTest {
    private final KidsMode kids = new KidsMode();
    private final Library library = new MemoryStore().open();
    private Session session;
    private long now = 1000;
    private final FakeEngine engine =
            new FakeEngine(
                    new MediaEngine.Listener() {
                        public void playing() {
                            session.playing(now);
                        }

                        public void paused() {}

                        public void ended() {
                            session.completed(now);
                        }

                        public void failed(Failure cause) {}
                    });

    @Before
    public void play() {
        for (String uri : List.of("a", "b", "c")) library.add(uri, uri);
        session = new Session(library, engine);
        session.allowance(kids);
        engine.length = 10_000_000;
        session.start(List.of("a", "b", "c"), "a");
        pass(0);
    }

    private void pass(long milliseconds) {
        now += milliseconds;
        engine.advance(milliseconds);
        session.tick(now);
    }

    @Test
    public void onlyWatchedTimeCounts() {
        kids.start(1, 0);
        pass(100);
        pass(40_000);
        assertTrue(session.active());
        session.pause();
        pass(100);
        pass(600_000);
        assertFalse(kids.expired());
        assertEquals(1, kids.minutesLeft());
        session.toggle();
        pass(100);
        pass(30_000);
        assertTrue(kids.expired());
        assertFalse(session.active());
        session.toggle();
        assertFalse("playing on needs a grown-up", session.active());
        kids.stop();
        session.toggle();
        assertTrue(session.active());
    }

    @Test
    public void episodesAreCounted() {
        kids.start(0, 2);
        session.step(1, true);
        pass(10);
        assertEquals("b", session.current());
        assertFalse(kids.expired());
        session.step(1, true);
        assertTrue(kids.expired());
        assertTrue(session.ended());
        assertEquals("b", session.current());
    }

    @Test
    public void withoutLimitsNothingEnds() {
        kids.start(0, 0);
        for (int i = 0; i < 9; i++) kids.next();
        kids.tick(true, 5);
        kids.tick(true, 50_000_000);
        assertFalse(kids.expired());
        assertTrue(kids.active());
        kids.stop();
        assertFalse(kids.active());
        assertTrue(kids.next());
    }

    @Test
    public void cornersOpenInOrderAndInTime() {
        CornerCode code = new CornerCode();
        assertFalse(code.touch(10, 10, 1000, 500, 0));
        assertFalse(code.touch(990, 10, 1000, 500, 500));
        assertFalse(code.touch(990, 490, 1000, 500, 1000));
        assertTrue(code.touch(10, 490, 1000, 500, 1500));
        assertFalse("starts over", code.touch(10, 490, 1000, 500, 1600));
        code.touch(10, 10, 1000, 500, 2000);
        code.touch(500, 250, 1000, 500, 2100);
        code.touch(990, 10, 1000, 500, 2200);
        code.touch(990, 490, 1000, 500, 2300);
        assertFalse("a tap elsewhere resets", code.touch(10, 490, 1000, 500, 2400));
        code.touch(10, 10, 1000, 500, 3000);
        code.touch(990, 10, 1000, 500, 3100);
        code.touch(990, 490, 1000, 500, 3200);
        assertFalse("too slow", code.touch(10, 490, 1000, 500, 9000));
    }
}
