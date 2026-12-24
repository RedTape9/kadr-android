package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.FolderScan.Item;

import org.junit.*;

import java.util.*;

public class MediaFilesTest {
    private static final MediaFolder MOVIES = new MediaFolder("tree:1", "Movies", true);
    private final Saved saved = new Saved();
    private final Library library = new MemoryStore().open();
    private long now = 100;
    private final MediaFiles files = new MediaFiles(saved, () -> now);

    private static final class Saved implements MediaFiles.Store {
        final Map<String, MediaFile> files = new HashMap<>();
        final List<String> folders = new ArrayList<>();
        final Map<String, String> ignored = new HashMap<>();
        int writes;

        public void saveFiles(Map<String, MediaFile> changed) {
            writes++;
            files.putAll(changed);
        }

        public void saveFolder(MediaFolder folder) {
            folders.remove(folder.uri());
            folders.add(folder.uri());
        }

        public void deleteFolder(String uri) {
            folders.remove(uri);
            ignored.values().removeIf(uri::equals);
        }

        public void ignore(String uri, String folder) {
            ignored.put(uri, folder);
        }

        public void clearIgnored(String folder) {
            ignored.values().removeIf(folder::equals);
        }
    }

    @Before
    public void listen() {
        library.listen(files);
        files.welcome(MOVIES);
    }

    private static FolderScan scan(boolean complete, String... uris) {
        return new FolderScan(
                MOVIES,
                Arrays.stream(uris).map(uri -> new Item(uri, "Film " + uri, "Serie/S1")).toList(),
                complete);
    }

    @Test
    public void newFilesAreAddedOnceWithTimeAndPlace() {
        assertEquals(2, files.scanned(scan(true, "a", "b"), library));
        assertEquals(
                new MediaFile(100, "tree:1", "Serie/S1", 0, 0, false, false), files.get("a"));
        assertEquals("Film a", library.get("a").title());
        saved.writes = 0;
        now = 200;
        assertEquals(0, files.scanned(scan(true, "a", "b"), library));
        assertEquals(0, saved.writes);
        assertEquals(1, files.scanned(scan(true, "a", "b", "c"), library));
        assertEquals(200, files.get("c").added());
    }

    @Test
    public void missingFilesAreMarkedAndReturn() {
        files.scanned(scan(true, "a", "b"), library);
        files.scanned(scan(true, "a"), library);
        assertTrue(files.get("b").missing());
        assertNotNull(library.get("b"));
        assertFalse(files.get("a").missing());
        files.scanned(scan(true, "a", "b"), library);
        assertFalse(saved.files.get("b").missing());
    }

    @Test
    public void incompleteScanProvesNothing() {
        files.scanned(scan(true, "a", "b"), library);
        files.scanned(scan(false, "a"), library);
        assertFalse(files.get("b").missing());
    }

    @Test
    public void unavailableFolderHidesAllItsVideos() {
        files.scanned(scan(true, "a"), library);
        library.add("other", "Other");
        files.scanned(FolderScan.unavailable(MOVIES), library);
        assertTrue(files.get("a").missing());
        assertFalse(files.get("other").missing());
        assertFalse(files.folder("tree:1").available());
    }

    @Test
    public void removedVideosStayAwayUntilTheFolderIsAddedAgain() {
        files.scanned(scan(true, "a", "b"), library);
        library.remove("a");
        assertEquals(Map.of("a", "tree:1"), saved.ignored);
        assertEquals(0, files.scanned(scan(true, "a", "b"), library));
        assertNull(library.get("a"));
        files.welcome(MOVIES);
        assertEquals(1, files.scanned(scan(true, "a", "b"), library));
    }

    @Test
    public void leftFolderIsNotScannedIntoTheLibrary() {
        files.leave("tree:1");
        assertEquals(0, files.scanned(scan(true, "a"), library));
        assertNull(library.get("a"));
        assertEquals(List.of(), files.folders());
    }

    @Test
    public void watchedAfterPlayingToTheEnd() {
        library.add("a", "A");
        library.progress("a", 5000, 60000);
        assertFalse(files.get("a").watched());
        library.progress("a", 59500, 60000);
        assertTrue(saved.files.get("a").watched());
    }

    @Test
    public void knownStateSurvivesRestart() {
        files.scanned(scan(true, "a", "b"), library);
        library.remove("b");
        files.examined("a", 1920, 800);
        MediaFiles restarted = new MediaFiles(saved, () -> now);
        restarted.load(saved.files, List.of(MOVIES), saved.ignored);
        assertEquals(files.get("a"), restarted.get("a"));
        assertEquals(0, restarted.scanned(scan(true, "a", "b"), library));
    }
}
