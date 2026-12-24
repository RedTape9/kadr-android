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

    private List<IptvPlayable> streams(IptvEntry entry) {
        return fixture.<List<IptvPlayable>>await(
                result -> fixture.iptv.streams(entry, 0, result));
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
        assertEquals("http://h/live/bob/topsecret/1.ts", streams(entry).get(0).stream().address());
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
        assertEquals(
                fixture.root + "/live/bob/topsecret/1.m3u8",
                streams(channel).get(0).stream().address());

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

    private static String channel(String attributes, String name, String address) {
        return "#EXTINF:-1 " + attributes + "," + name + "\n" + address + "\n";
    }

    private List<String> addresses(IptvEntry entry) {
        return streams(entry).stream().map(s -> s.stream().address()).toList();
    }

    private void change(java.util.function.Consumer<IptvCustom> change) {
        edit(done -> fixture.iptv.change(change, done));
    }

    @Test
    public void channelAppearsInAllItsGroups() {
        String list =
                "#EXTM3U\n"
                        + channel("group-title=\"News;Sport\"", "A", "http://h/a")
                        + channel("group-title=\"Sport\"", "B", "http://h/b")
                        + channel("group-title=\"News\"", "C", "http://h/c");
        fixture.add(IptvDraft.text("TV", list));
        List<IptvEntry> groups = fixture.page(IptvFilter.groups(Group.Kind.CHANNEL));
        assertEquals(List.of("News", "Sport"), groups.stream().map(IptvEntry::name).toList());
        assertEquals(List.of("A", "C"), fixture.names(CHANNELS.group(groups.get(0).id())));
        assertEquals(List.of("A", "B"), fixture.names(CHANNELS.group(groups.get(1).id())));
        change(c -> c.hide(groups.get(0), true));
        assertEquals("A is still visible in Sport", List.of("A", "B"), fixture.names(CHANNELS));
        change(c -> c.hide(groups.get(1), true));
        assertEquals(List.of(), fixture.names(CHANNELS));
    }

    @Test
    public void qualitiesOfTheSameChannelBecomeOne() {
        String list =
                "#EXTM3U\n"
                        + channel("", "DE: ARD SD", "http://h/sd")
                        + channel("", "UK: ARD", "http://h/uk")
                        + channel("", "DE: ARD FHD", "http://h/fhd")
                        + channel("", "DE: ARD HD", "http://h/hd");
        long id = ((IptvResult) fixture.add(IptvDraft.text("TV", list))).source();
        assertEquals(4, fixture.page(CHANNELS).size());
        IptvOptions merge = new IptvOptions(0, false, 30, 0, 0, "", "", true);
        edit(done -> fixture.iptv.changeOptions(id, merge, done));
        assertEquals(List.of("DE: ARD SD", "UK: ARD"), fixture.names(CHANNELS));
        IptvEntry ard = fixture.page(CHANNELS).get(0);
        assertEquals(List.of("http://h/fhd", "http://h/hd", "http://h/sd"), addresses(ard));
        assertEquals(List.of("http://h/uk"), addresses(fixture.page(CHANNELS).get(1)));
        edit(done -> fixture.iptv.changeOptions(id, IptvOptions.DEFAULT, done));
        assertEquals(4, fixture.page(CHANNELS).size());
    }

    @Test
    public void channelsOfDifferentSourcesCanBeCombinedByHand() {
        fixture.page("/a", "#EXTM3U\n" + channel("", "One", "http://a/1"));
        IptvDraft draft = IptvDraft.address("A", new IptvAccess(fixture.root + "/a"));
        long id = ((IptvResult) fixture.add(draft)).source();
        fixture.add(IptvDraft.text("B", "#EXTM3U\n" + channel("", "Eins", "http://b/1")));
        change(c -> c.merge(fixture.page(CHANNELS)));
        for (int i = 0; i < 2; i++) {
            assertEquals(List.of("One"), fixture.names(CHANNELS));
            assertEquals(
                    List.of("http://a/1", "http://b/1"),
                    addresses(fixture.page(CHANNELS).get(0)));
            fixture.update(id);
        }
        IptvEntry main = fixture.page(CHANNELS).get(0);
        edit(done -> fixture.iptv.enable(id, false, done));
        assertEquals("The other one has to stand in", List.of("Eins"), fixture.names(CHANNELS));
        edit(done -> fixture.iptv.enable(id, true, done));
        change(c -> c.separate(main));
        assertEquals(List.of("One", "Eins"), fixture.names(CHANNELS));
    }

    @Test
    public void rulesCleanNamesButKeepOwnOnes() {
        fixture.add(
                IptvDraft.text(
                        "TV",
                        "#EXTM3U\n"
                                + channel("", "DE | ARD FHD", "http://h/1")
                                + channel("", "DE | ZDF HD", "http://h/2")));
        IptvEntry zdf = fixture.page(CHANNELS).get(1);
        change(c -> c.rename(zdf, "DE | Mein ZDF"));
        NameRules rules = new NameRules(true, true, false, List.of());
        edit(done -> fixture.iptv.rules(rules, done));
        assertEquals(List.of("ARD", "DE | Mein ZDF"), fixture.names(CHANNELS));
        change(c -> c.rename(zdf, null));
        assertEquals(List.of("ZDF"), fixture.names(CHANNELS.search("zdf")));
        fixture.add(IptvDraft.text("B", "#EXTM3U\n" + channel("", "FR | TF1 HD", "http://h/3")));
        assertEquals(List.of("TF1"), fixture.names(CHANNELS.search("tf1")));
        edit(done -> fixture.iptv.rules(NameRules.NONE, done));
        assertEquals("DE | ARD FHD", fixture.names(CHANNELS).get(0));
    }

    @Test
    public void manyChannelsCanBeChangedAtOnce() {
        fixture.add(IptvDraft.text("TV", list("B1", "A1", "C1")));
        change(c -> c.renumber(fixture.page(CHANNELS), 10));
        change(c -> c.replace(fixture.page(CHANNELS), "1", ""));
        List<IptvEntry> all = fixture.page(CHANNELS);
        assertEquals(List.of(10, 11, 12), all.stream().map(IptvEntry::number).toList());
        change(c -> c.reorder(List.of(all.get(1), all.get(0), all.get(2))));
        assertEquals(List.of("A", "B", "C"), fixture.names(CHANNELS));
        change(c -> c.all(all.subList(0, 2), each -> c.hide(each, true)));
        assertEquals(List.of("C"), fixture.names(CHANNELS));
    }

    private <T> T lists(java.util.function.Function<IptvLists, T> change) {
        return fixture.<T>await(done -> fixture.iptv.lists(change, null, done));
    }

    @Test
    public void ownGroupsKeepTheirOrderAndHiddenChannels() {
        fixture.page("/tv", list("A", "B", "C"));
        IptvDraft draft = IptvDraft.address("TV", new IptvAccess(fixture.root + "/tv"));
        long source = ((IptvResult) fixture.add(draft)).source();
        List<IptvEntry> all = fixture.page(CHANNELS);
        long list = lists(l -> l.create("Abends"));
        lists(l -> { l.add(list, List.of(all.get(2), all.get(0))); return 0; });
        change(c -> c.hide(all.get(2), true));
        fixture.update(source);
        assertEquals(List.of("A", "B"), fixture.names(CHANNELS));
        List<IptvEntry> own = fixture.page(CHANNELS.list(list));
        assertEquals(List.of("C", "A"), own.stream().map(IptvEntry::name).toList());
        lists(l -> { l.reorder(list, List.of(own.get(1), own.get(0))); return 0; });
        assertEquals(List.of("A", "C"), fixture.names(CHANNELS.list(list)));
        lists(l -> { l.remove(list, List.of(own.get(1))); return 0; });
        assertEquals(List.of("C"), fixture.names(CHANNELS.list(list)));
        lists(l -> { l.delete(list); return 0; });
        assertEquals(List.of(), lists(IptvLists::list));
    }

    @Test
    public void remembersTheLastFiftyChannels() {
        String[] names = new String[60];
        for (int i = 0; i < 60; i++) names[i] = "S" + i;
        fixture.add(IptvDraft.text("TV", list(names)));
        List<IptvEntry> all = fixture.page(CHANNELS);
        for (int i = 0; i < 60; i++) {
            int index = i;
            lists(l -> { l.watched(all.get(index), 1000 + index); return 0; });
        }
        lists(l -> { l.watched(all.get(20), 5000); return 0; });
        List<String> recent = fixture.names(CHANNELS.watched());
        assertEquals(50, recent.size());
        assertEquals(List.of("S20", "S59", "S58"), recent.subList(0, 3));
    }

    @Test
    @Config(application = Kadr.class)
    public void appStartsWithoutAnySource() {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        Startup.finish(app);
        assertNotNull(app.iptv);
    }
}
