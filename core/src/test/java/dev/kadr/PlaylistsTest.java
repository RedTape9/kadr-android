package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class PlaylistsTest {
    private final MemoryStore store = new MemoryStore();
    private final Set<String> missing = new HashSet<>();
    private final Playlists lists = open();

    private Playlists open() {
        Playlists result = new Playlists(store, uri -> !missing.contains(uri));
        result.load(store.playlists);
        return result;
    }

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

    @Test
    public void everyChangeIsSavedForItsOwnPlaylistOnly() {
        lists.add("X", "one");
        lists.add("X", "two");
        lists.add("Y", "two");
        store.writes.clear();
        lists.add("X", "two");
        lists.forget("one");
        lists.remove("Y", "two");
        assertEquals(List.of("save X [two]", "save Y []"), store.writes);
        assertEquals(List.of("X"), open().names());
        assertEquals(List.of("two"), open().items("X"));
    }

    @Test
    public void videosMissingFromLibraryAreHiddenButNotLost() {
        lists.add("X", "one");
        lists.add("X", "two");
        lists.add("Y", "one");
        missing.add("one");
        assertEquals(List.of("X"), lists.names());
        assertEquals(List.of("two"), lists.items("X"));
        lists.add("X", "three");
        missing.clear();
        assertEquals(List.of("one", "two", "three"), open().items("X"));
        assertEquals(List.of("X", "Y"), open().names());
    }
}
