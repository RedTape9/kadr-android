package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;
import java.util.stream.Collectors;

public class HistoryTest {
    private static final long MINUTE = 60_000, HOUR = 60 * MINUTE;
    private final MemoryStore store = new MemoryStore();
    private final Library library = store.open();
    private final Map<Long, History.Entry> saved = new TreeMap<>();
    private long now = 1000 * HOUR;
    private final History history =
            new History(
                    new History.Store() {
                        public void saveEntry(History.Entry entry) {
                            saved.put(entry.id(), entry);
                        }

                        public void deleteEntry(long id) {
                            saved.remove(id);
                        }

                        public void clearHistory() {
                            saved.clear();
                        }
                    },
                    () -> now,
                    uri -> library.get(uri).title());

    public HistoryTest() {
        library.listen(history);
        library.add("a", "Film A");
        library.add("b", "Film B");
    }

    private void watch(String uri, long from, long to) {
        for (long time = from; time <= to; time += 10_000, now += 10_000)
            library.progress(uri, time, HOUR);
    }

    private List<String> names() {
        return history.entries().stream().map(History.Entry::name).collect(Collectors.toList());
    }

    @Test
    public void oneSittingIsOneEntry() {
        watch("a", 10_000, MINUTE);
        now += HOUR;
        watch("a", MINUTE, 2 * MINUTE);
        assertEquals(1, history.entries().size());
        History.Entry entry = history.entries().get(0);
        assertEquals("Film A", entry.title());
        assertEquals(1000 * HOUR, entry.started());
        assertEquals(2 * MINUTE, entry.position());
        assertEquals("Without the break", 110_000, entry.watched());
        now += 5 * HOUR;
        watch("a", 3 * MINUTE, 3 * MINUTE);
        assertEquals("Another evening", 2, history.entries().size());
        assertEquals(110_000, history.watched(0));
    }

    @Test
    public void watchingAgainAfterTheEndIsANewEntry() {
        library.progress("a", HOUR, HOUR);
        assertTrue(history.last("a").finished());
        watch("b", 10_000, 10_000);
        watch("a", 10_000, 10_000);
        assertEquals(List.of("a", "b", "a"), names());
        library.progress("a", 0, HOUR);
        assertEquals("Starting over is no watching", 3, history.entries().size());
        library.resume("b", 77);
        assertEquals(3, history.entries().size());
        assertEquals(77, library.get("b").position());
    }

    @Test
    public void entriesCanBeRemovedOneByOneOrAllAtOnce() {
        library.progress("a", HOUR, HOUR);
        library.progress("a", 1, HOUR);
        library.progress("b", 1, HOUR);
        history.remove(history.last("a").id());
        assertTrue(history.last("a").finished());
        assertEquals(2, saved.size());
        library.remove("a");
        assertEquals(List.of("b"), names());
        history.clear();
        assertEquals(0, saved.size());
        assertNull(history.last("b"));
        watch("b", 10_000, 10_000);
        assertEquals(1, saved.size());
    }

    @Test
    public void incognitoLeavesNoTrace() {
        watch("a", 10_000, MINUTE);
        store.writes.clear();
        int entries = saved.size();
        library.quiet(true);
        library.visit(Map.of("secret", "Secret"));
        assertEquals("It can be played", "Secret", library.get("secret").title());
        library.progress("secret", 5, 10);
        library.progress("a", 30 * MINUTE, HOUR);
        library.length("secret", 5);
        assertEquals(List.of(), store.writes);
        assertEquals(entries, saved.size());
        assertEquals(MINUTE, library.get("a").position());
        assertTrue(library.list("", false).stream().noneMatch(v -> v.uri().equals("secret")));
        library.remove("secret");
        assertNull(library.get("secret"));
        assertEquals(List.of(), store.writes);
    }

    @Test
    public void privateVideosNeverEnterTheHistory() {
        library.exclude("private"::equals);
        for (boolean quiet : new boolean[] {true, false}) {
            library.quiet(quiet);
            library.visit(Map.of("private", "P"));
            library.progress("private", 5, 10);
            assertNull(library.get("private"));
        }
        assertEquals(0, saved.size());
    }

    @Test
    public void guestsAreKeptWhenSomebodyWantsThem() {
        library.quiet(true);
        library.visit(Map.of("x", "X", "y", "Y", "z", "Z"));
        library.star("x");
        library.add("y", "Y");
        library.quiet(false);
        library.progress("z", 5, 10);
        Set<String> listed = library.list("", false).stream().map(Video::uri).collect(Collectors.toSet());
        assertTrue(listed.containsAll(List.of("x", "y", "z")));
        assertTrue(store.videos.keySet().containsAll(List.of("x", "y", "z")));
        assertTrue(library.get("x").favorite());
    }
}
