package dev.kadr;

import static dev.kadr.Views.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.view.*;
import android.widget.EditText;

import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Setting up and running the exchange from the settings, with a local WebDAV server. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w360dp-h1200dp")
public class DeviceSyncTest {
    private static final String FILM = "https://h.example/a.mp4", WORD = "long password";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private NetworkFixture fixture;
    private SettingsActivity screen;

    @Before
    public void open() throws Exception {
        Startup.finish(app);
        fixture = new NetworkFixture(app);
        fixture.server.handler = this::put;
        app.network = fixture.network;
        app.devices =
                new DeviceSync(app, app.network, app.iptv, fixture.secrets, Runnable::run);
        fixture.network.sync(); // opens the database
        new NetworkServers(fixture.database.getWritableDatabase(), fixture.secrets)
                .save(
                        new Server(4, ServerKind.WEBDAV, "NAS", fixture.server.root + "/dav"),
                        NetworkFixture.LOGIN);
        screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        tap("Sync devices");
    }

    @After
    public void close() {
        fixture.close();
    }

    private FileServer.Answer put(FileServer.Request request) {
        if (!request.method().equals("PUT")) return null;
        fixture.server.files.put(
                request.path(), request.body().getBytes(StandardCharsets.UTF_8));
        fixture.server.version = "\"" + System.nanoTime() + "\"";
        return FileServer.Answer.text(201, "");
    }

    private void tap(String label) {
        row(screen.getWindow().getDecorView(), label).performClick();
        idle();
    }

    private static void collect(View view, List<EditText> found) {
        if (view instanceof EditText input) found.add(input);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), found);
    }

    private void enter(String password) {
        List<EditText> inputs = new ArrayList<>();
        collect(dialog().getWindow().getDecorView(), inputs);
        for (EditText input : inputs) input.setText(password);
        press(AlertDialog.BUTTON_POSITIVE);
    }

    private String file() {
        byte[] file = fixture.server.files.get("/dav/kadr-sync.json");
        return file == null ? null : new String(file, StandardCharsets.UTF_8);
    }

    private boolean shows(String text) {
        return Views.shows(screen.getWindow().getDecorView(), text);
    }

    @Test
    public void setsUpExchangesAndStops() {
        app.library.add(FILM, "Film");
        assertTrue(shows("Not set up"));
        tap("Shared storage");
        choose(0);
        enter("short");
        assertNull(file());
        enter(WORD);
        assertFalse(dialog().isShowing());
        assertTrue(shows("NAS"));
        assertFalse(file().contains("h.example"));
        assertNotEquals(0, app.devices.last());

        String before = file();
        app.library.star(FILM);
        tap("Sync now");
        assertNotEquals(before, file());
        assertEquals(0, app.devices.problem());

        tap("Stop syncing");
        press(AlertDialog.BUTTON_POSITIVE);
        assertNull(app.devices.place());
        assertNotNull(file());
        assertNull(fixture.secrets.get("sync.phrase"));
        assertNotNull(app.library.get(FILM));
    }

    @Test
    public void wrongPasswordChangesNothing() {
        SyncDocument document = new SyncDocument();
        fixture.server.files.put(
                "/dav/kadr-sync.json",
                document.write("another one".toCharArray()).getBytes(StandardCharsets.UTF_8));
        String before = file();
        tap("Shared storage");
        choose(0);
        enter(WORD);
        assertTrue(dialog().isShowing());
        assertTrue(Views.shows(dialog().getWindow().getDecorView(), "Wrong password"));
        assertNull(app.devices.place());
        assertEquals(before, file());
    }

    @Test
    public void journalSurvivesARestartEncrypted() throws Exception {
        app.library.add(FILM, "Film");
        app.devices.setUp(new SyncPlace(4, "", "NAS"), WORD, problem -> assertEquals(0, problem));
        idle();
        JournalFile journals = new JournalFile(app.getFilesDir(), fixture.secrets);
        assertFalse(journals.read().fresh());
        byte[] raw =
                java.nio.file.Files.readAllBytes(
                        new java.io.File(app.getFilesDir(), "sync.bin").toPath());
        assertFalse(new String(raw, StandardCharsets.ISO_8859_1).contains("marks"));
        fixture.secrets.remove("sync.key");
        assertTrue(journals.read().fresh());
    }

    /** The app can be ended after the new key was saved, but before the new file is there. */
    @Test
    public void journalSurvivesAnInterruptedWrite() throws Exception {
        app.library.add(FILM, "Film");
        app.devices.setUp(new SyncPlace(4, "", "NAS"), WORD, problem -> assertEquals(0, problem));
        idle();
        JournalFile journals = new JournalFile(app.getFilesDir(), fixture.secrets);
        java.nio.file.Path file = new java.io.File(app.getFilesDir(), "sync.bin").toPath();
        SyncJournal journal = journals.read();
        for (int i = 0; i < 2; i++) {
            byte[] before = java.nio.file.Files.readAllBytes(file);
            journals.write(journal);
            java.nio.file.Files.write(file, before);
            assertEquals(journal.write(), journals.read().write());
        }
    }

    @Test
    public void failedMoveKeepsTheOldPlaceAndItsHistory() {
        app.library.add(FILM, "Film");
        app.devices.setUp(new SyncPlace(4, "", "NAS"), WORD, problem -> assertEquals(0, problem));
        idle();
        String before = new JournalFile(app.getFilesDir(), fixture.secrets).read().write();
        int[] result = new int[1];
        app.devices.setUp(new SyncPlace(4, "", "NAS"), "another one", problem -> result[0] = problem);
        idle();
        assertEquals(R.string.backup_lock_wrong, result[0]);
        assertEquals("NAS", app.devices.place().label());
        assertEquals(
                before, new JournalFile(app.getFilesDir(), fixture.secrets).read().write());
        app.devices.run(problem -> result[0] = problem);
        idle();
        assertEquals(0, result[0]);
    }

    @Test
    public void brokenUploadIsFinishedLater() {
        app.library.add(FILM, "Film");
        app.devices.setUp(new SyncPlace(4, "", "NAS"), WORD, problem -> assertEquals(0, problem));
        idle();
        app.library.star(FILM);
        boolean[] broken = {true};
        fixture.server.handler =
                request -> {
                    FileServer.Answer answer = put(request);
                    if (answer == null || !broken[0]) return answer;
                    String half = file().substring(0, file().length() / 2);
                    fixture.server.files.put(
                            request.path(), half.getBytes(StandardCharsets.UTF_8));
                    return FileServer.Answer.text(500, "");
                };
        int[] result = new int[1];
        app.devices.run(problem -> result[0] = problem);
        idle();
        assertNotEquals(0, result[0]);
        broken[0] = false;
        app.devices.run(problem -> result[0] = problem);
        idle();
        assertEquals(0, result[0]);
        assertTrue(file().endsWith("}"));
    }

    @Test
    public void leavingTheAppSendsWhatHasChanged() {
        app.devices.setUp(new SyncPlace(4, "", "NAS"), WORD, problem -> assertEquals(0, problem));
        idle();
        app.library.add(FILM, "Film");
        String before = file();
        app.devices.onActivityStarted(screen);
        app.devices.onActivityStopped(screen);
        idle();
        assertNotEquals(before, file());
        app.settings.set(DeviceSync.AUTO, false);
        app.library.star(FILM);
        before = file();
        app.devices.onActivityStarted(screen);
        app.devices.onActivityStopped(screen);
        assertEquals(before, file());
    }

    @Test
    public void unreachableServerIsExplained() {
        app.devices.setUp(new SyncPlace(4, "", "NAS"), WORD, problem -> {});
        idle();
        fixture.server.authorization = "x";
        tap("Sync now");
        assertTrue(shows(app.getString(R.string.network_error_login)));
    }

    @Test
    public void fileNeedsLastingAccess() {
        tap("Shared storage");
        choose(2);
        Intent asked = shadowOf(screen).getNextStartedActivity();
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked.getAction());
        assertNotEquals(0, asked.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        shadowOf(screen)
                .receiveResult(
                        asked,
                        Activity.RESULT_OK,
                        new Intent().setData(Uri.parse("content://files/kadr-sync.json")));
        assertEquals("kadr-sync.json", shadowOf(dialog()).getTitle().toString());
    }
}
