package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class LibraryTest {
    private List<Video> disk = new ArrayList<>();
    private final Library.Store store =
            new Library.Store() {
                public List<Video> read() {
                    return new ArrayList<>(disk);
                }

                public void save(List<Video> items) {
                    disk = new ArrayList<>(items);
                }
            };
    private final Library library = new Library(store);

    @Test
    public void reimportKeepsProgressAndFavoriteAcrossRestarts() {
        library.add("a", "Film");
        library.progress("a", 16000, 60000);
        library.star("a");
        library.add("a", "Film");
        assertEquals(
                List.of(new Video("a", "Film", 16000, 60000, true, List.of())),
                new Library(store).list("", false));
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
        assertEquals("b", new Library(store).list("", false).get(0).uri());
    }

    @Test
    public void marksAreSortedUniqueAndRemovable() {
        library.add("a", "A");
        library.mark("a", 12000);
        library.mark("a", 3000);
        assertEquals(List.of(3000L, 12000L), new Library(store).get("a").marks());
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
}
