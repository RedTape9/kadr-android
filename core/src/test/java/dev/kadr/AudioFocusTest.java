package dev.kadr;

import static dev.kadr.AudioFocus.Action.*;
import static dev.kadr.AudioFocus.Change.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class AudioFocusTest {
    private final AudioFocus focus = new AudioFocus();

    @Test
    public void shortInterruptionPausesAndContinues() {
        assertEquals(PAUSE, focus.change(LOST_BRIEFLY, true));
        assertTrue(focus.interrupted());
        assertEquals(RESUME, focus.change(GAINED, false));
        assertFalse(focus.interrupted());
        assertEquals(NOTHING, focus.change(GAINED, false));
    }

    @Test
    public void repeatedInterruptionStillContinues() {
        focus.change(LOST_BRIEFLY, true);
        assertEquals(NOTHING, focus.change(LOST_BRIEFLY, false));
        assertEquals(RESUME, focus.change(GAINED, false));
    }

    @Test
    public void nothingStartsAfterThePersonPaused() {
        assertEquals(NOTHING, focus.change(LOST_BRIEFLY, false));
        assertEquals(NOTHING, focus.change(GAINED, false));
        focus.change(LOST_BRIEFLY, true);
        focus.clear();
        assertEquals(NOTHING, focus.change(GAINED, false));
    }

    @Test
    public void permanentLossPausesForGood() {
        assertEquals(PAUSE, focus.change(LOST, true));
        assertEquals(NOTHING, focus.change(GAINED, false));
        assertEquals(NOTHING, focus.change(LOST, false));
    }

    @Test
    public void permanentLossEndsAnInterruption() {
        focus.change(LOST_BRIEFLY, true);
        assertEquals(NOTHING, focus.change(LOST, false));
        assertFalse(focus.interrupted());
        assertEquals(NOTHING, focus.change(GAINED, false));
    }

    @Test
    public void lowersTheVolumeOnlyWhileAllowed() {
        assertEquals(NOTHING, focus.change(LOST_CAN_DUCK, true));
        assertTrue(focus.ducked());
        assertEquals(NOTHING, focus.change(GAINED, true));
        assertFalse(focus.ducked());
    }

    @Test
    public void everyLossEndsDucking() {
        focus.change(LOST_CAN_DUCK, true);
        assertEquals(PAUSE, focus.change(LOST_BRIEFLY, true));
        assertFalse(focus.ducked());
        assertEquals(RESUME, focus.change(GAINED, false));
        focus.change(LOST_CAN_DUCK, true);
        assertEquals(PAUSE, focus.change(LOST, true));
        assertFalse(focus.ducked());
    }

    @Test
    public void interruptionThatTurnsIntoAnAnnouncementContinuesQuietly() {
        focus.change(LOST_BRIEFLY, true);
        assertEquals(RESUME, focus.change(LOST_CAN_DUCK, false));
        assertTrue(focus.ducked());
        assertEquals(NOTHING, focus.change(GAINED, true));
    }

    @Test
    public void pausedPlaybackIsLoweredToo() {
        focus.change(LOST_CAN_DUCK, false);
        assertTrue("it may be started meanwhile", focus.ducked());
        focus.clear();
        assertTrue("the announcement is still running", focus.ducked());
        focus.granted();
        assertFalse(focus.ducked());
    }
}
