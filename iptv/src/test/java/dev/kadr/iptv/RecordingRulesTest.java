package dev.kadr.iptv;

import static org.junit.Assert.*;

import dev.kadr.iptv.Occupied.Period;

import org.junit.Test;

import java.util.List;

public class RecordingRulesTest {
    private static String key(String title, String subtitle, String text, String episode) {
        return Repeats.key(new Programme("c", 1, 2, title, subtitle, text, "", "", episode));
    }

    @Test
    public void episodeNumbersTellRepeats() {
        assertEquals(key("Tatort", "a", "b", "S1E2"), key("TATORT ", "", "", "s01 e02"));
        assertNotEquals(key("Tatort", "", "", "S1E2"), key("Tatort", "", "", "S1E3"));
        assertNotEquals(key("Tatort", "", "", "S1E2"), key("Krimi", "", "", "S1E2"));
    }

    @Test
    public void withoutNumbersTheTextDecides() {
        assertEquals(key("Tatort", "Der Fall", "Text", ""), key("Tatort", "der  fall", "text", "E?"));
        assertNotEquals(key("Tatort", "Der Fall", "", ""), key("Tatort", "Ein Fall", "", ""));
        assertNotEquals(key("News", "", "Montag", ""), key("News", "", "Dienstag", ""));
        assertEquals("Not enough to be sure", "", key("News", "", "", ""));
    }

    @Test
    public void connectionsAreCountedAtTheWorstMoment() {
        Period a = new Period("a", 10, 20), b = new Period("b", 20, 30), c = new Period("c", 15, 25);
        Period wanted = new Period("w", 12, 28);
        assertEquals("One after the other", List.of(), Occupied.conflicts(List.of(a, b), wanted, 2));
        assertEquals(List.of("a", "c"), Occupied.conflicts(List.of(a, b, c), wanted, 2));
        assertEquals(List.of(), Occupied.conflicts(List.of(a, b, c), wanted, 3));
        assertEquals("Unknown limit", List.of(), Occupied.conflicts(List.of(a, b, c), wanted, 0));
        assertEquals(List.of(), Occupied.conflicts(List.of(a), new Period("w", 20, 30), 1));
        assertEquals(List.of("a"), Occupied.conflicts(List.of(a), new Period("w", 5, 40), 1));
    }
}
