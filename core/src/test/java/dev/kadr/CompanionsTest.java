package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;
import java.util.stream.*;

public class CompanionsTest {
    private static final MediaFolder FOLDER = new MediaFolder("content://f", "F", true);
    private final List<String> writes = new ArrayList<>();
    private final Companions companions =
            new Companions((folder, sides) -> writes.add(folder + " " + sides.size()));

    private static SideFile side(String file) {
        return new SideFile("u:" + file, Companions.last(file), Companions.parent(file));
    }

    private boolean scan(boolean complete, String... files) {
        List<SideFile> sides = Arrays.stream(files).map(CompanionsTest::side).collect(Collectors.toList());
        return companions.scanned(new FolderScan(FOLDER, List.of(), sides, complete));
    }

    private static MediaFile in(String path) {
        return new MediaFile(1, FOLDER.uri(), path, 0, 0, false, false);
    }

    private List<String> subtitles(String title, String path) {
        return companions.subtitles(title, in(path)).stream()
                .map(SideFile::name)
                .collect(Collectors.toList());
    }

    private static String uri(SideFile side) {
        return side == null ? null : side.uri();
    }

    @Test
    public void subtitlesHaveTheNameOfTheVideo() {
        scan(true, "a/Film.srt", "a/film.de.srt", "a/Film 2.srt", "a/Film.forced.en.ass", "a/Filmchen.srt", "a/Subs/Film.fr.srt", "a/Other/Film.srt", "b/Film.srt", "a/Film.jpg");
        assertEquals(
                List.of("Film 2.srt", "Film.forced.en.ass", "Film.fr.srt", "Film.srt", "film.de.srt"),
                subtitles("Film.mkv", "a"));
        assertEquals(List.of("Film 2.srt"), subtitles("Film 2.mkv", "a"));
        assertEquals(List.of(), companions.subtitles("Film.mkv", MediaFile.UNKNOWN));
    }

    @Test
    public void picturesAndDescriptionsOfAFilm() {
        scan(true, "a/Film.nfo", "a/movie.nfo", "a/poster.jpg", "b/X-poster.png", "b/poster.jpg");
        assertEquals("u:a/Film.nfo", uri(companions.description("Film.mkv", in("a"), false)));
        assertEquals("u:a/movie.nfo", uri(companions.description("Other.mkv", in("a"), true)));
        assertNull(companions.description("Other.mkv", in("a"), false));
        assertEquals("u:a/poster.jpg", uri(companions.poster("Film.mkv", in("a"), true)));
        assertNull(companions.poster("Film.mkv", in("a"), false));
        assertEquals("u:b/X-poster.png", uri(companions.poster("X.mkv", in("b"), true)));
    }

    @Test
    public void filesOfASeriesLieAboveItsSeasons() {
        scan(true, "S/Dark/tvshow.nfo", "S/Dark/poster.jpg", "S/Lost/poster.jpg", "poster.jpg");
        assertEquals("u:S/Dark/tvshow.nfo", uri(companions.series(in("S/Dark/Staffel 1"))));
        assertEquals("u:S/Dark/poster.jpg", uri(companions.seriesPoster(in("S/Dark/Staffel 1"))));
        assertEquals("u:S/Lost/poster.jpg", uri(companions.seriesPoster(in("S/Lost/Season 2"))));
        assertEquals("u:S/Lost/poster.jpg", uri(companions.seriesPoster(in("S/Lost"))));
        assertNull(companions.seriesPoster(in("")));
        assertNull(companions.series(in("S/Lost/Season 2")));
    }

    @Test
    public void onlyCompleteChangesAreSaved() {
        assertTrue(scan(true, "a.srt"));
        assertFalse(scan(true, "a.srt"));
        assertFalse(scan(false));
        assertEquals(1, subtitles("a.mkv", "").size());
        assertTrue(scan(true));
        assertEquals(0, subtitles("a.mkv", "").size());
        assertEquals(List.of("content://f 1", "content://f 0"), writes);
    }
}
