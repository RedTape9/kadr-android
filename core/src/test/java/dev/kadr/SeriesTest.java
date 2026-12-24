package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class SeriesTest {
    private static final String TREE =
            "content://com.android.externalstorage.documents/tree/primary%3AFilme/document/";

    private static String file(String path) {
        return TREE + ("primary:Filme/" + path).replace(":", "%3A").replace("/", "%2F");
    }

    @Test
    public void numbersInNamesCountAsNumbers() {
        List<String> names =
                new ArrayList<>(
                        List.of("Folge 10", "folge 2", "Folge 1", "Folge 02b", "Folge", "S2E1", "S1E12"));
        names.sort(Series.NATURAL);
        assertEquals(
                List.of("Folge", "Folge 1", "folge 2", "Folge 02b", "Folge 10", "S1E12", "S2E1"),
                names);
        assertTrue(Series.NATURAL.compare("a99999999999999999999", "a100000000000000000000") < 0);
    }

    @Test
    public void foldersAreReadFromAddresses() {
        assertEquals(Series.folder(file("A/1.mkv")), Series.folder(file("A/2.mkv")));
        assertNotEquals(Series.folder(file("A/1.mkv")), Series.folder(file("B/1.mkv")));
        assertEquals("", Series.folder("content://media/video/17"));
        assertEquals("", Series.folder("content://x/document/%E0%A4%A"));
        assertEquals("", Series.folder("https://a.example/live/1.ts"));
    }

    @Test
    public void episodesOfTheFolderAreQueuedInOrder() {
        Map<String, String> library = new LinkedHashMap<>();
        for (String name : List.of("Show 10.mkv", "Show 2.mkv", "Show 1.mkv"))
            library.put(file("Show/" + name), name);
        library.put(file("Other/Film.mkv"), "Film.mkv");
        library.put(file("Film.mkv"), "Film.mkv");
        String second = file("Show/Show 2.mkv");
        List<String> episodes =
                List.of(file("Show/Show 1.mkv"), second, file("Show/Show 10.mkv"));
        assertEquals(episodes, Series.queue(List.of(second), second, library));
        assertEquals(
                episodes, Series.queue(new ArrayList<>(library.keySet()), second, library));
        String alone = file("Film.mkv");
        assertEquals(
                "nothing else in that folder",
                List.of(second, alone),
                Series.queue(List.of(second, alone), alone, library));
        assertEquals(
                List.of("https://a.example/1"),
                Series.queue(List.of("https://a.example/1"), "https://a.example/1", library));
    }

    @Test
    public void episodesShareOneKeyPerSeries() {
        String one = Series.key(file("X/Show.S01E01.Pilot.mkv"), "Show.S01E01.Pilot.mkv");
        assertEquals(one, Series.key(file("X/Show.S01E02.mkv"), "Show S01E02.mkv"));
        assertNotEquals(one, Series.key(file("X/Else.S01E02.mkv"), "Else.S01E02.mkv"));
        assertEquals(
                Series.key(file("Y/01 Start.mkv"), "01 Start.mkv"),
                Series.key(file("Y/02 End.mkv"), "02 End.mkv"));
        assertNotEquals(
                Series.key("content://media/1", "Film"), Series.key("content://media/2", "Movie"));
        assertNotEquals(
                Series.key("content://media/1", "1.mp4"), Series.key("content://media/2", "2.mp4"));
        assertEquals(
                Series.key("content://media/1", "Show 1x01.mkv"),
                Series.key("content://media/2", "Show 1x02.mkv"));
    }

    @Test
    public void marksAreKeptPerSeries() {
        Map<String, SeriesMarks.Marks> store = new HashMap<>();
        SeriesMarks marks = new SeriesMarks(store::put);
        assertEquals(SeriesMarks.NONE, marks.get("show"));
        marks.put("show", SeriesMarks.NONE.withIntro(5000, 65_000).withCredits(30_000));
        assertEquals(marks.get("show"), store.get("show"));
        SeriesMarks later = new SeriesMarks(store::put);
        later.load(store);
        assertEquals(30_000, later.get("show").credits());
        assertFalse("an intro needs an end", SeriesMarks.NONE.withIntro(5000, 4000).hasIntro());
        assertFalse(SeriesMarks.NONE.withIntro(5000, -1).hasIntro());
        assertTrue("may start right away", SeriesMarks.NONE.withIntro(-1, 40_000).hasIntro());
    }

    @Test
    public void chapterNamesTellWhatTheyAre() {
        for (String name : List.of("Intro", "OPENING", "Opening Credits", "Vorspann", "Заставка", "OP"))
            assertEquals(name, ChapterKind.INTRO, ChapterKind.of(name));
        for (String name : List.of("Credits", "End Credits", "Abspann", "Outro", "Титры", "ED 1"))
            assertEquals(name, ChapterKind.CREDITS, ChapterKind.of(name));
        assertEquals(ChapterKind.RECAP, ChapterKind.of("Recap"));
        for (String name : List.of("", "Chapter 1", "The Operation", "The Ending of Things"))
            assertEquals(name, ChapterKind.STORY, ChapterKind.of(name));
    }
}
