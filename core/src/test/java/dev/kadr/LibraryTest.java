package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class LibraryTest {
    private final MemoryStore store = new MemoryStore();
    private final Library library = store.open();

    @Test
    public void reimportKeepsProgressAndFavoriteAcrossRestarts() {
        library.add("a", "Film");
        library.progress("a", 16000, 60000);
        library.star("a");
        library.add("a", "Film");
        assertEquals(
                List.of(new Video("a", "Film", 16000, 60000, true, List.of(), 2)),
                store.open().list("", false));
    }

    @Test
    public void searchesRussianTitlesAndFiltersFavorites() {
        library.add("a", "МОРЕ");
        library.add("b", "море 2");
        library.star("a");
        assertEquals(
                "a",
                library.list("  моР ", true).stream().map(Video::uri).reduce("", String::concat));
    }

    @Test
    public void recentFirstAndForgetWithoutDeletingOtherItems() {
        library.add("a", "A");
        library.add("b", "B");
        library.progress("a", 4000, 10000);
        assertEquals(List.of("a", "b"), library.list("", false).stream().map(Video::uri).toList());
        library.remove("a");
        assertEquals("b", store.open().list("", false).get(0).uri());
    }

    @Test
    public void marksAreSortedUniqueAndRemovable() {
        library.add("a", "A");
        library.mark("a", 12000);
        library.mark("a", 3000);
        assertEquals(List.of(3000L, 12000L), store.open().get("a").marks());
        library.mark("a", 3000);
        assertEquals(List.of(12000L), library.get("a").marks());
    }

    @Test
    public void finishedFileRestartsAndUnknownLengthDoesNotDiscardPosition() {
        library.add("a", "A");
        library.progress("a", 30000, 0);
        assertEquals(30000, library.get("a").position());
        library.progress("a", 59900, 60000);
        assertEquals(0, library.get("a").position());
    }

    @Test
    public void videoExtensionsDoNotDependOnMimeOrCase() {
        for (String ext :
                "MP4 mkv AVI webm flv m4v mov 3gp mpg mpeg m2ts ts vob wmv ogv divx asf 3g2 mts f4v rmvb"
                        .split(" "))
            assertTrue(ext, Library.isVideo("A." + ext, "application/octet-stream"));
        assertTrue(Library.isVideo("unknown", "video/hevc"));
        assertFalse(Library.isVideo("film.mp4.exe", "application/octet-stream"));
    }

    @Test
    public void onlyNetworkPlaybackProtocolsAreAcceptedAsLinks() {
        assertTrue(Library.stream("https://example.org/a.m3u8?x=1"));
        assertTrue(Library.stream("rtsp://192.168.1.1:8080/a"));
        for (String url :
                List.of("file:///data", "content://a/b", "https:", "https://u:p@host/a", "bad"))
            assertFalse(Library.stream(url));
    }

    private static List<String> uris(Library library) {
        return library.list("", false).stream().map(Video::uri).toList();
    }

    @Test
    public void savingProgressWritesOnlyTheAffectedVideo() {
        library.addAll(Map.of("a", "A", "b", "B", "c", "C"));
        store.writes.clear();
        library.progress("b", 4000, 10000);
        assertEquals(List.of("upsert [b]"), store.writes);
    }

    @Test
    public void importIsOneWriteWithoutKnownVideos() {
        library.add("a", "A");
        store.writes.clear();
        Map<String, String> found = new LinkedHashMap<>();
        for (String uri : List.of("a", "b", "c")) found.put(uri, uri);
        library.addAll(found);
        library.addAll(found);
        assertEquals(List.of("upsert [b, c]"), store.writes);
    }

    @Test
    public void starringKeepsThePlaceInRecentVideosAcrossRestarts() {
        for (String uri : List.of("a", "b", "c")) library.add(uri, uri);
        library.progress("a", 1, 10);
        library.star("b");
        assertEquals(List.of("a", "c", "b"), uris(library));
        assertEquals(List.of("a", "c", "b"), uris(store.open()));
    }

    @Test
    public void videosAddedAfterRestartAreMostRecent() {
        library.add("a", "A");
        library.progress("a", 1, 10);
        store.open().add("b", "B");
        assertEquals(List.of("b", "a"), uris(store.open()));
    }

    @Test
    public void changingUnknownVideoDoesNothing() {
        library.star("gone");
        library.mark("gone", 1);
        library.progress("gone", 1, 10);
        library.remove("gone");
        assertEquals(List.of(), uris(library));
    }

    @Test
    public void changesBeforeLoadingKeepSavedStateAndOrder() {
        library.add("a", "Film");
        library.progress("a", 16000, 60000);
        library.add("b", "B");
        store.writes.clear();
        Library restarted = new Library(store);
        restarted.add("a", "Other title");
        restarted.add("c", "C");
        restarted.progress("b", 5, 10);
        assertFalse(restarted.ready());
        assertEquals(List.of(), store.writes);
        restarted.load(store.contents());
        assertTrue(restarted.ready());
        assertEquals(List.of("b", "c", "a"), uris(restarted));
        assertEquals(16000, restarted.get("a").position());
        assertEquals("Film", restarted.get("a").title());
        assertEquals(List.of("upsert [c]", "upsert [b]"), store.writes);
    }

    @Test
    public void readyCallbacksRunOnceInOrderAndImmediatelyAfterLoading() {
        List<String> calls = new ArrayList<>();
        Library restarted = new Library(store);
        restarted.whenReady(() -> calls.add("first"));
        restarted.whenReady(() -> calls.add("second"));
        assertEquals(List.of(), calls);
        restarted.load(List.of());
        restarted.whenReady(() -> calls.add("third"));
        assertEquals(List.of("first", "second", "third"), calls);
    }

    @Test
    public void searchesFiftyThousandVideosWithinTheBudget() {
        Map<String, String> found = new LinkedHashMap<>();
        for (int i = 0; i < 50000; i++) found.put("content://video/" + i, "Сезон Серия № " + i);
        library.addAll(found);
        long best = Long.MAX_VALUE;
        for (int run = 0; run < 10; run++) {
            long start = System.nanoTime();
            assertEquals(1, library.list("СЕРИЯ № 49999", false).size());
            best = Math.min(best, System.nanoTime() - start);
        }
        assertTrue(best / 1000000 + " ms", best < 100000000);
    }
}
