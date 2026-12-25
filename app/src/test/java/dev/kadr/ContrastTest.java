package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;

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

    /** Every look a screen can have, with a name for messages. */
    private static Map<String, Palette> palettes() {
        Map<String, Palette> result = new LinkedHashMap<>();
        Settings settings = Language.settings(RuntimeEnvironment.getApplication());
        for (Appearance appearance : Appearance.values())
            for (Accent accent : Accent.values()) {
                settings.set(AppearancePreferences.APPEARANCE, appearance);
                settings.set(AppearancePreferences.ACCENT, accent);
                HistoryActivity screen =
                        Robolectric.buildActivity(HistoryActivity.class).create().get();
                result.put(appearance + " " + accent, screen.palette);
            }
        return result;
    }

    private static void contrast(String name, int front, int back, double needed) {
        double found = AccessibilityCheck.contrast(front, back);
        assertTrue(name + " has " + found, found >= needed);
    }

    @Test
    public void theTextColoursSuitEveryArea() {
        palettes()
                .forEach(
                        (name, colors) -> {
                            for (int area :
                                    new int[] {
                                        colors.background(), colors.surface(), colors.selected()
                                    }) {
                                contrast(name + " text", colors.text(), area, 7);
                                contrast(name + " muted", colors.muted(), area, 4.5);
                                contrast(name + " accent", colors.accent(), area, 4.5);
                                contrast(name + " warning", colors.warning(), area, 4.5);
                                contrast(name + " error", colors.error(), area, 4.5);
                                // Signs need less than letters.
                                contrast(name + " quiet", colors.quiet(), area, 3);
                            }
                            contrast(name + " button", colors.onAccent(), colors.accent(), 4.5);
                        });
    }

    @Test
    public void thePlayerIsReadableOnAWhiteVideo() {
        for (Accent accent : Accent.values()) {
            Kadr app = (Kadr) RuntimeEnvironment.getApplication();
            app.settings.set(AppearancePreferences.APPEARANCE, Appearance.LIGHT);
            app.settings.set(AppearancePreferences.ACCENT, accent);
            Palette colors =
                    Robolectric.buildActivity(MultiActivity.class).create().get().palette;
            readable(colors.text(), PlayerActivity.SHADE, PlayerActivity.EDGE);
            for (int box :
                    new int[] {PlayerPanel.COLOR, InfoBar.COLOR, StatisticsOverlay.COLOR}) {
                readable(colors.text(), box);
                if (box != StatisticsOverlay.COLOR) readable(colors.muted(), box);
            }
            readable(colors.accent(), PlayerPanel.COLOR);
            // Signs need less than letters.
            int middle = AccessibilityCheck.mix(PlayerActivity.SHADE, VIDEO);
            assertTrue(AccessibilityCheck.contrast(colors.text(), middle) >= 3);
        }
    }

    @Test
    public void theFocusStandsOutEverywhere() {
        palettes()
                .forEach(
                        (name, colors) -> {
                            for (int area :
                                    new int[] {
                                        colors.background(), colors.surface(), colors.accent(),
                                        VIDEO, 0xff808080
                                    })
                                assertTrue(
                                        name + " " + Integer.toHexString(area),
                                        Math.max(
                                                        AccessibilityCheck.contrast(
                                                                colors.text(), area),
                                                        AccessibilityCheck.contrast(
                                                                colors.background(), area))
                                                >= 3);
                        });
    }
}
