package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class SettingsTest {
    private final Map<String, String> saved = new HashMap<>();
    private final Settings settings = new Settings(new MemorySettings(saved));

    @Test
    public void unsetValuesUseTheirDefaults() {
        assertEquals(10, (int) settings.get(Preferences.SKIP));
        assertEquals(1f, settings.get(Preferences.SPEED), 0);
        assertEquals(Aspect.FIT, settings.get(Preferences.SCALE));
        assertEquals(Sort.RECENT, settings.get(Preferences.SORT));
        assertEquals("", settings.get(Preferences.LANGUAGE));
        assertEquals(Reconnect.ATTEMPTS, (int) settings.get(Preferences.RECONNECT));
        assertTrue(settings.get(Preferences.HARDWARE));
        assertTrue(settings.get(Preferences.RESUME));
        assertTrue(settings.get(Preferences.REMEMBER));
        assertFalse(settings.get(Preferences.BACKGROUND));
        assertTrue(saved.isEmpty());
    }

    @Test
    public void valuesSurviveARestart() {
        settings.set(Preferences.SKIP, 30);
        settings.set(Preferences.SPEED, 1.25f);
        settings.set(Preferences.SCALE, Aspect.RATIO_235_1);
        settings.set(Preferences.BACKGROUND, true);
        Settings restarted = new Settings(new MemorySettings(saved));
        assertEquals(30, (int) restarted.get(Preferences.SKIP));
        assertEquals(1.25f, restarted.get(Preferences.SPEED), 0);
        assertEquals(Aspect.RATIO_235_1, restarted.get(Preferences.SCALE));
        assertTrue(restarted.get(Preferences.BACKGROUND));
    }

    @Test
    public void numbersStayWithinTheirRangeAndSteps() {
        for (int[] value : new int[][] {{0, 5}, {-7, 5}, {61, 60}, {1000, 60}, {12, 10}, {13, 15}}) {
            settings.set(Preferences.SKIP, value[0]);
            assertEquals(value[1], (int) settings.get(Preferences.SKIP));
        }
        saved.put("skip", "2147483647");
        assertEquals(60, (int) settings.get(Preferences.SKIP));
    }

    @Test
    public void damagedValuesFallBackToTheDefault() {
        for (String broken : List.of("", "x", "1.5e9999", "NaN", "null")) {
            for (Setting<?> setting :
                    List.of(
                            Preferences.SKIP,
                            Preferences.SPEED,
                            Preferences.SCALE,
                            Preferences.HARDWARE)) {
                saved.put(setting.key(), broken);
                assertEquals(setting.key(), setting.fallback(), settings.get(setting));
            }
        }
    }

    @Test
    public void choicesRejectUnknownOptions() {
        assertThrows(
                IllegalArgumentException.class, () -> settings.set(Preferences.SPEED, 1.2345f));
        assertThrows(
                IllegalArgumentException.class, () -> settings.set(Preferences.LANGUAGE, "xx"));
    }

    @Test
    public void textIsTrimmedAndLimited() {
        Setting<String> agent = Setting.text("agent", "", 5);
        settings.set(agent, "  abcdefgh ");
        assertEquals("abcde", settings.get(agent));
    }

    @Test
    public void resetRestoresOneOrAllDefaults() {
        settings.set(Preferences.SKIP, 30);
        settings.set(Preferences.RESUME, false);
        settings.reset(Preferences.SKIP);
        assertEquals(10, (int) settings.get(Preferences.SKIP));
        assertFalse(settings.get(Preferences.RESUME));
        settings.reset();
        assertTrue(settings.get(Preferences.RESUME));
        assertTrue(saved.isEmpty());
    }

    @Test
    public void listenersHearAboutRealChangesOnly() {
        List<Integer> heard = new ArrayList<>();
        Runnable listener = () -> heard.add(settings.get(Preferences.SKIP));
        settings.listen(listener);
        settings.set(Preferences.SKIP, 10);
        settings.set(Preferences.SKIP, 20);
        settings.set(Preferences.SKIP, 20);
        settings.reset();
        settings.unlisten(listener);
        settings.set(Preferences.SKIP, 25);
        assertEquals(List.of(20, 10), heard);
    }
}
