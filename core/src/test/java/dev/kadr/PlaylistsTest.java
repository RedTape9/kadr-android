package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class PlaylistsTest {
    private final Map<String, List<String>> saved = new HashMap<>();
    private final Playlists lists = new Playlists(saved);

    @Test
    public void keepsChosenOrderAndNoDuplicates() {
        lists.add("  Поездка ", "b");
        lists.add("Поездка", "a");
        lists.add("Поездка", "b");
        assertEquals(List.of("b", "a"), lists.items("Поездка"));
        assertEquals(List.of("Поездка"), lists.names());
    }

    @Test
    public void removingLastMemberOnlyDeletesEmptyCollection() {
        lists.add("X", "one");
        lists.add("Y", "one");
        lists.remove("X", "one");
        assertEquals(List.of("Y"), lists.names());
    }

    @Test
    public void forgettingVideoPrunesItAcrossPlaylists() {
        lists.add("X", "one");
        lists.add("X", "two");
        lists.add("Y", "one");
        lists.forget("one");
        assertEquals(List.of("two"), lists.items("X"));
        assertEquals(List.of("X"), lists.names());
    }

    @Test
    public void emptyNameIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> lists.add("  ", "one"));
    }
}
