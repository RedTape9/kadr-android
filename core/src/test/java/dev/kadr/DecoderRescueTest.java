package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashMap;

public class DecoderRescueTest {
    private final DecoderRescue rescue = new DecoderRescue();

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
        assertFalse(rescue.blind("a", true, 0, true, 1000));
        assertFalse(rescue.blind("a", true, 0, true, 8999));
        assertTrue(rescue.blind("a", true, 0, true, 9000));
        assertTrue(rescue.software("a"));
    }

    @Test
    public void pausesAndPicturesStartTheWaitAnew() {
        rescue.blind("a", true, 0, true, 0);
        assertFalse(rescue.blind("a", false, 0, true, 7000));
        assertFalse(rescue.blind("a", true, 0, true, 9000));
        assertFalse(rescue.blind("a", true, 3, true, 16_999));
        assertFalse(rescue.blind("a", true, 0, false, 40_000));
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
