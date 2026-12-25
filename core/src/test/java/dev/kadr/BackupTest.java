package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.BackupException.Reason;

import org.junit.Test;

import java.util.*;

public class BackupTest {
    private static final String SECRET = "https://h.example/a.mp4?token=geheim";
    private static final String FILM = "content://docs/tree/x/document/Фильм";

    /** An app with everything that takes part in backups. */
    private static final class App {
        final Map<String, String> saved = new HashMap<>();
        final Settings settings = new Settings(new MemorySettings(saved));
        final MemoryStore store = new MemoryStore();
        final Library library = store.open();
        final MediaFiles files = new MediaFiles(new CatalogTest.NoFiles(), () -> 5);
        final Playlists lists = new Playlists(store, uri -> library.get(uri) != null);
        final SmartPlaylists smart = new SmartPlaylists((name, rule) -> {});
        final Remembered remembered =
                new Remembered(
                        new Remembered.Store() {
                            public void remember(String uri, VideoChoices choices) {}

                            public void forgetChoices() {}
                        });
        final List<BackupPart> parts =
                List.of(
                        new SettingsBackup(settings, () -> saved),
                        new LibraryBackup(library, files, remembered),
                        new PlaylistsBackup(lists, smart));

        App() {
            library.listen(files);
        }

        String save(String password) {
            return Backup.collect(parts, 1234).write(password == null ? null : password.toCharArray());
        }

        void restore(Backup backup, boolean replace) {
            for (BackupPart part : parts) backup.restore(part, replace);
        }

        List<Integer> counts(Backup backup) {
            return parts.stream().map(backup::count).toList();
        }
    }

    private static App filled() {
        App app = new App();
        app.settings.set(Preferences.SKIP, 30);
        app.saved.put("pin_hash", "x");
        MediaFolder folder = new MediaFolder("content://docs/tree/x", "Кино", true);
        app.files.welcome(folder);
        app.files.scanned(
                new FolderScan(
                        folder, List.of(new FolderScan.Item(FILM, "Größe \"1\" 🎬", "A/Б")), true),
                app.library);
        app.library.add(SECRET, "Geheim");
        app.library.progress(FILM, 4200, 100_000);
        app.library.star(FILM);
        app.library.mark(FILM, 7);
        app.library.mark(FILM, 4_000_000_000L);
        app.files.examined(FILM, 1920, 800);
        app.remembered.put(FILM, new VideoChoices(2, -1, 150, 0, Aspect.CROP, 1.25f));
        app.lists.put("Für später", List.of(SECRET, FILM));
        app.smart.put("Neu", Filter.NONE.with(Filter.Length.UNDER_30));
        return app;
    }

    @Test
    public void everythingReturnsOnAnotherDevice() throws Exception {
        App old = filled(), fresh = new App();
        Backup backup = Backup.read(old.save("langes Passwort"));
        assertEquals(1234, backup.created());
        assertTrue(backup.locked());
        assertEquals(List.of(1, 1, 2), fresh.counts(backup));
        backup.unlock("langes Passwort".toCharArray());
        assertFalse(backup.locked());
        assertEquals(List.of(1, 2, 2), fresh.counts(backup));
        fresh.restore(backup, false);
        assertEquals(30, (int) fresh.settings.get(Preferences.SKIP));
        assertFalse(fresh.saved.containsKey("pin_hash"));
        Video film = old.library.get(FILM), restored = fresh.library.get(FILM);
        assertEquals(film.withProgress(4200, 100_000, 0), restored.withProgress(4200, 100_000, 0));
        assertEquals(restored.marks(), fresh.store.videos.get(FILM).marks());
        assertEquals(old.files.get(FILM), fresh.files.get(FILM));
        assertEquals(old.files.folders(), fresh.files.folders());
        assertEquals(old.remembered.get(FILM), fresh.remembered.get(FILM));
        assertEquals(List.of(SECRET, FILM), fresh.lists.items("Für später"));
        assertEquals(old.smart.get("Neu"), fresh.smart.get("Neu"));
    }

    @Test
    public void secretsAreNeverWrittenOpenly() throws Exception {
        App old = filled(), fresh = new App();
        for (String password : Arrays.asList(null, "langes Passwort")) {
            String text = old.save(password);
            assertFalse(text.contains("geheim"));
            assertFalse(text.contains("pin_hash"));
            fresh.restore(Backup.read(text), true);
            assertNull(fresh.library.get(SECRET));
            assertEquals(List.of(FILM), fresh.lists.items("Für später"));
        }
        assertFalse(Backup.read(old.save(null)).locked());
    }

    private static Reason failure(String text, String password) {
        BackupException failure =
                assertThrows(
                        BackupException.class,
                        () -> {
                            Backup backup = Backup.read(text);
                            backup.unlock(password.toCharArray());
                        });
        return failure.reason;
    }

    @Test
    public void wrongPasswordAndDamageAreTold() {
        String text = filled().save("langes Passwort");
        assertEquals(Reason.PASSWORD, failure(text, "anderes"));
        assertEquals(Reason.DAMAGED, failure(text.substring(0, text.length() / 2), "x"));
        for (String bad : List.of("", "{}", "[1]", "{\"format\":\"other\",\"version\":1}", "\u0000"))
            assertEquals(Reason.DAMAGED, failure(bad, "x"));
        assertEquals(Reason.NEWER, failure("{\"format\":\"kadr-backup\",\"version\":2}", "x"));
        assertEquals(
                Reason.DAMAGED,
                failure(text.replaceAll("\"rounds\":\\d+", "\"rounds\":2000000000"), "x"));
        int data = text.lastIndexOf("\"data\":\"") + 20;
        char other = text.charAt(data) == 'A' ? 'B' : 'A';
        String changed = text.substring(0, data) + other + text.substring(data + 1);
        assertEquals(Reason.PASSWORD, failure(changed, "langes Passwort"));
    }

    @Test
    public void mergingCompletesAndReplacingRemoves() throws Exception {
        String text = filled().save(null);
        for (boolean replace : List.of(false, true)) {
            App app = new App();
            app.library.add("https://h/own", "Own");
            app.library.add(FILM, "Other title");
            app.library.progress(FILM, 9000, 100_000);
            app.library.mark(FILM, 1);
            app.settings.set(Preferences.RESUME, false);
            app.lists.put("Für später", List.of("https://h/own"));
            app.lists.put("Own", List.of("https://h/own"));
            app.restore(Backup.read(text), replace);
            assertEquals(replace, app.library.get("https://h/own") == null);
            assertEquals(replace ? 4200 : 9000, app.library.get(FILM).position());
            assertEquals(replace ? 2 : 3, app.library.get(FILM).marks().size());
            assertEquals(replace, app.settings.get(Preferences.RESUME));
            assertEquals(
                    replace ? List.of(FILM) : List.of("https://h/own", FILM),
                    app.lists.items("Für später"));
            assertEquals(!replace, app.lists.exists("Own"));
        }
    }

    /** Written by the first version. Must stay readable forever. */
    private static final String FIRST =
            "{\"format\":\"kadr-backup\",\"version\":1,\"created\":5,\"parts\":{\"settings\":"
                    + "{\"skip\":\"20\"},\"library\":{\"videos\":[{\"uri\":\"content://a/1\","
                    + "\"title\":\"A\",\"position\":5,\"duration\":50,\"favorite\":true,\"marks\":[3],"
                    + "\"added\":9,\"watched\":true}],\"folders\":[]},\"playlists\":{\"lists\":"
                    + "{\"X\":[\"content://a/1\"]},\"rules\":{\"Y\":\"ANY UNSEEN ANY ANY \"}},"
                    + "\"future\":{\"x\":1}}}";

    @Test
    public void firstFormatStaysReadable() throws Exception {
        App app = new App();
        Backup backup = Backup.read(FIRST);
        app.restore(backup, true);
        assertEquals(20, (int) app.settings.get(Preferences.SKIP));
        assertEquals(new Video("content://a/1", "A", 5, 50, true, List.of(3L), 1), app.library.get("content://a/1"));
        assertTrue(app.files.get("content://a/1").watched());
        assertEquals(Filter.Progress.UNSEEN, app.smart.get("Y").progress());
    }

    @Test
    public void maliciousContentIsIgnored() throws Exception {
        App app = new App();
        String evil =
                FIRST.replace("content://a/1", "file:///data/x")
                        .replace("\"skip\":\"20\"", "\"skip\":\"abc\",\"pin_hash\":\"1\",\"a b\":\"c\",\"x\":5")
                        .replace("\"folders\":[]", "\"folders\":[7,{\"uri\":\"file:///\"}]");
        Backup backup = Backup.read(evil);
        assertEquals(List.of(1, 0, 1), app.counts(backup));
        app.restore(backup, true);
        assertEquals(10, (int) app.settings.get(Preferences.SKIP));
        assertEquals(Set.of("skip"), app.saved.keySet());
        assertTrue(app.library.list("", false).isEmpty() && app.files.folders().isEmpty());
    }

    @Test
    public void jsonKeepsValuesAndRefusesDamage() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("ä\"\\\n\u0001🎬", Arrays.asList(1L, -2.5, true, null, "", List.of(), Map.of()));
        assertEquals(value, Json.read(Json.write(value)));
        assertEquals("a/ü", Json.read(" \"a\\/\\u00fc\" "));
        for (String bad :
                List.of("[1,]", "{\"a\"}", "\"x", "tru", "1 2", "-", "\"\\u12g4\"", "\"\\x\"", "[".repeat(100)))
            assertThrows(bad, IllegalArgumentException.class, () -> Json.read(bad));
    }
}
