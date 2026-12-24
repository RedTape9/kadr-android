package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.net.Uri;

import dev.kadr.iptv.*;
import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class IptvTest {
    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);
    private final Context context = RuntimeEnvironment.getApplication();
    private IptvFixture fixture;

    @Before
    public void open() throws IOException {
        fixture = new IptvFixture(context);
    }

    @After
    public void close() {
        fixture.close();
    }

    private List<IptvSourceInfo> sources() {
        return fixture.<List<IptvSourceInfo>>await(fixture.iptv::sources);
    }

    private static String list(String... names) {
        StringBuilder result = new StringBuilder("#EXTM3U\n");
        for (String name : names)
            result.append("#EXTINF:-1,").append(name).append("\nhttp://h/").append(name).append('\n');
        return result.toString();
    }

    @Test
    public void addsAndUpdatesListFromServer() {
        fixture.page("/tv.m3u", list("A", "B"));
        IptvAccess access =
                new IptvAccess(fixture.root + "/tv.m3u", "", "", Map.of("User-Agent", "TV"));
        IptvResult added = (IptvResult) fixture.add(IptvDraft.address("Mein TV", access));
        assertEquals(2, added.channels());
        assertEquals("Mein TV", sources().get(0).name());
        assertTrue(sources().get(0).updated() > 0);

        IptvEntry b = fixture.page(CHANNELS).get(1);
        fixture.<Boolean>await(done -> fixture.iptv.change(c -> c.favorite(b, true), () -> done.accept(true)));
        fixture.page("/tv.m3u", list("C", "B"));
        assertEquals(2, ((IptvResult) fixture.update(added.source())).channels());
        assertEquals(List.of("C", "B"), fixture.names(CHANNELS));
        assertEquals(List.of("B"), fixture.names(CHANNELS.onlyFavorites()));
    }

    @Test
    public void failedUpdatesKeepTheOldState() {
        fixture.page("/tv.m3u", list("A"));
        String address = fixture.root + "/tv.m3u";
        long id = ((IptvResult) fixture.add(IptvDraft.address("TV", new IptvAccess(address)))).source();
        for (String broken : List.of("<html>", "#EXTM3U\n", "#EXTM3U\n#EXTINF:-1,X\nfile:///x")) {
            fixture.page("/tv.m3u", broken);
            assertTrue(fixture.update(id) instanceof Reason);
        }
        fixture.pages.clear();
        assertEquals(Reason.SERVER_ERROR, fixture.update(id));
        assertEquals(List.of("A"), fixture.names(CHANNELS));
        assertEquals(1, sources().size());
    }

    @Test
    public void sourceThatCannotBeLoadedIsNotKept() {
        IptvDraft draft = IptvDraft.address("TV", new IptvAccess(fixture.root + "/missing"));
        assertEquals(Reason.SERVER_ERROR, fixture.add(draft));
        assertEquals(List.of(), sources());
        assertTrue(fixture.secrets.values.isEmpty());
    }

    @Test
    public void addsPastedTextAndPickedFile() {
        assertTrue(fixture.add(IptvDraft.text("Text", list("T"))) instanceof IptvResult);
        Uri file = Uri.parse("content://files/list");
        shadowOf(context.getContentResolver())
                .registerInputStream(
                        file,
                        new ByteArrayInputStream(list("F").getBytes(StandardCharsets.UTF_8)));
        assertTrue(fixture.add(IptvDraft.file("File", file.toString())) instanceof IptvResult);
        assertEquals(List.of("T", "F"), fixture.names(CHANNELS));
        assertFalse(sources().get(0).type().updatable());
        assertEquals(
                Reason.INVALID_ADDRESS, fixture.add(IptvDraft.file("X", "file:///data/secret")));
    }

    @Test
    public void credentialsAreNeitherInTheDatabaseNorInTheLog() throws Exception {
        String query = "?username=bob&password=topsecret";
        fixture.page("/get.php", "#EXTM3U\n#EXTINF:-1,A\nhttp://h/live/bob/topsecret/1.ts\n");
        org.robolectric.shadows.ShadowLog.clear();
        fixture.add(IptvDraft.address("TV", new IptvAccess(fixture.root + "/get.php" + query)));
        IptvEntry entry = fixture.page(CHANNELS).get(0);
        List<Stream> streams =
                fixture.<List<Stream>>await(result -> fixture.iptv.streams(entry, result));
        assertEquals("http://h/live/bob/topsecret/1.ts", streams.get(0).address());
        for (String suffix : List.of("", "-wal")) {
            File file = new File(context.getDatabasePath("kadr.db").getPath() + suffix);
            if (!file.exists()) continue;
            String raw = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
            assertFalse(suffix, raw.contains("topsecret"));
        }
        for (var log : org.robolectric.shadows.ShadowLog.getLogs())
            assertFalse(log.msg, log.msg.contains("topsecret"));
    }

    @Test
    public void removingDeletesEverythingAndLeavesOtherSources() {
        long first = ((IptvResult) fixture.add(IptvDraft.text("A", list("A")))).source();
        fixture.add(IptvDraft.text("B", list("B")));
        IptvEntry a = fixture.page(CHANNELS).get(0);
        fixture.<Boolean>await(done -> fixture.iptv.change(c -> c.favorite(a, true), () -> done.accept(true)));
        fixture.<Boolean>await(done -> fixture.iptv.remove(first, () -> done.accept(true)));
        assertEquals(List.of("B"), fixture.names(CHANNELS));
        assertEquals(1, sources().size());
        assertEquals(1, fixture.secrets.values.size());
        var db = fixture.database.getReadableDatabase();
        for (String table : List.of("iptv_channels", "iptv_streams", "iptv_custom"))
            assertEquals(
                    table,
                    table.equals("iptv_custom") ? 0 : 1,
                    android.database.DatabaseUtils.queryNumEntries(db, table));
    }

    @Test
    public void xtreamAccountWorksFromLoginToEpisode() {
        long[] expiry = {4_000_000_000L};
        String[] status = {"Active"};
        fixture.pages.put(
                "/player_api.php",
                query -> {
                    if (!query.contains("password=topsecret")) return "{\"user_info\":{\"auth\":0}}";
                    if (query.endsWith("get_live_streams"))
                        return "[{\"stream_id\":1,\"name\":\"A\",\"epg_channel_id\":\"a\"}]";
                    if (query.endsWith("get_series"))
                        return "[{\"series_id\":4,\"name\":\"Dark\"}]";
                    if (query.contains("get_series_info"))
                        return "{\"episodes\":{\"1\":[{\"id\":9,\"season\":1,\"title\":\"E\"}]}}";
                    if (query.contains("action")) return "[]";
                    return "{\"user_info\":{\"auth\":1,\"max_connections\":\"2\",\"status\":\""
                            + status[0] + "\",\"exp_date\":" + expiry[0] + "}}";
                });
        long now = System.currentTimeMillis();
        String time = java.time.Instant.ofEpochMilli(now).toString().replaceAll("[-T:]|\\..*", "");
        fixture.page(
                "/xmltv.php",
                "<tv><programme channel=\"a\" start=\"" + time + "\"><title>P</title></programme></tv>");
        XtreamAccess wrong = new XtreamAccess(fixture.root, "bob", "wrong");
        XtreamAccess right = new XtreamAccess(fixture.root, "bob", "topsecret");
        var ts = XtreamSource.Format.TS;
        assertEquals(
                Reason.UNAUTHORIZED, fixture.add(IptvDraft.xtream("X", wrong, Map.of(), ts)));
        assertEquals(List.of(), sources());
        IptvDraft draft = IptvDraft.xtream("X", right, Map.of(), ts);
        Account account = new Account("Active", 4_000_000_000_000L, 2, 0);
        assertEquals(
                account,
                fixture.<Object>await(
                        done -> fixture.iptv.check(draft, IptvFixture.listener(done))));
        long id = ((IptvResult) fixture.add(draft)).source();
        assertEquals(account, sources().get(0).account());

        IptvEntry channel = fixture.page(CHANNELS).get(0);
        fixture.<Boolean>await(
                done ->
                        fixture.iptv.changeFormat(
                                id, XtreamSource.Format.HLS, () -> done.accept(true)));
        List<Stream> streams =
                fixture.<List<Stream>>await(result -> fixture.iptv.streams(channel, result));
        assertEquals(fixture.root + "/live/bob/topsecret/1.m3u8", streams.get(0).address());

        IptvEntry dark = fixture.page(IptvFilter.of(IptvKind.SERIES)).get(0);
        for (int i = 0; i < 2; i++) {
            Object seasons =
                    fixture.<Object>await(
                            done -> fixture.iptv.seasons(dark, IptvFixture.listener(done)));
            Season first = (Season) ((List<?>) seasons).get(0);
            assertEquals("E", first.episodes().get(0).title());
        }
        fixture.<Object>await(done -> fixture.iptv.completeGuides(IptvFixture.listener(done)));
        List<Programme> programmes =
                fixture.<List<Programme>>await(
                        done ->
                                fixture.iptv.guides(
                                        g -> g.programmes(channel, now, now + 1), null, done));
        assertEquals("P", programmes.get(0).title());

        status[0] = "Expired";
        assertEquals(Reason.EXPIRED, fixture.update(id));
        assertEquals("Expired", sources().get(0).account().status());
        assertEquals(List.of("A"), fixture.names(CHANNELS));
    }

    private void edit(java.util.function.Consumer<Runnable> change) {
        fixture.<Boolean>await(done -> change.accept(() -> done.accept(true)));
    }

    @Test
    public void sourcesCanBeSortedTurnedOffAndConfigured() {
        long a = ((IptvResult) fixture.add(IptvDraft.text("A", list("A")))).source();
        long b = ((IptvResult) fixture.add(IptvDraft.text("B", list("B")))).source();
        edit(done -> fixture.iptv.reorder(List.of(b, a), done));
        assertEquals(List.of("B", "A"), sources().stream().map(IptvSourceInfo::name).toList());
        assertEquals(List.of("B", "A"), fixture.names(CHANNELS));
        edit(done -> fixture.iptv.enable(b, false, done));
        assertEquals(List.of("A"), fixture.names(CHANNELS));
        assertFalse(sources().get(0).enabled());
        IptvOptions options =
                new IptvOptions(6, true, 45, 2, 1500, "http://r:4022", "p:80", true);
        edit(done -> fixture.iptv.changeOptions(a, options, done));
        assertEquals(options, sources().get(1).options());
        assertEquals(2, sources().get(1).connections());
        assertEquals(IptvOptions.DEFAULT, IptvOptions.read("damaged"));
    }

    @Test
    public void failureOfTheLastUpdateIsRemembered() {
        fixture.page("/tv", list("A"));
        IptvDraft draft = IptvDraft.address("TV", new IptvAccess(fixture.root + "/tv"));
        long id = ((IptvResult) fixture.add(draft)).source();
        assertNull(sources().get(0).failure());
        fixture.page("/tv", "nonsense");
        fixture.update(id);
        assertEquals(Reason.WRONG_FORMAT, sources().get(0).failure());
        assertTrue(fixture.iptv.updating().isEmpty());
        fixture.page("/tv", list("A"));
        fixture.update(id);
        assertNull(sources().get(0).failure());
    }

    @Test
    public void onlyDueSourcesAreUpdatedByItself() {
        int[] requests = new int[2];
        for (int i = 0; i < 2; i++) {
            int index = i;
            fixture.pages.put(
                    "/" + i,
                    query -> {
                        requests[index]++;
                        return list("A");
                    });
            fixture.add(IptvDraft.address("TV", new IptvAccess(fixture.root + "/" + i)));
        }
        edit(done -> fixture.iptv.updateDue(false, done));
        assertArrayEquals(new int[] {1, 1}, requests);
        fixture.database.getWritableDatabase().execSQL("UPDATE iptv_sources SET attempted = 0");
        long wifi = sources().get(0).id();
        edit(
                done ->
                        fixture.iptv.changeOptions(
                                wifi, new IptvOptions(24, true, 30, 0, 0, "", "", false), done));
        edit(done -> fixture.iptv.updateDue(true, done));
        assertArrayEquals(new int[] {1, 2}, requests);
        edit(done -> fixture.iptv.updateDue(false, done));
        assertArrayEquals(new int[] {2, 2}, requests);
    }

    @Test
    public void updatesArePlannedWithTheSystem() {
        var scheduler = context.getSystemService(android.app.job.JobScheduler.class);
        fixture.add(IptvDraft.text("Text", list("A")));
        assertTrue(scheduler.getAllPendingJobs().isEmpty());
        fixture.page("/tv", list("A"));
        fixture.add(IptvDraft.address("TV", new IptvAccess(fixture.root + "/tv")));
        var job = scheduler.getAllPendingJobs().get(0);
        assertEquals(24 * 3_600_000L, job.getIntervalMillis());
        assertTrue(job.isPersisted());
        long id = sources().get(1).id();
        edit(
                done ->
                        fixture.iptv.changeOptions(
                                id, new IptvOptions(0, false, 30, 0, 0, "", "", false), done));
        assertTrue(scheduler.getAllPendingJobs().isEmpty());
    }

    @Test
    public void listIsLoadedThroughProxy() {
        // The local server answers any address, as a proxy would.
        fixture.page("/tv", list("A"));
        long id =
                ((IptvResult)
                                fixture.add(
                                        IptvDraft.address(
                                                "TV", new IptvAccess(fixture.root + "/tv"))))
                        .source();
        edit(
                done ->
                        fixture.iptv.changeAccess(
                                id, new IptvAccess("http://nowhere.invalid/tv"), done));
        assertEquals(Reason.UNREACHABLE, fixture.update(id));
        String proxy = fixture.root.replace("http://", "");
        edit(
                done ->
                        fixture.iptv.changeOptions(
                                id, new IptvOptions(0, false, 5, 0, 0, "", proxy, false), done));
        assertTrue(fixture.update(id) instanceof IptvResult);
    }

    @Test
    @Config(application = Kadr.class)
    public void appStartsWithoutAnySource() {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        Startup.finish(app);
        assertNotNull(app.iptv);
    }
}
