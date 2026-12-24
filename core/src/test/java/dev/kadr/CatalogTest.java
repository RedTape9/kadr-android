package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.Catalog.*;
import dev.kadr.Filter.*;

import org.junit.*;

import java.util.*;

public class CatalogTest {
    private final Library library = new MemoryStore().open();
    private final MediaFiles files = new MediaFiles(new NoFiles(), () -> 1);
    private final Catalog catalog = new Catalog(library, files);

    static final class NoFiles implements MediaFiles.Store {
        public void saveFiles(Map<String, MediaFile> files) {}

        public void saveFolder(MediaFolder folder) {}

        public void deleteFolder(String uri) {}

        public void ignore(String uri, String folder) {}

        public void clearIgnored(String folder) {}
    }

    private static MediaFile file(String folder, String path, int width, boolean watched) {
        return new MediaFile(1, folder, path, width, width / 2, false, watched);
    }

    @Before
    public void fill() {
        for (String uri : List.of("a", "b", "c", "d")) library.add(uri, "Film " + uri);
        library.progress("b", 1000, 20 * 60000);
        library.length("c", 90 * 60000);
        library.length("d", 30 * 60000);
        files.load(
                Map.of(
                        "a", file("", "", 0, false),
                        "b", file("t1", "Serien/Eins", 1280, false),
                        "c", file("t1", "Serien", 3840, true),
                        "d", file("t2", "", 1920, false)),
                List.of(new MediaFolder("t1", "Filme", true), new MediaFolder("t2", "Alt", true)),
                Map.of());
    }

    private static String uris(List<Video> videos) {
        return videos.stream().map(Video::uri).reduce("", String::concat);
    }

    private String find(Filter filter) {
        return uris(catalog.find("", filter, Sort.TITLE, Video::title));
    }

    @Test
    public void filtersByProgressQualityLengthAndFolder() {
        assertEquals("abcd", find(Filter.NONE));
        assertEquals("ad", find(Filter.NONE.with(Progress.UNSEEN)));
        assertEquals("b", find(Filter.NONE.with(Progress.STARTED)));
        assertEquals("c", find(Filter.NONE.with(Progress.FINISHED)));
        assertEquals("b", find(Filter.NONE.with(Quality.HD)));
        assertEquals("d", find(Filter.NONE.with(Quality.FULL_HD)));
        assertEquals("b", find(Filter.NONE.with(Length.UNDER_30)));
        assertEquals("cd", find(Filter.NONE.with(Length.FROM_30)));
        assertEquals("bc", find(Filter.NONE.withFolder("t1")));
        assertEquals("", find(Filter.NONE.withFavorites(true)));
        library.star("d");
        assertEquals("d", find(Filter.NONE.withFavorites(true)));
    }

    @Test
    public void sortsByLengthAndRecency() {
        assertEquals("cdba", uris(catalog.find("", Filter.NONE, Sort.DURATION, Video::title)));
        assertEquals("bdca", uris(catalog.find("film", Filter.NONE, Sort.RECENT, Video::title)));
    }

    @Test
    public void shelvesShowStartedAndNewVideos() {
        assertEquals("b", uris(catalog.started(5)));
        assertEquals("da", uris(catalog.added(5)));
        assertEquals("d", uris(catalog.added(1)));
        files.checked(Map.of("b", true, "d", true));
        assertEquals("", uris(catalog.started(5)));
        assertEquals("a", uris(catalog.added(5)));
    }

    @Test
    public void foldersAreBrowsedLevelByLevel() {
        List<Video> all = catalog.find("", Filter.NONE, Sort.TITLE, Video::title);
        Listing root = catalog.list(Place.ROOT, all);
        assertEquals("a", uris(root.videos()));
        Place films = new Place("t1", ""), series = new Place("t1", "Serien");
        assertEquals(
                List.of(
                        new Directory(new Place("t2", ""), "Alt", 1),
                        new Directory(films, "Filme", 2)),
                root.directories());
        assertEquals(
                List.of(new Directory(series, "Serien", 2)),
                catalog.list(films, all).directories());
        Listing inside = catalog.list(series, all);
        assertEquals("c", uris(inside.videos()));
        Place deepest = inside.directories().get(0).place();
        assertEquals("Eins", catalog.name(deepest));
        assertEquals("b", uris(catalog.list(deepest, all).videos()));
        assertEquals(series, deepest.parent());
        assertEquals(films, series.parent());
        assertEquals(Place.ROOT, films.parent());
    }

    @Test
    public void similarFolderNamesAreNotMixedUp() {
        files.load(
                Map.of("a", file("t1", "Serien 2", 0, false)),
                List.of(),
                Map.of());
        List<Video> all = catalog.find("", Filter.NONE, Sort.TITLE, Video::title);
        assertEquals("c", uris(catalog.list(new Place("t1", "Serien"), all).videos()));
        assertEquals(2, catalog.list(new Place("t1", ""), all).directories().size());
    }

    @Test
    public void filtersSurviveBeingStored() {
        Filter filter =
                new Filter(
                        true, Progress.UNSEEN, Quality.HD, Length.UNDER_30, "content://a/tree/b c");
        assertEquals(filter, Filter.decode(filter.encode()));
        assertEquals(Filter.NONE, Filter.decode(Filter.NONE.encode()));
        for (String bad : Arrays.asList(null, "", "x", "ANY NEVER ANY ANY "))
            assertNull(Filter.decode(bad));
    }
}
