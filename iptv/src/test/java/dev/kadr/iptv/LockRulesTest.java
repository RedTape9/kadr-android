package dev.kadr.iptv;

import static org.junit.Assert.*;

import org.junit.Test;

public class LockRulesTest {
    @Test
    public void agesAreReadInEveryNotation() {
        assertEquals(16, AgeRating.of("16"));
        assertEquals(16, AgeRating.of("FSK 16"));
        assertEquals(12, AgeRating.of("fsk-12"));
        assertEquals(18, AgeRating.of("18+"));
        assertEquals(12, AgeRating.of("12A"));
        assertEquals(13, AgeRating.of("PG-13"));
        assertEquals(14, AgeRating.of("TV-14"));
        assertEquals(17, AgeRating.of("TV-MA"));
        assertEquals(17, AgeRating.of("r"));
        assertEquals(0, AgeRating.of("0"));
        for (String unknown : new String[] {"", "7/10", "NR", "2023", "99"})
            assertEquals(unknown, -1, AgeRating.of(unknown));
    }

    @Test
    public void onlyWholeWordsLock() {
        LockWords words = new LockWords("XXX, adults only,18+ ,, Érotik");
        for (String name : new String[] {"XXX: Movie", "[xxx] TV", "Adults  Only HD", "Kino 18+", "EROTIK TV"})
            assertTrue(name, words.in(Names.search(name)));
        for (String name : new String[] {"xxxl shop", "Adults", "118+", "18", ""})
            assertFalse(name, words.in(Names.search(name)));
        assertTrue(new LockWords(" , ").empty());
        assertFalse(new LockWords("").in("anything"));
    }
}
