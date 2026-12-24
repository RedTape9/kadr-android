package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class EqualizerTest {
    @Test
    public void changesOneBand() {
        Equalizer changed = Equalizer.flat().withBand(3, 6).withPreamp(-2);
        assertEquals(6, changed.bands().get(3), 0);
        assertEquals(0, changed.bands().get(4), 0);
        assertEquals(-2, changed.preamp(), 0);
    }

    @Test
    public void limitsAmplification() {
        assertEquals(20, Equalizer.flat().withBand(0, 90).bands().get(0), 0);
        assertEquals(-20, Equalizer.flat().withPreamp(-90).preamp(), 0);
        assertEquals(0, Equalizer.flat().withPreamp(Float.NaN).preamp(), 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void needsEveryBand() {
        new Equalizer(0, List.of(1f));
    }
}
