package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class ScrubTest {
    private final Scrub scrub = new Scrub();

    @Test
    public void fullWidthMovesTwoMinutes() {
        scrub.begin(60_000);
        assertEquals(180_000, scrub.move(1, 0, 100, 600_000));
        assertEquals(120_000, scrub.move(-.5f, 0, 100, 600_000));
    }

    @Test
    public void staysInsideTheVideo() {
        scrub.begin(5000);
        assertEquals(0, scrub.move(-1, 0, 100, 60_000));
        assertEquals(60_000, scrub.move(1, 0, 100, 60_000));
        assertEquals("turning back works at once", 48_000, scrub.move(-.1f, 0, 100, 60_000));
    }

    @Test
    public void higherFingerMovesMoreFinely() {
        scrub.begin(0);
        long coarse = scrub.move(.1f, 0, 100, 600_000);
        long half = scrub.move(.1f, .3f, 100, 600_000) - coarse;
        long fine = scrub.move(.1f, .9f, 100, 600_000) - coarse - half;
        assertEquals(12_000, coarse);
        assertEquals(6000, half);
        assertEquals(1200, fine);
        assertEquals(.1f, scrub.precision(), 0);
    }

    @Test
    public void changingThePrecisionDoesNotJump() {
        scrub.begin(100_000);
        scrub.move(.5f, 0, 100, 600_000);
        assertEquals(160_000, scrub.move(0, .9f, 100, 600_000));
        assertEquals(160_000, scrub.move(0, 0, 100, 600_000));
    }

    @Test
    public void sensitivityScalesTheWay() {
        scrub.begin(0);
        assertEquals(24_000, scrub.move(.1f, 0, 200, 600_000));
        scrub.begin(0);
        assertEquals(6000, scrub.move(.1f, 0, 50, 600_000));
    }

    @Test
    public void tinyStepsAddUp() {
        scrub.begin(0);
        long time = 0;
        for (int i = 0; i < 1000; i++) time = scrub.move(.00001f, 1, 100, 600_000);
        assertEquals(120, time, 1);
    }
}
