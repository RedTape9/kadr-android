package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashMap;

public class DecoderRescueTest {
    private final DecoderRescue rescue = new DecoderRescue();

    private long now, position;

    /** Looks as often as the player does while the sound goes on. */
    private boolean blind(boolean visible, int pictures, boolean hardware, long until) {
        boolean found = false;
        while (!found && now < until) {
            now = Math.min(until, now + 250);
            position += 250;
            found = rescue.blind("a", visible, pictures, position, hardware, now);
        }
        return found;
    }

    @Test
    public void aStreamThatStandsStillIsNotTheDecodersFault() {
        assertFalse(blind(true, 0, true, 3000));
        while (now < 60_000)
            assertFalse(rescue.blind("a", true, 0, position, true, now += 250));
        assertFalse("Waits anew", blind(true, 0, true, now + 7500));
        assertTrue(blind(true, 0, true, now + 1000));
    }

    @Test
    public void aFailureIsAnsweredWithSoftwareOnce() {
        assertTrue(rescue.failed("a", Failure.FORMAT, true));
        assertTrue(rescue.software("a"));
        assertFalse(rescue.software("b"));
        assertFalse(rescue.failed("a", Failure.FORMAT, true));
    }

    @Test
    public void otherReasonsAreNotTheDecodersFault() {
        for (Failure cause : Failure.values())
            if (cause != Failure.FORMAT) assertFalse(rescue.failed("a", cause, true));
        assertFalse(rescue.failed("a", Failure.FORMAT, false));
        assertFalse(rescue.software("a"));
    }

    @Test
    public void soundWithoutPicturesIsAFailureToo() {
        assertFalse(blind(true, 0, true, 250));
        assertFalse(blind(true, 0, true, 8249));
        assertTrue(blind(true, 0, true, 8250));
        assertTrue(rescue.software("a"));
    }

    @Test
    public void pausesAndPicturesStartTheWaitAnew() {
        blind(true, 0, true, 0);
        assertFalse(blind(false, 0, true, 7000));
        assertFalse(blind(true, 0, true, 9000));
        assertFalse(blind(true, 3, true, 16_999));
        assertFalse(blind(true, 0, false, 40_000));
        assertFalse(rescue.software("a"));
    }

    @Test
    public void theNextVideoGetsTheHardwareAgain() {
        rescue.failed("a", Failure.FORMAT, true);
        rescue.forget("a");
        assertTrue("Reconnecting changes nothing", rescue.software("a"));
        rescue.forget("b");
        assertFalse(rescue.software("a"));
    }

    @Test
    public void oldSettingsKeepTheirMeaning() {
        Settings settings = new Settings(new MemorySettings(new HashMap<>()));
        assertEquals(Decoder.AUTO, Decoder.of(settings));
        settings.set(Preferences.HARDWARE, false);
        assertEquals(Decoder.SOFTWARE, Decoder.of(settings));
        for (Decoder decoder : Decoder.values()) {
            decoder.save(settings);
            assertEquals(decoder, Decoder.of(settings));
        }
    }
}
