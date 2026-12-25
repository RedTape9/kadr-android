package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Colours over a video, whose picture may be as bright as it gets. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ContrastTest {
    private static final int VIDEO = 0xffffffff;

    private static void readable(int text, int... layers) {
        int back = VIDEO;
        for (int layer : layers) back = AccessibilityCheck.mix(layer, back);
        double found = AccessibilityCheck.contrast(text, back);
        assertTrue(Integer.toHexString(text) + " has " + found, found >= 4.5);
    }

    @Test
    public void computesWhatWcagDefines() {
        assertEquals(21, AccessibilityCheck.contrast(0xff000000, 0xffffffff), .01);
        assertEquals(4.48, AccessibilityCheck.contrast(0xff777777, 0xffffffff), .01);
    }

    @Test
    public void theTextColoursSuitEveryArea() {
        for (int area : new int[] {Screen.INK, Screen.PANEL, Cells.SELECTED})
            for (int text : new int[] {Screen.WHITE, Screen.MUTED, Screen.MINT, Cells.WARNING})
                assertTrue(
                        Integer.toHexString(text) + " on " + Integer.toHexString(area),
                        AccessibilityCheck.contrast(text, area) >= 4.5);
        assertTrue(AccessibilityCheck.contrast(Screen.INK, Screen.MINT) >= 4.5);
    }

    @Test
    public void thePlayerIsReadableOnAWhiteVideo() {
        readable(Screen.WHITE, PlayerActivity.SHADE, PlayerActivity.EDGE);
        for (int box : new int[] {PlayerPanel.COLOR, InfoBar.COLOR, StatisticsOverlay.COLOR}) {
            readable(Screen.WHITE, box);
            if (box != StatisticsOverlay.COLOR) readable(Screen.MUTED, box);
        }
        readable(Screen.MINT, PlayerPanel.COLOR);
        // Signs need less than letters.
        int middle = AccessibilityCheck.mix(PlayerActivity.SHADE, VIDEO);
        assertTrue(AccessibilityCheck.contrast(Screen.WHITE, middle) >= 3);
    }

    @Test
    public void theFocusStandsOutEverywhere() {
        for (int area : new int[] {Screen.INK, Screen.PANEL, Screen.MINT, VIDEO, 0xff808080})
            assertTrue(
                    Integer.toHexString(area),
                    Math.max(
                                    AccessibilityCheck.contrast(Screen.WHITE, area),
                                    AccessibilityCheck.contrast(Screen.INK, area))
                            >= 3);
    }
}
