package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class SearchTextTest {
    @Test
    public void findsEveryWordInAnyTextRegardlessOfCaseAndAccents() {
        assertTrue(SearchText.matches("", "Speed"));
        assertTrue(SearchText.matches(" SPEED ", "Default speed"));
        assertTrue(SearchText.matches("video speed", "Playback", "Speed", "Per video"));
        assertTrue(SearchText.matches("vitesse defaut", "Vitesse par défaut"));
        assertTrue(SearchText.matches("ıslık", "ISLIK"));
        assertTrue(SearchText.matches("скорость", "СКОРОСТЬ"));
        assertFalse(SearchText.matches("speed sound", "Default speed"));
    }
}
