package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.job.*;
import android.net.NetworkCapabilities;
import android.os.Looper;

import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;
import java.util.concurrent.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DownloadsTest {
    private final byte[] file = new byte[300_000];
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Kadr app;
    private NetworkFixture fixture;
    private TestDocuments documents;
    private Downloads downloads;
    private long server;

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        Startup.finish(app);
        documents = TestDocuments.create();
        fixture = new NetworkFixture(app);
        new Random(3).nextBytes(file);
        fixture.server.files.put("/dav/film.mkv", file);
        server = fixture.save(fixture.draft("NAS")).id();
        DownloadFolder folder = new DownloadFolder(app, app.settings);
        app.settings.set(DownloadFolder.SETTING, TestDocuments.tree().toString());
        downloads =
                new Downloads(
                        fixture.database,
                        new Origins(fixture.network, app.iptv),
                        app.library,
                        folder,
                        Runnable::run,
                        worker);
        app.downloads = downloads;
    }

    @After
    public void close() {
        worker.shutdownNow();
        fixture.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private String address(String path) {
        return new SourceAddress(server, path).toString();
    }

    private List<Download> list() {
        List<Download> result = new ArrayList<>();
        downloads.list(result::addAll);
        settle();
        return result;
    }

    private void until(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!condition.get()) {
            assertTrue("Takes too long", System.nanoTime() < end);
            settle();
            Thread.sleep(5);
        }
    }

    private interface BooleanSupplier {
        boolean get() throws Exception;
    }

    private void work() throws Exception {
        boolean[] stopped = {false};
        downloads.start(() -> stopped[0] = true);
        until(() -> stopped[0]);
    }

    @Test
    public void savesTheFileAndTakesItIntoTheLibrary() throws Exception {
        fixture.server.cuts.add(100_000);
        downloads.add(address("film.mkv"), "Ein: Film", () -> {});
        downloads.add(address("film.mkv"), "Ein: Film", () -> {});
        assertEquals(1, list().size());
        work();
        Download done = list().get(0);
        assertEquals(String.valueOf(done.reason()), Download.State.DONE, done.state());
        assertEquals(file.length, done.size());
        assertArrayEquals(file, documents.read("Ein_ Film.mkv"));
        assertEquals(1, documents.folder.list().length);
        assertEquals("Ein: Film", app.library.get(done.file()).title());
        downloads.remove(done, true);
        settle();
        until(() -> documents.folder.list().length == 0);
        assertEquals(List.of(), list());
        assertNull(app.library.get(done.file()));
    }

    @Test
    public void goesOnAfterBeingStopped() throws Exception {
        fixture.server.cuts.addAll(List.of(100_000));
        downloads.add(address("film.mkv"), "Film", () -> {});
        settle();
        boolean[] stopped = {false};
        downloads.start(() -> stopped[0] = true);
        // The first connection breaks and the transfer waits a second before the next one.
        until(() -> documents.folder.list().length == 1 && documents.read("Film.mkv.part").length == 100_000);
        downloads.stop();
        assertTrue(stopped[0]);
        assertEquals(Download.State.WAITING, list().get(0).state());
        int before = fixture.server.requests.size();
        work();
        assertArrayEquals(file, documents.read("Film.mkv"));
        assertTrue(
                fixture.server.requests.subList(before, fixture.server.requests.size()).stream()
                        .anyMatch(r -> "bytes=100000-".equals(r.header("Range"))));
    }

    @Test
    public void pausedAndFailedOnesDoNotBlockOthers() throws Exception {
        downloads.add(address("missing.mkv"), "Weg", () -> {});
        downloads.add(address("film.mkv"), "Film", () -> {});
        fixture.server.files.put("/dav/liste.ts", "#EXTM3U".getBytes());
        downloads.add(address("liste.ts"), "Liste", () -> {});
        downloads.add(address("x.mkv"), "Pause", () -> {});
        downloads.state(list().get(3), Download.State.PAUSED, () -> {});
        work();
        List<Download> all = list();
        assertEquals(
                List.of(
                        Download.State.FAILED,
                        Download.State.DONE,
                        Download.State.FAILED,
                        Download.State.PAUSED),
                all.stream().map(Download::state).toList());
        assertEquals(SourceException.Reason.NOT_FOUND, all.get(0).reason());
        assertEquals(SourceException.Reason.PROTECTED, all.get(2).reason());
    }

    @Test
    public void savesFilmsOfTvSourcesWithoutKeepingTheirAddress() throws Exception {
        try (IptvFixture tv = new IptvFixture(app)) {
            String film = fixture.server.root + "/film.mp4";
            fixture.server.files.put("/film.mp4", file);
            tv.page("/list", "#EXTM3U\n#EXTINF:-1,Der Film\n" + film);
            tv.add(IptvDraft.address("TV", new IptvAccess(tv.root + "/list")));
            IptvEntry entry = tv.page(IptvFilter.of(IptvKind.MOVIE)).get(0);
            downloads =
                    new Downloads(
                            fixture.database,
                            new Origins(fixture.network, tv.iptv),
                            app.library,
                            downloads.folder,
                            Runnable::run,
                            worker);
            downloads.add(Origins.movie(entry), entry.name(), () -> {});
            assertFalse(list().get(0).source().contains("127.0.0.1"));
            work();
            assertArrayEquals(file, documents.read("Der Film.mp4"));
        }
    }

    @Test
    public void sharesOfTheEngineCannotBeSaved() throws Exception {
        fixture.shares.put("smb://nas/", List.of());
        long share =
                fixture.save(new ServerDraft(ServerKind.SMB, "", "nas", Login.NONE)).id();
        downloads.add(new SourceAddress(share, "a.mkv").toString(), "A", () -> {});
        work();
        assertEquals(SourceException.Reason.UNSUPPORTED, list().get(0).reason());
    }

    @Test
    public void namesAreSafeForMemoryCards() {
        assertEquals("A_B_ C.mkv", DownloadFolder.clean("A/B: C.mkv"));
        assertEquals("passwd", DownloadFolder.clean("../passwd").replace("_", ""));
        assertEquals("mkv", DownloadFolder.clean(".mkv"));
        assertEquals("video", DownloadFolder.clean("..."));
        assertEquals(84, DownloadFolder.clean("x".repeat(300) + ".mkv").length());
        assertEquals("Kadr", DownloadFolder.name("content://a/tree/primary%3AMovies%2FKadr"));
        assertEquals("", DownloadFolder.name("content://a/tree/1234-ABCD%3A"));
    }

    @Test
    public void systemWaitsForWifiUnlessTheUserAllowsMore() {
        JobScheduler scheduler = app.getSystemService(JobScheduler.class);
        DownloadHost.start(app);
        JobInfo job = scheduler.getPendingJob(DownloadHost.ID);
        assertTrue(job.isUserInitiated());
        assertTrue(
                job.getRequiredNetwork().hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED));
        app.settings.set(Downloads.WIFI_ONLY, false);
        DownloadHost.start(app);
        assertFalse(
                scheduler
                        .getPendingJob(DownloadHost.ID)
                        .getRequiredNetwork()
                        .hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED));
        app.settings.set(DownloadFolder.SETTING, "");
        scheduler.cancelAll();
        DownloadHost.start(app);
        assertNull("Nowhere to save anything", scheduler.getPendingJob(DownloadHost.ID));
    }

    @Test
    @Config(sdk = 30)
    public void olderVersionsUseAServiceThatWaitsForWifi() throws Exception {
        downloads.add(address("film.mkv"), "Film", () -> {});
        settle();
        DownloadHost.start(app);
        assertEquals(
                DownloadService.class.getName(),
                shadowOf(app).getNextStartedService().getComponent().getClassName());
        var service = Robolectric.buildService(DownloadService.class).create().startCommand(0, 1);
        assertNotNull(shadowOf(service.get()).getLastForegroundNotification());
        assertFalse("No network is known yet", downloads.working());
        service.destroy();
        assertFalse(downloads.working());
    }
}
