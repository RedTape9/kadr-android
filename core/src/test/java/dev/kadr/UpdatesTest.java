package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashMap;

public class UpdatesTest {
    private static final long HOUR = 3_600_000, NOW = 1_800_000_000_000L;
    private final Settings settings = new Settings(new MemorySettings(new HashMap<>()));
    private final Settings.Store state = new MemorySettings(new HashMap<>());
    private final Updates updates = new Updates(settings, state, "0.2.0");

    private void published(String version) {
        updates.answer("{\"tag_name\":\"" + version + "\",\"draft\":false,\"prerelease\":false}");
    }

    @Test
    public void asksAtMostOnceADayAndNotRightAfterInstalling() {
        assertFalse(updates.due(NOW));
        assertFalse(updates.due(NOW + 23 * HOUR));
        assertTrue(updates.due(NOW + 24 * HOUR));
        assertFalse(updates.due(NOW + 25 * HOUR));
        assertTrue(new Updates(settings, state, "0.2.0").due(NOW + 48 * HOUR));
        // The clock was set back.
        assertTrue(updates.due(NOW));
        assertFalse(updates.due(NOW));
    }

    @Test
    public void neverAsksWhenSwitchedOff() {
        updates.due(NOW);
        published("v0.3.0");
        settings.set(Updates.CHECK, false);
        assertFalse(updates.due(NOW + 100 * HOUR));
        assertNull(updates.available());
        assertNull(updates.news());
    }

    @Test
    public void namesANewerVersionOnce() {
        published("v0.10.0");
        assertEquals("0.10.0", updates.news());
        assertNull(updates.news());
        assertEquals("0.10.0", updates.available());
        published("v0.11");
        assertEquals("0.11", updates.news());
    }

    @Test
    public void ignoresOldUnfinishedAndDamagedAnswers() {
        for (String same : new String[] {"v0.2.0", "0.2", "v0.1.9"}) {
            published(same);
            assertNull(same, updates.available());
        }
        updates.answer("{\"tag_name\":\"v9.0.0\",\"prerelease\":true}");
        updates.answer("{\"tag_name\":\"v9.0.0\",\"draft\":true}");
        updates.answer("{\"tag_name\":\"v9/../../evil\"}");
        updates.answer("{\"tag_name\":");
        updates.answer("[]");
        updates.answer("");
        assertNull(updates.available());
    }

    @Test
    public void linkAlwaysLeadsToTheProject() {
        assertEquals(
                "https://github.com/RedTape9/kadr-android/releases/tag/v0.3.0",
                Updates.page("0.3.0"));
    }
}
