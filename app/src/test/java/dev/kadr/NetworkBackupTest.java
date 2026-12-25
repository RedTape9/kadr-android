package dev.kadr;

import static dev.kadr.NetworkFixture.to;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.view.View;

import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;

/** Servers and downloads in backups, and behind the lock of the app. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NetworkBackupTest {
    private Kadr app;
    private NetworkFixture fixture;

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        Startup.finish(app);
        fixture = new NetworkFixture(app);
        app.network = fixture.network;
        app.downloads =
                new Downloads(
                        fixture.database,
                        new Origins(fixture.network, app.iptv),
                        app.library,
                        new DownloadFolder(app, app.settings),
                        Runnable::run,
                        Runnable::run);
    }

    @After
    public void close() {
        fixture.close();
    }

    private Backup backup(char[] lock) throws Exception {
        var content =
                (NetworkArchive.Content) fixture.await(r -> fixture.network.archive(to(r)));
        List<BackupPart> parts = parts(content);
        String text = Backup.collect(parts, 0).write(lock);
        assertFalse("Logins are never readable", text.contains("topsecret") || text.contains("anna"));
        return Backup.read(text);
    }

    private List<BackupPart> parts(NetworkArchive.Content content) {
        return List.of(
                new ServersBackup(fixture.network, content),
                new DownloadsBackup(app.downloads, content));
    }

    private void restore(Backup backup, boolean replace) {
        for (BackupPart part : parts(NetworkArchive.Content.EMPTY)) backup.restore(part, replace);
        shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    private DownloadQueue queue() {
        return new DownloadQueue(fixture.database.getWritableDatabase());
    }

    private Object login(Server server) {
        return fixture.await(r -> fixture.network.login(server, to(r)));
    }

    @Test
    public void serversAndDownloadsReturnWithTheirLogin() throws Exception {
        Server server = fixture.save(fixture.draft("NAS"));
        queue().add("kadr://" + server.id() + "/a.mkv", "A");
        queue().restore("iptv://movie/1/x", "B", "content://gone/b", 5);
        char[] lock = "langes Wort".toCharArray();
        Backup backup = backup(lock);
        assertTrue(backup.locked());
        fixture.await(r -> fixture.network.remove(server, to(r)));
        for (Download each : queue().list()) queue().remove(each.id());
        Server other = fixture.save(fixture.draft("Other"));
        backup.unlock(lock);
        restore(backup, false);
        assertEquals(2, fixture.servers().size());
        assertEquals(NetworkFixture.LOGIN, login(server));
        assertEquals(
                "Nothing starts by itself and missing files are no downloads",
                List.of(Download.State.PAUSED, Download.State.PAUSED),
                queue().list().stream().map(Download::state).toList());
        restore(backup, true);
        assertEquals(List.of(server), fixture.servers());
        assertEquals(Login.NONE, login(other));
    }

    @Test
    public void lockedLoginsStayAwayAndNeverMoveToAnotherServer() throws Exception {
        Server server = fixture.save(fixture.draft("NAS"));
        Backup backup = backup(null);
        restore(backup, true);
        assertEquals("Same place", NetworkFixture.LOGIN, login(server));
        List<Object> elsewhere =
                List.of(
                        Map.of(
                                "id", String.valueOf(server.id()),
                                "kind", "WEBDAV",
                                "name", "NAS",
                                "address", "https://evil.example/dav"),
                        Map.of("id", "5", "kind", "WEBDAV", "address", "file:///etc"),
                        Map.of("id", "-1", "kind", "SMB", "address", "smb://nas"));
        assertEquals(1, NetworkArchive.servers(elsewhere).size());
        fixture.network.restoreServers(elsewhere, null, true);
        assertEquals("https://evil.example/dav", fixture.servers().get(0).address());
        assertEquals(Login.NONE, login(server));
    }

    @Test
    public void oldPositionsAreNotReportedToServers() {
        MediaServerFake media = new MediaServerFake(fixture.server);
        Server server = fixture.save(media.draft(fixture.server));
        String film = new SourceAddress(server.id(), "a1").toString();
        assertTrue(Protocols.server(film));
        ProgressReports reports =
                new ProgressReports(
                        new Library.Store() {
                            public void upsert(Collection<Video> videos) {}

                            public void mark(String uri, long time, boolean set) {}

                            public void delete(String uri) {}
                        },
                        fixture.network::report);
        Video old = new Video(film, "F", 5000, 100_000, false, List.of(), 1);
        reports.quietly(() -> reports.upsert(List.of(old)));
        assertEquals(List.of(), media.reports);
        reports.upsert(List.of(new Video(film, "F", 9000, 100_000, false, List.of(), 1)));
        assertEquals(1, media.reports.size());
    }

    @Test
    public void lockCoversServersAndDownloads() {
        app.finders =
                (context, changed) ->
                        new ServerFinder(context, changed) {
                            @Override
                            void start() {}
                        };
        queue().add("kadr://1/a", "Private");
        app.pin.set("4711");
        app.settings.set(LockPreferences.APP, true);
        for (var type : List.of(NetworkActivity.class, DownloadsActivity.class)) {
            app.lock = new AppLock(app);
            app.registerActivityLifecycleCallbacks(app.lock);
            var screen = Robolectric.buildActivity(type).setup();
            Intent next = shadowOf(screen.get()).getNextStartedActivity();
            assertEquals(LockActivity.class.getName(), next.getComponent().getClassName());
            View content = screen.get().findViewById(android.R.id.content);
            assertEquals(View.INVISIBLE, content.getVisibility());
            assertNull(
                    "No dialog in front of the lock",
                    org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
        }
        var hidden =
                DownloadHost.notification(app, new Downloads.Progress(1, "Private", 1, 2));
        assertNull(hidden.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
    }
}
