package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;

import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class StorageTest {
    private static final Contents NOTHING = new Contents(List.of(), Map.of());
    private final Context context = RuntimeEnvironment.getApplication();
    private Library library;
    private Playlists playlists;
    private Remembered remembered;
    private MediaFiles files;

    private Contents restart() {
        Contents[] loaded = new Contents[1];
        Storage storage = new Storage(context, Runnable::run);
        library = new Library(storage);
        playlists = new Playlists(storage, uri -> library.get(uri) != null);
        remembered = new Remembered(storage);
        files = new MediaFiles(storage, () -> 7);
        library.listen(files);
        storage.loadChoices(remembered::load);
        storage.loadMedia(saved -> files.load(saved.files(), saved.folders(), saved.ignored()));
        storage.load(
                contents -> {
                    loaded[0] = contents;
                    playlists.load(contents.playlists());
                    library.load(contents.videos());
                });
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(loaded[0]);
        return loaded[0];
    }

    private SharedPreferences legacyVideos() {
        return context.getSharedPreferences("library", 0);
    }

    private SharedPreferences legacyPlaylists() {
        return context.getSharedPreferences("playlists", 0);
    }

    private static JSONArray row(String uri, String title, long time, long length, long... marks)
            throws JSONException {
        JSONArray saved = new JSONArray();
        for (long mark : marks) saved.put(mark);
        return new JSONArray().put(uri).put(title).put(time).put(length).put(true).put(saved);
    }

    private static List<String> uris(Contents contents) {
        return contents.videos().stream().map(Video::uri).toList();
    }

    private long count(String table) {
        try (Database database = new Database(context, () -> NOTHING)) {
            return android.database.DatabaseUtils.queryNumEntries(
                    database.getReadableDatabase(), table);
        }
    }

    @Test
    public void reloadsNamesAndLongBookmarksWithoutLoss() {
        restart();
        library.add("content://a/1", "Море \"🌊\" Übergröße");
        library.progress("content://a/1", 4200, 5000000000L);
        library.star("content://a/1");
        library.mark("content://a/1", 4000000000L);
        library.mark("content://a/1", 7);
        library.mark("content://a/1", 8);
        library.mark("content://a/1", 8);
        Video saved = library.get("content://a/1");
        assertEquals(
                new Video(
                        "content://a/1",
                        "Море \"🌊\" Übergröße",
                        4200,
                        5000000000L,
                        true,
                        List.of(7L, 4000000000L),
                        2),
                saved);
        assertEquals(List.of(saved), restart().videos());
    }

    @Test
    public void progressKeepsBookmarksAndMovesVideoToTheEnd() {
        restart();
        for (String uri : List.of("a", "b", "c")) library.add(uri, uri);
        library.mark("a", 5);
        library.progress("a", 100, 1000);
        library.star("b");
        Contents saved = restart();
        assertEquals(List.of("b", "c", "a"), uris(saved));
        assertEquals(List.of(5L), saved.videos().get(2).marks());
    }

    @Test
    public void removingVideoRemovesItsBookmarks() {
        restart();
        library.add("a", "A");
        library.mark("a", 5);
        library.remove("a");
        assertEquals(List.of(), restart().videos());
        assertEquals(0, count("marks"));
    }

    @Test
    public void playlistsKeepNamesAndOrder() {
        restart();
        for (String uri : List.of("a", "b", "c")) library.add(uri, uri);
        for (String uri : List.of("c", "a", "b")) playlists.add("Поездка", uri);
        playlists.add("Größe", "a");
        playlists.remove("Поездка", "a");
        playlists.add("Поездка", "a");
        playlists.remove("Größe", "a");
        assertEquals(Map.of("Поездка", List.of("c", "b", "a")), restart().playlists());
        assertEquals(1, count("playlists"));
    }

    @Test
    public void takesOverLegacyVideosAndPlaylistsOnce() throws Exception {
        String videos =
                new JSONArray()
                        .put(row("b", "Б", 0, 0))
                        .put(row("a", "Ä", 4200, 5000000000L, 7, 4000000000L))
                        .toString();
        legacyVideos().edit().putString("videos", videos).commit();
        legacyPlaylists()
                .edit()
                .putString("Поездка", "[\"a\",\"b\"]")
                .putString("Y", "[\"gone\",\"b\"]")
                .commit();

        Contents imported = restart();
        assertEquals(
                List.of(
                        new Video("b", "Б", 0, 0, true, List.of(), 1),
                        new Video("a", "Ä", 4200, 5000000000L, true, List.of(7L, 4000000000L), 2)),
                imported.videos());
        assertEquals(List.of("a", "b"), playlists.items("Поездка"));
        assertEquals(List.of("b"), playlists.items("Y"));
        assertTrue(new LegacyData(context).imported());
        assertEquals(videos, legacyVideos().getString("videos", null));
        assertEquals(2, legacyPlaylists().getAll().size());

        library.remove("a");
        assertEquals(List.of("b"), uris(restart()));
    }

    @Test
    public void startsEmptyWithoutLegacyData() {
        assertEquals(NOTHING, restart());
        assertTrue(new LegacyData(context).imported());
    }

    @Test
    public void damagedLegacyJsonIsKeptAndDoesNotPreventStart() {
        legacyVideos().edit().putString("videos", "[[\"a\",\"A\",").commit();
        legacyPlaylists().edit().putString("X", "nope").putInt("Y", 3).commit();
        assertEquals(NOTHING, restart());
        assertEquals("[[\"a\",\"A\",", legacyVideos().getString("videos", null));
        assertEquals("nope", legacyPlaylists().getString("X", null));
        library.add("b", "B");
        assertEquals(List.of("b"), uris(restart()));
    }

    @Test
    public void damagedLegacyRowsDoNotAffectOthers() throws Exception {
        JSONArray rows =
                new JSONArray()
                        .put(row("a", "A", 1, 2))
                        .put("broken")
                        .put(JSONObject.NULL)
                        .put(new JSONArray().put("x"))
                        .put(new JSONArray().put(JSONObject.NULL).put("title"))
                        .put(new JSONArray().put("short").put("Short").put(5))
                        .put(row("b", "B", 3, 4, 9));
        rows.getJSONArray(6).getJSONArray(5).put("bad").put(10);
        legacyVideos().edit().putString("videos", rows.toString()).commit();
        legacyPlaylists()
                .edit()
                .putString("X", "[\"b\",null,\"a\",\"b\"]")
                .putString("Z", "[")
                .commit();
        Contents imported = restart();
        assertEquals(List.of("a", "short", "b"), uris(imported));
        assertEquals(5, imported.videos().get(1).position());
        assertEquals(List.of(9L, 10L), imported.videos().get(2).marks());
        assertEquals(Map.of("X", List.of("b", "a")), imported.playlists());
    }

    @Test
    public void interruptedImportIsRepeatedWithoutDuplicates() throws Exception {
        legacyVideos()
                .edit()
                .putString(
                        "videos",
                        new JSONArray()
                                .put(row("a", "A", 1, 2, 3))
                                .put(row("b", "B", 0, 0))
                                .toString())
                .commit();
        Contents complete = new LegacyData(context).read();
        List<Video> broken = new ArrayList<>(complete.videos());
        broken.add(new Video("c", null, 0, 0, false, List.of(), 3));
        try (Database interrupted =
                new Database(context, () -> new Contents(broken, complete.playlists()))) {
            assertThrows(RuntimeException.class, interrupted::read);
        }
        assertFalse(new LegacyData(context).imported());
        assertEquals(complete, restart());
        assertEquals(complete, restart());
        assertEquals(1, count("marks"));
    }

    @Test
    public void failedImportStillShowsLegacyVideos() throws Exception {
        legacyVideos()
                .edit()
                .putString("videos", new JSONArray().put(row("a", "A", 1, 2)).toString())
                .commit();
        File file = context.getDatabasePath("kadr.db");
        assertTrue(file.mkdirs());
        assertEquals(List.of("a"), uris(restart()));
        library.add("b", "B");
        assertFalse(new LegacyData(context).imported());
        assertTrue(file.delete());
        assertEquals(List.of("a"), uris(restart()));
    }

    @Test
    public void unreadableDatabaseIsNeverOverwritten() {
        restart();
        library.add("a", "A");
        library.progress("a", 500, 1000);
        setVersion(99);
        assertEquals(NOTHING, restart());
        library.add("a", "Again");
        library.remove("a");
        setVersion(Database.VERSION);
        assertEquals(500, restart().videos().get(0).position());
    }

    private void setVersion(int version) {
        try (SQLiteDatabase raw =
                SQLiteDatabase.openDatabase(
                        context.getDatabasePath("kadr.db").getPath(),
                        null,
                        SQLiteDatabase.OPEN_READWRITE)) {
            raw.setVersion(version);
        }
    }

    /** Takes back step 8. */
    private static void dropFilms(SQLiteDatabase raw) {
        for (String table :
                List.of("sides", "links", "episodes", "works", "captions", "caption_choices", "history"))
            raw.execSQL("DROP TABLE " + table);
    }

    /** What version 6 has added. */
    @Test
    public void versionSixGainsServersAndDownloads() {
        restart();
        library.add("a", "A");
        try (SQLiteDatabase raw =
                SQLiteDatabase.openDatabase(
                        context.getDatabasePath("kadr.db").getPath(),
                        null,
                        SQLiteDatabase.OPEN_READWRITE)) {
            dropNetwork(raw);
            dropFilms(raw);
            raw.setVersion(6);
        }
        assertEquals(List.of("a"), uris(restart()));
        assertEquals(0, count("servers"));
        assertEquals(0, count("downloads"));
    }

    private static void dropNetwork(SQLiteDatabase raw) {
        for (String table : List.of("servers", "server_progress", "downloads"))
            raw.execSQL("DROP TABLE " + table);
    }

    private static List<String> tablesSinceVersionTwo(SQLiteDatabase raw) {
        List<String> result = new ArrayList<>();
        try (var c =
                raw.rawQuery(
                        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT IN"
                                + " ('videos', 'marks', 'playlists', 'playlist_items',"
                                + " 'android_metadata')",
                        null)) {
            while (c.moveToNext()) result.add(c.getString(0));
        }
        return result;
    }

    @Test
    public void versionOneGainsChoicesAndKeepsItsData() {
        restart();
        library.add("a", "A");
        library.mark("a", 5);
        playlists.add("X", "a");
        try (SQLiteDatabase raw =
                SQLiteDatabase.openDatabase(
                        context.getDatabasePath("kadr.db").getPath(),
                        null,
                        SQLiteDatabase.OPEN_READWRITE)) {
            for (String table : tablesSinceVersionTwo(raw)) raw.execSQL("DROP TABLE " + table);
            raw.setVersion(1);
        }
        Contents upgraded = restart();
        assertEquals(List.of("a"), uris(upgraded));
        assertEquals(List.of(5L), upgraded.videos().get(0).marks());
        assertEquals(Map.of("X", List.of("a")), upgraded.playlists());
        VideoChoices choices = new VideoChoices(2, Track.NONE, 150, -50, Aspect.RATIO_235_1, 1.25f);
        remembered.put("a", choices);
        restart();
        assertEquals(choices, remembered.get("a"));
    }

    @Test
    public void choicesAreReplacedAndRemovedWithTheirVideo() {
        restart();
        library.add("a", "A");
        library.add("b", "B");
        remembered.put("a", new VideoChoices(null, null, 0, 0, null, 2f));
        remembered.put("a", new VideoChoices(1, null, 0, 0, null, null));
        remembered.put("b", new VideoChoices(3, null, 0, 0, null, null));
        remembered.put("unknown", new VideoChoices(4, null, 0, 0, null, null));
        assertEquals(2, count("choices"));
        library.progress("a", 10, 100);
        restart();
        assertEquals(new VideoChoices(1, null, 0, 0, null, null), remembered.get("a"));
        library.remove("a");
        assertEquals(1, count("choices"));
        remembered.forgetAll();
        assertEquals(0, count("choices"));
        restart();
        assertEquals(VideoChoices.NONE, remembered.get("b"));
    }

    @Test
    public void failedWriteDoesNotCrashOrLeakTheAddress() {
        restart();
        try (SQLiteDatabase raw =
                SQLiteDatabase.openDatabase(
                        context.getDatabasePath("kadr.db").getPath(),
                        null,
                        SQLiteDatabase.OPEN_READWRITE)) {
            raw.execSQL("DROP TABLE videos");
        }
        org.robolectric.shadows.ShadowLog.clear();
        library.add("https://host/secret", "Film");
        library.progress("https://host/secret", 1, 10);
        assertEquals(1, library.get("https://host/secret").position());
        var logs = org.robolectric.shadows.ShadowLog.getLogsForTag("Kadr");
        assertFalse(logs.isEmpty());
        for (var log : logs) {
            assertFalse(log.msg, log.msg.contains("secret"));
            assertNull(log.throwable);
        }
    }

    @Test
    public void importsFiftyThousandVideosInOrder() {
        restart();
        Map<String, String> found = new LinkedHashMap<>();
        for (int i = 0; i < 50000; i++) found.put("content://video/" + i, "Серия " + i);
        library.addAll(found);
        List<Video> saved = restart().videos();
        assertEquals(50000, saved.size());
        assertEquals("content://video/0", saved.get(0).uri());
        assertEquals("content://video/49999", saved.get(49999).uri());
        assertEquals(1, library.list("серия 49999", false).size());
    }

    private static final MediaFolder FOLDER =
            new MediaFolder("content://docs/tree/primary%3AFilme", "Filme", true);

    private static FolderScan scan(String... names) {
        List<FolderScan.Item> items = new ArrayList<>();
        for (String name : names)
            items.add(new FolderScan.Item(FOLDER.uri() + "/document/" + name, name, "Серии/1"));
        return new FolderScan(FOLDER, items, true);
    }

    @Test
    public void foldersAndFilesSurviveRestart() {
        restart();
        files.welcome(FOLDER);
        files.scanned(scan("a", "b", "c"), library);
        String a = FOLDER.uri() + "/document/a", b = FOLDER.uri() + "/document/b";
        files.examined(a, 1920, 1080);
        library.length(a, 90000);
        library.progress(a, 90000, 90000);
        library.remove(b);
        files.scanned(scan("a", "b"), library);
        restart();
        assertEquals(List.of(FOLDER), files.folders());
        assertEquals(
                new MediaFile(7, FOLDER.uri(), "Серии/1", 1920, 1080, false, true), files.get(a));
        assertTrue(files.get(FOLDER.uri() + "/document/c").missing());
        assertEquals(90000, library.get(a).duration());
        assertEquals(0, files.scanned(scan("a", "b"), library));
        assertEquals(1, count("ignored"));
        files.leave(FOLDER.uri());
        assertEquals(0, count("ignored"));
        restart();
        assertEquals(List.of(), files.folders());
        assertEquals("", files.get(a).folder());
        assertEquals(1920, files.get(a).width());
    }

    @Test
    public void foldersImportedByOlderVersionsAreRecognized() {
        restart();
        String inside = "content://docs/tree/primary%3AFilme/document/primary%3AFilme%2Fa.mkv";
        library.add(inside, "a.mkv");
        library.add("content://docs/document/primary%3Ab.mkv", "b.mkv");
        library.add("https://host/tree/x/document/y", "c");
        try (SQLiteDatabase raw =
                SQLiteDatabase.openDatabase(
                        context.getDatabasePath("kadr.db").getPath(),
                        null,
                        SQLiteDatabase.OPEN_READWRITE)) {
            for (String table : tablesSinceVersionTwo(raw)) raw.execSQL("DROP TABLE " + table);
            raw.setVersion(1);
        }
        assertEquals(3, restart().videos().size());
        assertEquals(
                List.of(new MediaFolder("content://docs/tree/primary%3AFilme", "", true)),
                files.folders());
        assertEquals(Set.of(inside), files.in("content://docs/tree/primary%3AFilme"));
    }

    @Test
    public void versionSevenGainsTablesForFilmsAndKeepsItsData() {
        restart();
        library.add("content://a/1", "A");
        SQLiteDatabase db = context.openOrCreateDatabase("kadr.db", 0, null);
        dropFilms(db);
        db.setVersion(7);
        db.close();
        assertEquals(List.of("content://a/1"), uris(restart()));
        assertEquals(0, count("works"));
        assertEquals(0, count("links"));
        assertEquals(0, count("sides"));
    }

    @Test
    public void olderVersionsGainMarksPerSeries() {
        restart();
        library.add("a", "A");
        remembered.put("a", new VideoChoices(1, null, 0, 0, null, null));
        try (SQLiteDatabase raw =
                SQLiteDatabase.openDatabase(
                        context.getDatabasePath("kadr.db").getPath(),
                        null,
                        SQLiteDatabase.OPEN_READWRITE)) {
            // Later steps also change older tables, so go back to before all of them.
            for (String table : tablesSinceVersionTwo(raw))
                if (!table.equals("choices")) raw.execSQL("DROP TABLE " + table);
            raw.setVersion(2);
        }
        assertEquals(List.of("a"), uris(restart()));
        assertEquals(new VideoChoices(1, null, 0, 0, null, null), remembered.get("a"));
        SeriesMarks.Marks marks = SeriesMarks.NONE.withIntro(1000, 60_000).withCredits(30_000);
        seriesMarks().put("folder\nshow", marks);
        assertEquals(marks, seriesMarks().get("folder\nshow"));
        seriesMarks().put("folder\nshow", SeriesMarks.NONE);
        assertEquals(SeriesMarks.NONE, seriesMarks().get("folder\nshow"));
        assertEquals(0, count("series_marks"));
    }

    private SeriesMarks seriesMarks() {
        Storage storage = new Storage(context, Runnable::run);
        SeriesMarks result = new SeriesMarks(storage);
        storage.loadMarks(result::load);
        storage.load(contents -> {});
        shadowOf(Looper.getMainLooper()).idle();
        return result;
    }
}
