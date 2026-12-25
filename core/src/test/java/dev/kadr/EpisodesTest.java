package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;

import java.util.*;

public class EpisodesTest {
    private final Settings settings = new Settings(new MemorySettings(new HashMap<>()));
    private final Library library = new MemoryStore().open();
    private final SeriesMarks marks = new SeriesMarks((key, value) -> {});
    private Session session;
    private Episodes episodes;
    private long now = 1000;
    private boolean asks;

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
                    }) {
                @Override
                public List<Chapter> chapters() {
                    return chapters;
                }
            };
    private List<Chapter> chapters = List.of();

    @Before
    public void play() {
        library.add("content://a", "Show S01E01");
        library.add("content://b", "Show S01E02");
        session =
                new Session(
                        library,
                        engine,
                        () -> true,
                        uri -> MediaOptions.DEFAULT,
                        new Session.Rules() {
                            public boolean resumes() {
                                return true;
                            }

                            public boolean asks() {
                                return asks;
                            }

                            public void opening(String uri) {}
                        });
        episodes = new Episodes(settings, marks, library, session, engine, uri -> uri);
        engine.length = 600_000;
        session.start(List.of("content://a", "content://b"), "content://a");
        pass(0);
    }

    private void pass(long milliseconds) {
        now += milliseconds;
        engine.advance(milliseconds);
        session.tick(now);
        episodes.tick(now);
    }

    @Test
    public void nextEpisodeIsAnnouncedAndStarts() {
        engine.time = 585_000;
        pass(100);
        assertEquals(-1, episodes.countdown());
        engine.time = 591_000;
        pass(100);
        assertEquals(9, episodes.countdown());
        pass(5000);
        assertEquals(4, episodes.countdown());
        assertEquals("content://b", episodes.next());
        pass(5000);
        assertEquals("content://b", session.current());
        pass(100);
        assertEquals("nothing comes after the last", -1, episodes.countdown());
        engine.time = 595_000;
        pass(100);
        assertEquals(-1, episodes.countdown());
    }

    @Test
    public void cancellingStaysWithThisEpisode() {
        engine.time = 595_000;
        pass(100);
        episodes.cancel();
        pass(100);
        assertEquals(-1, episodes.countdown());
        pass(6000);
        assertEquals("content://a", session.current());
        assertTrue(session.ended());
        assertEquals(0, library.get("content://a").position());
        session.toggle();
        pass(100);
        engine.time = 595_000;
        pass(100);
        assertTrue("asked again next time", episodes.countdown() > 0);
    }

    @Test
    public void goingBackBeforeTheEndForgetsTheCancellation() {
        engine.time = 595_000;
        pass(100);
        episodes.cancel();
        engine.time = 100_000;
        pass(100);
        engine.time = 595_000;
        pass(100);
        assertTrue(episodes.countdown() > 0);
        pass(6000);
        assertEquals("content://b", session.current());
    }

    @Test
    public void creditsStartTheCountdownButPauseHoldsIt() {
        marks.put(episodes.series(), SeriesMarks.NONE.withCredits(120_000));
        engine.time = 479_000;
        pass(500);
        assertEquals(-1, episodes.countdown());
        pass(1000);
        assertEquals(10, episodes.countdown());
        pass(4000);
        assertEquals(6, episodes.countdown());
        session.pause();
        pass(100);
        pass(60_000);
        assertEquals(6, episodes.countdown());
        session.toggle();
        pass(100);
        pass(6000);
        assertEquals("content://b", session.current());
        assertEquals("a finished episode starts over", 0, library.get("content://a").position());
    }

    @Test
    public void repeatingLoopsAndShortClipsAnnounceNothing() {
        engine.time = 595_000;
        session.policy().repeat = Playback.Repeat.ONE;
        pass(10);
        assertEquals(-1, episodes.countdown());
        session.policy().repeat = Playback.Repeat.OFF;
        session.policy().loopPoint(594_000);
        session.policy().loopPoint(599_000);
        pass(10);
        assertEquals(-1, episodes.countdown());
        session.policy().loopPoint(0);
        pass(10);
        assertTrue(episodes.countdown() > 0);
        settings.set(EpisodePreferences.ANNOUNCE, false);
        pass(10);
        assertEquals(-1, episodes.countdown());
        settings.set(EpisodePreferences.ANNOUNCE, true);
        engine.length = 30_000;
        session.select("content://a");
        pass(10);
        engine.time = 25_000;
        pass(10);
        assertEquals(-1, episodes.countdown());
    }

    @Test
    public void introsAreSkippedByMarkOrChapter() {
        chapters =
                List.of(
                        new Chapter("Recap", 0, 20_000),
                        new Chapter("Intro", 20_000, 60_000),
                        new Chapter("Part 1", 80_000, 520_000));
        engine.time = 5000;
        pass(10);
        assertEquals(ChapterKind.RECAP, episodes.skippable());
        engine.time = 30_000;
        pass(10);
        assertEquals(ChapterKind.INTRO, episodes.skippable());
        episodes.skip();
        assertEquals(80_000, engine.time);
        pass(10);
        assertNull(episodes.skippable());
        marks.put(episodes.series(), SeriesMarks.NONE.withIntro(90_000, 130_000));
        engine.time = 30_000;
        pass(10);
        assertNull("own marks win", episodes.skippable());
        engine.time = 95_000;
        pass(10);
        episodes.skip();
        assertEquals(130_000, engine.time);
    }

    @Test
    public void introsCanBeSkippedAutomaticallyOnce() {
        settings.set(EpisodePreferences.SKIP_INTRO, true);
        marks.put(episodes.series(), SeriesMarks.NONE.withIntro(0, 60_000));
        pass(10);
        assertEquals(60_000, engine.time, 100);
        engine.time = 10_000;
        pass(10);
        assertEquals("whoever goes back wants to see it", 10_000, engine.time, 100);
        assertEquals(ChapterKind.INTRO, episodes.skippable());
    }

    @Test
    public void longOrLateChaptersAreNoIntro() {
        chapters = List.of(new Chapter("Intro", 0, 400_000), new Chapter("Intro", 400_000, 60_000));
        engine.time = 10_000;
        pass(10);
        assertNull(episodes.skippable());
        engine.time = 410_000;
        pass(10);
        assertNull(episodes.skippable());
    }

    @Test
    public void creditsChapterStartsTheCountdown() {
        chapters = List.of(new Chapter("Film", 0, 500_000), new Chapter("End Credits", 500_000, 100_000));
        engine.time = 500_100;
        pass(10);
        assertEquals(10, episodes.countdown());
    }

    @Test
    public void askingHoldsTheVideoUntilAnswered() {
        library.progress("content://b", 90_000, 600_000);
        asks = true;
        int loads = engine.loaded.size();
        session.select("content://b");
        assertEquals(90_000, session.question());
        assertFalse(session.active());
        assertEquals(loads, engine.loaded.size());
        assertEquals("content://b", session.current());
        session.checkpoint();
        assertEquals(90_000, library.get("content://b").position());
        session.answer(false);
        assertEquals(0, session.question());
        assertEquals(0, (long) engine.offsets.get(loads));
        assertTrue(session.active());
        library.progress("content://a", 50_000, 600_000);
        session.select("content://a");
        session.toggle();
        pass(10);
        assertEquals("play means going on", 50_000, engine.time, 100);
        session.select("content://a");
        assertEquals("reloading never asks", 0, session.question());
    }

    @Test
    public void nobodyIsAskedBetweenEpisodes() {
        library.progress("content://b", 90_000, 600_000);
        asks = true;
        session.step(1, true);
        assertEquals(0, session.question());
        assertTrue(session.active());
    }
}
