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
        names.sort(SeriesRules.NATURAL);
        assertEquals(
                List.of("Folge", "Folge 1", "folge 2", "Folge 02b", "Folge 10", "S1E12", "S2E1"),
                names);
        assertTrue(SeriesRules.NATURAL.compare("a99999999999999999999", "a100000000000000000000") < 0);
    }

    @Test
    public void foldersAreReadFromAddresses() {
        assertEquals(SeriesRules.folder(file("A/1.mkv")), SeriesRules.folder(file("A/2.mkv")));
        assertNotEquals(SeriesRules.folder(file("A/1.mkv")), SeriesRules.folder(file("B/1.mkv")));
        assertEquals("", SeriesRules.folder("content://media/video/17"));
        assertEquals("", SeriesRules.folder("content://x/document/%E0%A4%A"));
        assertEquals("", SeriesRules.folder("https://a.example/live/1.ts"));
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
        assertEquals(episodes, SeriesRules.queue(List.of(second), second, library));
        assertEquals(
                episodes, SeriesRules.queue(new ArrayList<>(library.keySet()), second, library));
        String alone = file("Film.mkv");
        assertEquals(
                "nothing else in that folder",
                List.of(second, alone),
                SeriesRules.queue(List.of(second, alone), alone, library));
        assertEquals(
                List.of("https://a.example/1"),
                SeriesRules.queue(List.of("https://a.example/1"), "https://a.example/1", library));
    }

    @Test
    public void episodesShareOneKeyPerSeries() {
        String one = SeriesRules.key(file("X/Show.S01E01.Pilot.mkv"), "Show.S01E01.Pilot.mkv");
        assertEquals(one, SeriesRules.key(file("X/Show.S01E02.mkv"), "Show S01E02.mkv"));
        assertNotEquals(one, SeriesRules.key(file("X/Else.S01E02.mkv"), "Else.S01E02.mkv"));
        assertEquals(
                SeriesRules.key(file("Y/01 Start.mkv"), "01 Start.mkv"),
                SeriesRules.key(file("Y/02 End.mkv"), "02 End.mkv"));
        assertNotEquals(
                SeriesRules.key("content://media/1", "Film"), SeriesRules.key("content://media/2", "Movie"));
        assertNotEquals(
                SeriesRules.key("content://media/1", "1.mp4"), SeriesRules.key("content://media/2", "2.mp4"));
        assertEquals(
                SeriesRules.key("content://media/1", "Show 1x01.mkv"),
                SeriesRules.key("content://media/2", "Show 1x02.mkv"));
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

    @Test
    public void marksTravelWithBackups() throws Exception {
        SeriesMarks marks = new SeriesMarks((key, value) -> {});
        SeriesMarks.Marks own = SeriesMarks.NONE.withIntro(-1, 60_000).withCredits(5000);
        marks.put("content://a\nshow", own);
        marks.put("cleared", SeriesMarks.NONE);
        marks.put("https://host/film?key=1", own);
        var parts = List.<BackupPart>of(new SeriesMarksBackup(marks));
        String file = Backup.collect(parts, 1).write(null);
        assertFalse("addresses may hold a login", file.contains("key=1"));
        SeriesMarks other = new SeriesMarks((key, value) -> {});
        SeriesMarks.Marks present = SeriesMarks.NONE.withCredits(9);
        other.put("content://b", present);
        var part = new SeriesMarksBackup(other);
        Backup backup = Backup.read(file);
        assertEquals(1, backup.count(part));
        backup.restore(part, false);
        assertEquals(own, other.get("content://a\nshow"));
        assertEquals(present, other.get("content://b"));
        backup.restore(part, true);
        assertEquals(SeriesMarks.NONE, other.get("content://b"));
        part.restore(Map.of("x", "rubbish", "y", List.of(1L)), 7L, false);
        assertEquals(SeriesMarks.NONE, other.get("x"));
    }

    @Test
    public void settingsOfThePlayerTravelToo() {
        Map<String, String> saved = new HashMap<>(), restored = new HashMap<>();
        Settings settings = new Settings(new MemorySettings(saved));
        new DeviceDelays(settings).set("JBL Flip: 5 ü", 180);
        EqualizerProfiles profiles = new EqualizerProfiles(settings);
        for (int i = 0; i < EqualizerProfiles.MOST; i++)
            profiles.save("A name as long as it may get, number " + i, Equalizer.flat().withBand(1, -12.5f));
        Object data = new SettingsBackup(settings, () -> saved).save();
        Settings other = new Settings(new MemorySettings(restored));
        new SettingsBackup(other, () -> restored).restore(data, null, false);
        assertEquals(180, new DeviceDelays(other).get("JBL Flip: 5 ü"));
        assertEquals(EqualizerProfiles.MOST, new EqualizerProfiles(other).all().size());
    }
}
