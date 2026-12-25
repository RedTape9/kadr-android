package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class RefreshRateTest {
    private static List<RefreshRate.Mode> modes(float... rates) {
        List<RefreshRate.Mode> result = new ArrayList<>();
        for (float rate : rates)
            result.add(new RefreshRate.Mode(result.size() + 1, 3840, 2160, rate));
        return result;
    }

    /** The rate a display with these modes uses if the first one is on. */
    private static float choose(float frames, float... rates) {
        List<RefreshRate.Mode> all = modes(rates);
        return RefreshRate.best(frames, all.get(0), all).rate();
    }

    @Test
    public void televisionsFollowTheVideo() {
        float[] tv = {60, 59.94f, 50, 30, 29.97f, 25, 24, 23.976f};
        assertEquals(23.976f, choose(23.976f, tv), 0);
        assertEquals(24, choose(24, tv), 0);
        assertEquals(50, choose(25, tv), 0);
        assertEquals(50, choose(50, tv), 0);
        assertEquals(60, choose(30, tv), 0);
        assertEquals(60, choose(60, tv), 0);
    }

    @Test
    public void nothingChangesWithoutNeed() {
        assertEquals(60, choose(29.97f, 60, 59.94f), 0);
        assertEquals(120, choose(24, 120, 60, 24), 0);
        assertEquals(120, choose(23.976f, 120, 24), 0);
    }

    @Test
    public void withoutASuitableRateItStaysAsItIs() {
        assertEquals(60, choose(24, 60), 0);
        assertEquals(60, choose(25, 60, 90, 24), 0);
    }

    @Test
    public void phonesUseAMultiple() {
        assertEquals(120, choose(24, 60, 90, 120), 0);
        assertEquals(90, choose(30, 48, 90), 0);
    }

    @Test
    public void theResolutionStays() {
        RefreshRate.Mode now = new RefreshRate.Mode(1, 3840, 2160, 60);
        RefreshRate.Mode small = new RefreshRate.Mode(2, 1920, 1080, 24);
        assertEquals(now, RefreshRate.best(24, now, List.of(now, small)));
    }

    @Test
    public void unknownRatesAreIgnored() {
        assertEquals(60, choose(0, 60, 50), 0);
        assertEquals(60, choose(1000, 60, 50), 0);
        assertEquals(60, choose(Float.NaN, 60, 50), 0);
    }
}
