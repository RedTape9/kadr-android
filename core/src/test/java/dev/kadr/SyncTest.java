package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.BackupException.Reason;

import org.junit.Test;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/** Two devices of one user and the file between them. */
public class SyncTest {
    private static final String A = "https://h.example/a.mp4", B = "https://h.example/b.mp4";
    private static final String HERE = "content://docs/tree/x/document/1";
    private static final long MINUTE = 60_000, DAY = 86_400_000;
    private long now = 1_800_000_000_000L;
    private final Cloud cloud = new Cloud();
    private final Device phone = new Device("phone"), tv = new Device("tv");

    /** The shared file; it can be changed by somebody between reading and writing. */
    private static final class Cloud implements Syncer.Store {
        String text;
        int version, writes;
        Runnable meanwhile;

        public Syncer.Copy read() {
            return text == null ? null : new Syncer.Copy(text, "" + version);
        }

        public boolean write(String changed, Syncer.Copy replaced) {
            if (meanwhile != null) {
                Runnable first = meanwhile;
                meanwhile = null;
                first.run();
            }
            if (!(replaced == null ? "" : replaced.version()).equals(text == null ? "" : "" + version))
                return false;
            text = changed;
            version++;
            writes++;
            return true;
        }
    }

    private final class Device {
        final Set<String> excluded = new HashSet<>();
        final Settings settings = new Settings(new MemorySettings(new HashMap<>()));
        final MemoryStore store = new MemoryStore();
        final Library library = store.open();
        final MediaFiles files = new MediaFiles(new CatalogTest.NoFiles(), () -> 5);
        final Playlists lists = new Playlists(store, uri -> library.get(uri) != null);
        final SmartPlaylists smart = new SmartPlaylists((name, rule) -> {});
        SyncJournal journal;
        boolean complete = true, broken;
        long skew;
        final Syncer syncer;

        Device(String name) {
            library.listen(files);
            library.exclude(excluded::contains);
            journal = new SyncJournal(name);
            LibrarySync videos = new LibrarySync(library, files, library::remove);
            SyncPart fragile =
                    new SyncPart() {
                        public Set<String> types() {
                            return videos.types();
                        }

                        public Content collect() throws IOException {
                            if (broken) throw new IOException();
                            return complete
                                    ? videos.collect()
                                    : new Content(List.of(), false);
                        }

                        public void apply(List<SyncItem> changed, List<SyncItem> removed) {
                            videos.apply(changed, removed);
                        }
                    };
            syncer =
                    new Syncer(
                            List.of(
                                    fragile,
                                    new PlaylistSync(lists, smart),
                                    new SettingSync(settings, List.of(Preferences.SORT))),
                            () -> now + skew);
        }

        Syncer.Result sync() {
            try {
                now += 1000;
                Syncer.Result result = syncer.run(journal, cloud, "ein langes Wort".toCharArray());
                // As after a restart of the app.
                journal = SyncJournal.read(journal.write());
                return result;
            } catch (IOException | BackupException failure) {
                throw new AssertionError(failure);
            }
        }

        void look() {
            try {
                syncer.note(journal);
            } catch (IOException failure) {
                throw new AssertionError(failure);
            }
        }

        long position(String uri) {
            return library.get(uri).position();
        }

        Set<String> videos() {
            return library.list("", false).stream().map(Video::uri).collect(Collectors.toSet());
        }
    }

    private void both() {
        phone.sync();
        tv.sync();
        phone.sync();
    }

    @Test
    public void everythingArrivesOnTheOtherDevice() {
        phone.library.add(A, "Film A");
        phone.library.progress(A, 5 * MINUTE, 90 * MINUTE);
        phone.library.star(A);
        phone.library.mark(A, 7);
        phone.library.add(B, "Film B");
        phone.library.progress(B, 90 * MINUTE, 90 * MINUTE);
        phone.lists.put("Abend", List.of(B, HERE, A));
        phone.smart.put("Kurz", Filter.NONE.with(Filter.Length.UNDER_30));
        phone.settings.set(Preferences.SORT, Sort.values()[1]);
        phone.sync();
        assertTrue(tv.sync().received() >= 8);

        assertEquals("Film A", tv.library.get(A).title());
        assertEquals(5 * MINUTE, tv.position(A));
        assertTrue(tv.library.get(A).favorite());
        assertEquals(List.of(7L), tv.library.get(A).marks());
        assertTrue(tv.files.get(B).watched());
        assertEquals(List.of(B, A), tv.lists.all().get("Abend"));
        assertEquals(phone.smart.get("Kurz"), tv.smart.get("Kurz"));
        assertEquals(Sort.values()[1], tv.settings.get(Preferences.SORT));
    }

    /** Otherwise the history and Trakt would count it once more on every device. */
    @Test
    public void watchingElsewhereIsNotWatchingHere() {
        List<String> watched = new ArrayList<>();
        tv.library.listen(
                new Library.Listener() {
                    public void added(Collection<String> uris) {}

                    public void finished(String uri) {
                        watched.add(uri);
                    }

                    public void removed(String uri) {}

                    public void progressed(String uri, long time, long length, boolean finished) {
                        watched.add(uri);
                    }
                });
        tv.library.quiet(true);
        phone.library.add(A, "A");
        phone.library.add(B, "B");
        phone.library.progress(A, 5 * MINUTE, 90 * MINUTE);
        phone.library.progress(B, 90 * MINUTE, 90 * MINUTE);
        both();
        assertEquals(5 * MINUTE, tv.library.get(A).position());
        assertTrue(tv.files.get(B).watched());
        assertEquals(List.of(), watched);
    }

    @Test
    public void nothingIsWrittenWithoutAChange() {
        phone.library.add(A, "A");
        phone.library.progress(A, MINUTE, 90 * MINUTE);
        both();
        int writes = cloud.writes;
        for (int i = 0; i < 3; i++) {
            assertEquals(new Syncer.Result(0, false), phone.sync());
            assertEquals(new Syncer.Result(0, false), tv.sync());
        }
        assertEquals(writes, cloud.writes);
    }

    @Test
    public void filesOfOneDeviceStayThere() {
        phone.library.add(HERE, "Privat");
        phone.library.star(HERE);
        phone.library.add(A, "A");
        phone.lists.put("X", List.of(HERE, A));
        both();
        assertEquals(Set.of(A), tv.videos());
        tv.lists.put("X", List.of());
        tv.sync();
        phone.sync();
        assertEquals(List.of(HERE), phone.lists.all().get("X"));
    }

    @Test
    public void theLaterChangeCountsEvenIfItIsSentFirst() {
        phone.library.add(A, "A");
        both();
        phone.library.progress(A, 10 * MINUTE, 90 * MINUTE);
        now += MINUTE;
        phone.look();
        now += DAY;
        tv.library.progress(A, 40 * MINUTE, 90 * MINUTE);
        tv.sync();
        now += DAY;
        phone.sync();
        assertEquals(40 * MINUTE, phone.position(A));
        tv.sync();
        assertEquals(40 * MINUTE, tv.position(A));
    }

    @Test
    public void differentThingsOfOneVideoDoNotGetInTheirWay() {
        phone.library.add(A, "A");
        both();
        phone.library.star(A);
        tv.library.progress(A, 10 * MINUTE, 90 * MINUTE);
        tv.library.mark(A, 9);
        both();
        for (Device device : List.of(phone, tv)) {
            assertTrue(device.library.get(A).favorite());
            assertEquals(10 * MINUTE, device.position(A));
            assertEquals(List.of(9L), device.library.get(A).marks());
        }
    }

    @Test
    public void whatWasRemovedStaysRemoved() {
        phone.library.add(A, "A");
        phone.library.add(B, "B");
        phone.library.star(B);
        phone.lists.put("X", List.of(A));
        both();
        phone.library.remove(A);
        phone.library.star(B);
        phone.lists.delete("X");
        both();
        assertEquals(Set.of(B), tv.videos());
        assertFalse(tv.library.get(B).favorite());
        assertTrue(tv.lists.all().isEmpty());
        both();
        assertEquals(Set.of(B), phone.videos());
        // Adding it again is a new decision.
        tv.library.add(A, "A");
        both();
        assertEquals(Set.of(A, B), phone.videos());
    }

    @Test
    public void startingAgainIsPassedOn() {
        phone.library.add(A, "A");
        phone.library.progress(A, 10 * MINUTE, 90 * MINUTE);
        both();
        tv.library.progress(A, 0, 90 * MINUTE);
        both();
        assertEquals(0, phone.position(A));
    }

    @Test
    public void aNewDeviceDoesNotOverwriteWhatIsThere() {
        phone.library.add(A, "A");
        phone.settings.set(Preferences.SORT, Sort.values()[1]);
        tv.settings.set(Preferences.SORT, Sort.values()[2]);
        phone.sync();
        phone.library.progress(A, 10 * MINUTE, 90 * MINUTE);
        phone.sync();
        tv.library.add(A, "Alt");
        tv.library.progress(A, 60 * MINUTE, 90 * MINUTE);
        tv.library.add(B, "B");
        both();
        assertEquals(10 * MINUTE, tv.position(A));
        assertEquals(Set.of(A, B), phone.videos());
        for (Device device : List.of(phone, tv))
            assertEquals(Sort.values()[1], device.settings.get(Preferences.SORT));
    }

    @Test
    public void aWrongClockDoesNotWinForever() {
        phone.library.add(A, "A");
        both();
        phone.skew = 400 * DAY;
        phone.library.progress(A, 10 * MINUTE, 90 * MINUTE);
        both();
        tv.library.progress(A, 20 * MINUTE, 90 * MINUTE);
        both();
        assertEquals(20 * MINUTE, phone.position(A));
    }

    @Test
    public void whatIsNotAllowedHereIsKeptForTheOthers() {
        phone.excluded.add(A);
        tv.library.add(A, "A");
        tv.library.star(A);
        both();
        both();
        assertEquals(Set.of(), phone.videos());
        assertEquals(Set.of(A), tv.videos());
        phone.excluded.clear();
        phone.sync();
        assertTrue(phone.library.get(A).favorite());
    }

    @Test
    public void whatCannotBeReadDoesNotCountAsRemoved() {
        phone.library.add(A, "A");
        both();
        phone.complete = false;
        phone.sync();
        phone.complete = true;
        phone.broken = true;
        assertThrows(IOException.class, () -> phone.syncer.note(phone.journal));
        phone.broken = false;
        both();
        assertEquals(Set.of(A), tv.videos());
        assertEquals(Set.of(A), phone.videos());
    }

    @Test
    public void bothAtOnceLoseNothing() {
        both();
        phone.library.add(A, "A");
        tv.library.add(B, "B");
        cloud.meanwhile = tv::sync;
        phone.sync();
        tv.sync();
        assertEquals(Set.of(A, B), phone.videos());
        assertEquals(Set.of(A, B), tv.videos());
    }

    @Test
    public void lostFileIsWrittenAgain() {
        phone.library.add(A, "A");
        both();
        cloud.text = null;
        both();
        assertEquals(Set.of(A), tv.videos());
        assertNotNull(cloud.text);
    }

    @Test
    public void marksOfRemovedItemsExpire() throws Exception {
        phone.library.add(A, "A");
        both();
        phone.library.remove(A);
        both();
        assertEquals(1, content().stamps.size());
        now += Syncer.KEPT + DAY;
        both();
        assertEquals(0, content().stamps.size());
        assertEquals(Set.of(), tv.videos());
    }

    private SyncDocument content() throws BackupException {
        return SyncDocument.read(cloud.text, "ein langes Wort".toCharArray());
    }

    @Test
    public void nobodyElseCanReadOrChangeTheFile() throws Exception {
        phone.library.add(A, "Geheimer Film");
        phone.sync();
        assertFalse(cloud.text.contains("Geheim"));
        assertFalse(cloud.text.contains("h.example"));
        BackupException wrong =
                assertThrows(
                        BackupException.class,
                        () -> tv.syncer.run(tv.journal, cloud, "falsch".toCharArray()));
        assertEquals(Reason.PASSWORD, wrong.reason);
        String good = cloud.text;
        for (String bad :
                List.of(
                        "",
                        "{}",
                        good.substring(0, 80),
                        good.replace("\"version\":1", "\"version\":2"),
                        good.replace("kadr-sync", "kadr-backup"),
                        changed(good, "data"),
                        changed(good, "salt"),
                        changed(good, "start"),
                        good.replace("310000", "310001"))) {
            cloud.text = bad;
            assertThrows(
                    BackupException.class,
                    () -> tv.syncer.run(tv.journal, cloud, "ein langes Wort".toCharArray()));
            assertEquals("Never overwritten", bad, cloud.text);
        }
        assertEquals(Set.of(), tv.videos());
        assertEquals("SyncItem video", Syncer.peek(new Syncer.Copy(good, ""), "ein langes Wort".toCharArray()).get(0).toString());
    }

    /** Turns the first letter of a value into another one. */
    private static String changed(String file, String name) {
        int at = file.indexOf("\"" + name + "\":\"") + name.length() + 4;
        return file.substring(0, at) + (file.charAt(at) == 'A' ? 'B' : 'A') + file.substring(at + 1);
    }

    @Test
    public void everyFileIsEncryptedAnew() throws Exception {
        SyncDocument document = new SyncDocument();
        String one = document.write("ein langes Wort".toCharArray());
        String two = document.write("ein langes Wort".toCharArray());
        for (String name : List.of("salt", "start", "data")) {
            Object first = Json.map(Json.map(Json.read(one)).get("sealed")).get(name);
            assertNotEquals(first, Json.map(Json.map(Json.read(two)).get("sealed")).get(name));
        }
    }

    @Test
    public void backupCannotPassForTheSharedFile() {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("format", "kadr-sync");
        file.put("version", 1L);
        file.put("sealed", Sealed.seal("{}", "ein langes Wort".toCharArray(), "kadr-backup"));
        assertThrows(
                BackupException.class,
                () -> SyncDocument.read(Json.write(file), "ein langes Wort".toCharArray()));
    }

    /** Keeps only the beginning of what is written while broken. */
    private final class Fragile implements Syncer.Store {
        boolean broken;

        public Syncer.Copy read() {
            return cloud.read();
        }

        public boolean write(String text, Syncer.Copy replaced) throws IOException {
            if (!broken) return cloud.write(text, replaced);
            cloud.write(text.substring(0, text.length() / 2), replaced);
            throw new IOException("Connection lost");
        }
    }

    private static final class Slot implements MendingStore.Slot {
        String text;

        public String read() {
            return text;
        }

        public void write(String value) {
            text = value;
        }
    }

    @Test
    public void brokenUploadIsFinishedLater() throws Exception {
        char[] word = "ein langes Wort".toCharArray();
        tv.library.add(B, "B");
        both();
        Fragile storage = new Fragile();
        Slot slot = new Slot();
        Syncer.Store store = new MendingStore(storage, slot);
        phone.library.add(A, "A");
        storage.broken = true;
        assertThrows(IOException.class, () -> phone.syncer.run(phone.journal, store, word));
        assertThrows(BackupException.class, () -> tv.syncer.run(tv.journal, cloud, word));
        storage.broken = false;
        phone.syncer.run(phone.journal, store, word);
        assertNull(slot.text);
        tv.sync();
        assertEquals(Set.of(A, B), tv.videos());
        assertEquals(Set.of(A, B), phone.videos());
    }

    @Test
    public void brokenUploadGivesWayToWhatCameAfterIt() throws Exception {
        Fragile storage = new Fragile();
        Slot slot = new Slot();
        Syncer.Store store = new MendingStore(storage, slot);
        slot.text = "{old text of this device}";
        tv.library.add(B, "B");
        tv.sync();
        String theirs = cloud.text;
        assertEquals(theirs, store.read().text());
        assertEquals(theirs, cloud.text);
        assertNull(slot.text);
    }

    @Test
    public void hostileContentIsIgnored() {
        SyncDocument hostile = new SyncDocument();
        for (SyncItem item :
                List.of(
                        new SyncItem("video", "file:///data/data/dev.kadr.player/x", "x"),
                        new SyncItem("video", HERE, "x"),
                        new SyncItem("progress", A, "x"),
                        new SyncItem("marks", A, List.of(-5, "x")),
                        new SyncItem("playlist", " ", List.of(A)),
                        new SyncItem("setting", "lock_app", "false"),
                        new SyncItem("setting", "sort", "x"),
                        new SyncItem("future", "1", Map.of("a", 1)),
                        new SyncItem("video", A, List.of())))
            hostile.stamps.put(item.key(), new SyncDocument.Stamp(now, "evil", item));
        cloud.text = hostile.write("ein langes Wort".toCharArray());
        tv.sync();
        assertEquals(Set.of(A), tv.videos());
        assertEquals("", tv.library.get(A).title());
        assertEquals(Preferences.SORT.fallback(), tv.settings.get(Preferences.SORT));
        assertTrue(tv.lists.all().isEmpty());
    }
}
