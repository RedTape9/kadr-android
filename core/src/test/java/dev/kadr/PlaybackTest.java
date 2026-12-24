package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class PlaybackTest {
    private final Playback player = new Playback(List.of("a", "b", "c"), "b");

    @Test
    public void endsAfterLastItemUnlessRepeating() {
        assertEquals("c", player.advance(1, true));
        assertNull(player.advance(1, true));
        player.repeat = Playback.Repeat.ALL;
        assertEquals("a", player.advance(1, true));
    }

    @Test
    public void repeatOneDoesNotTrapManualNavigation() {
        player.repeat = Playback.Repeat.ONE;
        assertEquals("b", player.advance(1, true));
        assertEquals("a", player.advance(-1, false));
        assertEquals("c", player.advance(-1, false));
    }

    @Test
    public void shuffleStartsWithCurrentAndKeepsEachItemOnce() {
        player.shuffle(new Random(5));
        assertEquals("b", player.queue().get(0));
        assertEquals(Set.of("a", "b", "c"), new HashSet<>(player.queue()));
        assertEquals(3, player.queue().size());
        assertNotEquals("b", player.advance(1, true));
    }

    @Test
    public void loopIgnoresReversedRangeAndClearsOnChange() {
        player.loopPoint(8000);
        player.loopPoint(2000);
        assertEquals(8000, player.a());
        assertEquals(-1, player.b());
        player.loopPoint(12000);
        assertEquals(-1, player.loopTarget(11999));
        assertEquals(8000, player.loopTarget(12000));
        player.advance(1, false);
        assertEquals(-1, player.loopTarget(15000));
    }

    @Test
    public void thirdTapReleasesLoop() {
        player.loopPoint(0);
        player.loopPoint(2000);
        player.loopPoint(3000);
        assertEquals(-1, player.a());
        assertEquals(-1, player.b());
    }

    @Test
    public void sleepTimerFiresOnceEvenAcrossTracks() {
        player.timer(1000, 5);
        assertEquals(300000, player.remaining(1000));
        player.advance(1, false);
        assertFalse(player.sleepDue(300999));
        assertTrue(player.sleepDue(301000));
        assertFalse(player.sleepDue(301001));
    }

    @Test
    public void canceledTimerStaysOff() {
        player.timer(100, 30);
        assertTrue(player.remaining(100) > 0);
        player.timer(101, 0);
        assertEquals(0, player.remaining(102));
        assertFalse(player.sleepDue(Long.MAX_VALUE));
    }

    @Test
    public void gesturesCannotSeekOutsideVideo() {
        assertEquals(0, Playback.clamp(-2, 10000));
        assertEquals(3000, Playback.clamp(5000, 3000));
        assertEquals(2500, Playback.clamp(2500, -1));
    }

    @Test
    public void showsHourOnlyForLongVideos() {
        assertEquals("01:05", Playback.time(65000));
        assertEquals("1:00:01", Playback.time(3601000));
        assertEquals("00:00", Playback.time(-1));
    }

    @Test
    public void capsSpeedAndRejectsNonNumbers() {
        assertEquals(4, Playback.speed(10), 0);
        assertEquals(.25f, Playback.speed(.05f), 0);
        assertEquals(1, Playback.speed(Float.NaN), 0);
    }

    @Test
    public void queueIsRearrangedAroundTheRunningVideo() {
        Playback playback = new Playback(List.of("a", "b", "c", "d"), "b");
        playback.arrange(List.of("a", "c", "d", "b"));
        assertEquals(List.of("a", "c", "d", "b"), playback.queue());
        assertEquals("b", playback.current());
        playback.arrange(List.of("c", "d", "b", "a"));
        assertEquals("b", playback.current());
        playback.arrange(List.of("a"));
        assertFalse(playback.remove("b"));
        assertTrue(playback.remove("c"));
        assertFalse(playback.remove("c"));
        assertEquals(List.of("d", "b", "a"), playback.queue());
        assertEquals("a", playback.advance(1, false));
    }
}
