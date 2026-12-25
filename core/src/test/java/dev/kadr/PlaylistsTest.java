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

    @Test
    public void playlistsAreRenamedCopiedAndDeleted() {
        MemoryStore store = new MemoryStore();
        Playlists lists = new Playlists(store, uri -> !uri.equals("hidden"));
        lists.put("A", List.of("1", "hidden", "2", "1"));
        assertTrue(lists.rename("A", " B "));
        assertFalse(lists.exists("A"));
        assertEquals(List.of("1", "hidden", "2"), store.playlists.get("B"));
        lists.duplicate("B", "C");
        assertEquals(List.of("1", "hidden", "2"), store.playlists.get("C"));
        assertFalse(lists.rename("B", "C"));
        assertFalse(lists.rename("B", " "));
        assertTrue(lists.rename("B", "B"));
        lists.delete("B");
        assertEquals(java.util.Set.of("C"), store.playlists.keySet());
    }

    @Test
    public void arrangingKeepsHiddenEntriesInPlace() {
        MemoryStore store = new MemoryStore();
        Playlists lists = new Playlists(store, uri -> !uri.equals("hidden"));
        lists.put("A", List.of("1", "hidden", "2", "3"));
        lists.arrange("A", List.of("3", "1", "2"));
        assertEquals(List.of("3", "hidden", "1", "2"), store.playlists.get("A"));
        lists.arrange("A", List.of("1"));
        assertEquals(List.of("3", "1", "2"), lists.items("A"));
    }

    @Test
    public void rulesAreRenamedAndDeleted() {
        java.util.Map<String, Filter> saved = new java.util.HashMap<>();
        SmartPlaylists lists =
                new SmartPlaylists(
                        (name, rule) -> {
                            if (rule == null) saved.remove(name);
                            else saved.put(name, rule);
                        });
        Filter rule = Filter.NONE.with(Filter.Length.UNDER_30).with(Filter.Progress.UNSEEN);
        lists.put(" Kurz ", rule);
        assertTrue(lists.rename("Kurz", "Abends"));
        assertEquals(java.util.Map.of("Abends", rule), saved);
        lists.delete("Abends");
        assertTrue(saved.isEmpty() && lists.names().isEmpty());
    }
}
