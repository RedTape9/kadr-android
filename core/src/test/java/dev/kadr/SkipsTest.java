package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class SkipsTest {
    private final Skips skips = new Skips();

    @Test
    public void quickSkipsAddUpFromTheFirstPosition() {
        assertEquals(20_000, skips.jump(1, 10, 10_000, 600_000, 1000));
        // The engine may still report the old position.
        assertEquals(30_000, skips.jump(1, 10, 10_000, 600_000, 1500));
        assertEquals(40_000, skips.jump(1, 10, 20_000, 600_000, 2400));
        assertEquals(30, skips.total());
    }

    @Test
    public void anotherDirectionOrAPauseStartsAnew() {
        skips.jump(1, 10, 10_000, 600_000, 1000);
        assertEquals(10_000, skips.jump(-1, 10, 20_000, 600_000, 1200));
        assertEquals(-10, skips.total());
        assertEquals(5000, skips.jump(-1, 10, 15_000, 600_000, 1200 + Skips.WINDOW + 1));
        assertEquals(-10, skips.total());
    }

    @Test
    public void continuesOnlyShortlyInTheSameDirection() {
        assertFalse(skips.continues(1, 0));
        skips.jump(1, 10, 0, 600_000, 1000);
        assertTrue(skips.continues(1, 1000 + Skips.WINDOW));
        assertFalse(skips.continues(-1, 1100));
        assertFalse(skips.continues(1, 1001 + Skips.WINDOW));
        skips.reset();
        assertFalse(skips.continues(1, 1001));
    }

    @Test
    public void staysInsideTheVideo() {
        assertEquals(0, skips.jump(-1, 10, 3000, 60_000, 0));
        assertEquals(60_000, skips.jump(1, 60, 30_000, 60_000, 10));
    }
}
