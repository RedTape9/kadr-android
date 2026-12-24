package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;

import java.util.*;

public class SessionTest {
    private final Library library = new MemoryStore().open();
    private final Decoder decoder = new Decoder();
    private final Session session = new Session(library, decoder);

    @Before
    public void setup() {
        library.add("a", "One");
        library.add("b", "Two");
        library.progress("a", 9000, 60000);
        session.start(List.of("a", "b"), "a");
    }

    @Test
    public void resumesSavedPosition() {
        assertEquals(9000, decoder.time);
        assertEquals("a", session.current());
    }

    @Test
    public void manualSkipSavesOutgoingProgress() {
        decoder.time = 18000;
        session.step(1, false);
        assertEquals(18000, library.get("a").position());
        assertEquals("b", decoder.source);
    }

    @Test
    public void endClearsResumeAndStopsAfterQueue() {
        session.step(1, true);
        assertEquals(0, library.get("a").position());
        session.step(1, true);
        assertTrue(session.ended());
        session.toggle();
        assertEquals("b", decoder.source);
        assertTrue(decoder.playing());
    }

    @Test
    public void pauseFlushesProgress() {
        decoder.time = 29000;
        session.toggle();
        assertEquals(29000, library.get("a").position());
        assertFalse(decoder.playing());
    }

    @Test
    public void timerPausesEvenDuringLoop() {
        assertNotNull(session.policy());
        session.policy().loopPoint(2000);
        session.policy().loopPoint(7000);
        session.tick(1);
        assertEquals(2000, decoder.time);
        session.policy().timer(2, 1);
        session.tick(60002);
        assertFalse(decoder.playing());
    }

    @Test
    public void seekClampsAgainstDecoderDuration() {
        session.seek(80000);
        assertEquals(60000, decoder.time);
    }

    @Test
    public void startsFromTheBeginningWhenResumingIsOff() {
        library.progress("b", 5000, 60000);
        List<String> opened = new ArrayList<>();
        Session fresh =
                new Session(
                        library,
                        decoder,
                        () -> true,
                        uri -> MediaOptions.DEFAULT,
                        new Session.Rules() {
                            public boolean resumes() {
                                return false;
                            }

                            public void opening(String uri) {
                                opened.add(uri);
                            }
                        });
        fresh.start(List.of("a", "b"), "a");
        assertEquals(0, decoder.time);
        decoder.time = 7000;
        fresh.select("a");
        assertEquals("Reloading the same video keeps its position", 7000, decoder.time);
        fresh.select("b");
        assertEquals(0, decoder.time);
        assertEquals(7000, library.get("a").position());
        assertEquals(List.of("a", "a", "b"), opened);
    }

    private static class Decoder implements Session.Engine {
        String source;
        long time;
        boolean running;

        public void load(String uri, long offset, MediaOptions options) {
            source = uri;
            time = offset;
            running = true;
        }

        public void pause() {
            running = false;
        }

        public void play() {
            running = true;
        }

        public boolean playing() {
            return running;
        }

        public long position() {
            return time;
        }

        public long duration() {
            return 60000;
        }

        public void seek(long value) {
            time = value;
        }

        public void duck(boolean value) {}
    }
}
