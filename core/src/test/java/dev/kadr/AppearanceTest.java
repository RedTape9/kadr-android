package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class AppearanceTest {
    @Test
    public void onlyTheSystemsChoiceDependsOnTheTimeOfDay() {
        assertEquals(Appearance.DARK, Appearance.SYSTEM.shown(true));
        assertEquals(Appearance.LIGHT, Appearance.SYSTEM.shown(false));
        for (Appearance fixed : new Appearance[] {Appearance.LIGHT, Appearance.DARK, Appearance.BLACK})
            for (boolean night : new boolean[] {true, false})
                assertEquals(fixed, fixed.shown(night));
    }

    @Test
    public void anUpdateKeepsTheKnownLook() {
        Settings settings = new Settings(new MemorySettings(new java.util.HashMap<>()));
        assertEquals(Appearance.DARK, settings.get(AppearancePreferences.APPEARANCE));
        assertEquals(Accent.MINT, settings.get(AppearancePreferences.ACCENT));
    }

    @Test
    public void whatIsUnknownFallsBack() {
        assertEquals(Appearance.DARK, AppearancePreferences.APPEARANCE.read("SEPIA"));
        assertEquals(Accent.SKY, AppearancePreferences.ACCENT.read("SKY"));
    }
}
