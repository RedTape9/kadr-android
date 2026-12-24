package dev.kadr;

import static org.junit.Assert.*;

import android.app.Application;
import android.database.DatabaseUtils;

import dev.kadr.iptv.*;
import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class IptvGuidesTest {
    private static final long HOUR = 3_600_000;
    private static final long NOW = System.currentTimeMillis() / HOUR * HOUR;
    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);
    private IptvFixture fixture;

    @Before
    public void open() throws IOException {
        fixture = new IptvFixture(RuntimeEnvironment.getApplication());
    }

    @After
    public void close() {
        fixture.close();
    }

    private static String time(long at) {
        return DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
                .withZone(ZoneId.of("Europe/Berlin"))
                .format(Instant.ofEpochMilli(at));
    }

    private static String channel(String id, String name) {
        return "<channel id=\"" + id + "\"><display-name>" + name + "</display-name></channel>";
    }

    /** From hour to hour, relative to now; without end if both are the same. */
    private static String programme(String channel, String title, double from, double to) {
        return "<programme channel=\"" + channel + "\" start=\"" + time(NOW + (long) (from * HOUR))
                + (from == to ? "" : "\" stop=\"" + time(NOW + (long) (to * HOUR)))
                + "\"><title>" + title + "</title></programme>";
    }

    private void guide(String path, String... parts) {
        fixture.page(path, "<tv>" + String.join("", parts) + "</tv>");
    }

    private long addGuide(String path) {
        Object result =
                fixture.<Object>await(
                        done ->
                                fixture.iptv.addGuide(
                                        path,
                                        new IptvAccess(fixture.root + path),
                                        IptvFixture.listener(done)));
        return ((GuideResult) result).guide();
    }

    private Object updateGuide(long id) {
        return fixture.<Object>await(
                done -> fixture.iptv.updateGuide(id, IptvFixture.listener(done)));
    }

    private Object completeGuides() {
        return fixture.<Object>await(
                done -> fixture.iptv.completeGuides(IptvFixture.listener(done)));
    }

    private void change(java.util.function.Consumer<IptvCustom> change) {
        fixture.<Boolean>await(done -> fixture.iptv.change(change, () -> done.accept(true)));
    }

    private <T> T guides(java.util.function.Function<IptvGuides, T> query) {
        return fixture.<T>await(done -> fixture.iptv.guides(query, null, done));
    }

    private long source(String list) {
        return ((IptvResult) fixture.add(IptvDraft.text("TV", "#EXTM3U\n" + list))).source();
    }

    private static String entry(String attributes, String name) {
        return "#EXTINF:-1 " + attributes + "," + name + "\nhttp://h/" + name.hashCode() + "\n";
    }

    private IptvEntry entry(String name) {
        return fixture.page(CHANNELS.search(name)).get(0);
    }

    /** Titles from hour to hour. */
    private List<String> titles(String name, double from, double to) {
        IptvEntry entry = entry(name);
        return guides(
                g ->
                        g.programmes(entry, NOW + (long) (from * HOUR), NOW + (long) (to * HOUR))
                                .stream()
                                .map(Programme::title)
                                .toList());
    }

    @Test
    public void assignsByIdentifierThenNameThenHand() {
        source(entry("tvg-id=\"ARD.de\"", "Erstes") + entry("", "DE: ZDF HD") + entry("", "Lokal"));
        guide(
                "/g",
                channel("ard.de", "ZDF"),
                channel("2", "ZDF"),
                channel("x", "Regional"),
                programme("ard.de", "A", 0, 1),
                programme("2", "Z", 0, 1),
                programme("x", "R", 0, 1));
        long guide = addGuide("/g");
        assertEquals(List.of("A"), titles("erstes", 0, 1));
        assertEquals(1, titles("zdf", 0, 1).size());
        assertEquals(List.of(), titles("lokal", 0, 1));

        GuideChannel regional = guides(g -> g.channels(guide, "regio", 0, 9)).get(0);
        assertFalse(regional.stored());
        assertEquals(List.of(), guides(IptvGuides::incomplete));
        IptvEntry local = entry("lokal");
        change(c -> c.assignGuide(local, regional));
        assertEquals(List.of(guide), guides(IptvGuides::incomplete));
        assertEquals(1, ((List<?>) completeGuides()).size());
        assertEquals(List.of("R"), titles("lokal", 0, 1));
        assertEquals("x", guides(g -> g.assigned(local)).key());
        change(c -> c.assignGuide(local, null));
        assertEquals(List.of(), titles("lokal", 0, 1));
    }

    @Test
    public void respectsPriorityOfGuidesAndSkipsEmptyOnes() {
        source(entry("tvg-id=\"a\"", "A"));
        guide("/1", channel("a", "A"), programme("a", "First", 0, 1));
        guide("/2", channel("a", "A"), programme("a", "Second", 0, 1));
        guide("/3", channel("a", "A"));
        long first = addGuide("/1");
        long second = addGuide("/2");
        long empty = addGuide("/3");
        guides(
                g -> {
                    g.reorder(List.of(empty, first, second));
                    return 0;
                });
        assertEquals(List.of("First"), titles("a", 0, 1));
        guides(
                g -> {
                    g.reorder(List.of(empty, second, first));
                    return 0;
                });
        assertEquals(List.of("Second"), titles("a", 0, 1));
        assertEquals(List.of(empty, second, first), guides(g -> g.list().stream().map(GuideInfo::id).toList()));
        fixture.<Boolean>await(done -> fixture.iptv.removeGuide(second, () -> done.accept(true)));
        assertEquals(List.of("First"), titles("a", 0, 1));
        assertEquals(2, fixture.secrets.values.keySet().stream().filter(k -> k.startsWith("guide/")).count());
    }

    @Test
    public void shiftsTimesByGuideListAndUser() {
        source(entry("tvg-id=\"a\" tvg-shift=\"2\"", "A"));
        guide("/g", channel("a", "A"), programme("a", "P", 0, 1));
        long guide = addGuide("/g");
        IptvEntry a = entry("a");
        assertEquals(NOW + 2 * HOUR, guides(g -> g.programmes(a, NOW, NOW + 9 * HOUR)).get(0).start());
        guides(
                g -> {
                    g.shift(guide, -30);
                    return 0;
                });
        assertEquals(List.of(), titles("a", 0, 1.5));
        assertEquals(List.of("P"), titles("a", 1.5, 2));
        change(c -> c.shift(a, 0));
        assertEquals(List.of("P"), titles("a", -0.5, 0));
    }

    @Test
    public void guideNamedByListOnlyAppliesToItsChannels() {
        guide("/g", channel("a", "A"), programme("a", "P", 0, 1));
        fixture.page("/tv", "#EXTM3U url-tvg=\"" + fixture.root + "/g\"\n" + entry("tvg-id=\"a\"", "Mine"));
        IptvAccess access = new IptvAccess(fixture.root + "/tv");
        long source = ((IptvResult) fixture.add(IptvDraft.address("TV", access))).source();
        source(entry("tvg-id=\"a\"", "Other"));
        assertEquals(1, ((List<?>) completeGuides()).size());
        assertEquals(List.of("P"), titles("mine", 0, 1));
        assertEquals(List.of(), titles("other", 0, 1));

        GuideInfo known = guides(IptvGuides::list).get(0);
        fixture.update(source);
        assertEquals(List.of(known), guides(IptvGuides::list));
        assertEquals(List.of("P"), titles("mine", 0, 1));
        fixture.page("/tv", "#EXTM3U\n" + entry("tvg-id=\"a\"", "Mine"));
        fixture.update(source);
        assertEquals(List.of(), guides(IptvGuides::list));
        assertEquals(0, DatabaseUtils.queryNumEntries(fixture.database.getReadableDatabase(), "programmes"));
    }

    @Test
    public void completesMissingEnds() {
        source(entry("tvg-id=\"a\"", "A"));
        guide(
                "/g",
                programme("a", "Last", 20, 20),
                programme("a", "Second", 1.5, 1.5),
                programme("a", "First", 0, 0));
        addGuide("/g");
        IptvEntry a = entry("a");
        List<Long> stops =
                guides(g -> g.programmes(a, NOW, NOW + 48 * HOUR)).stream()
                        .map(p -> p.stop() - NOW)
                        .toList();
        assertEquals(List.of(HOUR * 3 / 2, HOUR * 15 / 2, HOUR * 21), stops);
    }

    @Test
    public void keepsPastForCatchupOnlyAndDropsOldProgrammes() {
        source(entry("tvg-id=\"a\" catchup=\"shift\" catchup-days=\"3\"", "A"));
        guide(
                "/g",
                programme("a", "Too old", -100, -99),
                programme("a", "Yesterday", -30, -29),
                programme("a", "Overlap", -2, 0.5),
                programme("a", "Too far", 24 * 20, 24 * 20 + 1));
        long guide = addGuide("/g");
        assertEquals(List.of("Yesterday", "Overlap"), titles("a", -200, 1000));
        guide("/g", programme("a", "Now", 0, 1), programme("a", "Next", 1, 2));
        updateGuide(guide);
        assertEquals(List.of("Yesterday", "Overlap", "Now", "Next"), titles("a", -200, 1000));
        IptvEntry a = entry("a");
        assertEquals(NOW, guides(g -> g.programmes(a, NOW - 1, NOW)).get(0).stop());
        guides(
                g -> {
                    g.prune(NOW + 60 * HOUR);
                    return 0;
                });
        assertEquals(List.of("Overlap", "Now", "Next"), titles("a", -200, 1000));
    }

    @Test
    public void failedUpdateKeepsOldGuide() {
        source(entry("tvg-id=\"a\"", "A"));
        guide("/g", programme("a", "P", 0, 1));
        long guide = addGuide("/g");
        fixture.page("/g", "<tv>" + programme("a", "Cut", 0, 1).repeat(800));
        assertEquals(Reason.DAMAGED, updateGuide(guide));
        assertEquals(List.of("P"), titles("a", 0, 1));
        assertEquals(1, DatabaseUtils.queryNumEntries(fixture.database.getReadableDatabase(), "programmes"));
        guide("/bad");
        fixture.pages.remove("/bad");
        Object failed =
                fixture.<Object>await(
                        done ->
                                fixture.iptv.addGuide(
                                        "x",
                                        new IptvAccess(fixture.root + "/bad"),
                                        IptvFixture.listener(done)));
        assertEquals(Reason.SERVER_ERROR, failed);
        assertEquals(1, guides(IptvGuides::list).size());
    }

    @Test
    public void searchFindsRunningAndComingProgrammes() {
        source(entry("tvg-id=\"a\" tvg-shift=\"1\"", "A") + entry("", "B"));
        guide(
                "/g",
                channel("b", "B"),
                programme("a", "Über Tatort", -5, -4),
                programme("a", "Tatort: Köln", -1, 1),
                programme("b", "Alter TATORT", 5, 6),
                programme("b", "Krimi", 6, 7));
        addGuide("/g");
        List<IptvGuides.Hit> hits = guides(g -> g.search("tatort", NOW, 10));
        assertEquals(
                List.of("A: Tatort: Köln", "B: Alter TATORT"),
                hits.stream().map(h -> h.channel().name() + ": " + h.programme().title()).toList());
        assertEquals(NOW, hits.get(0).programme().start());
        assertEquals(1, guides(g -> g.search("koln", NOW, 10)).size());
        assertEquals(0, guides(g -> g.search(" ", NOW, 10)).size());
    }

    @Test
    public void largeGuideForManyChannelsStaysQuick() {
        StringBuilder list = new StringBuilder();
        StringBuilder guide = new StringBuilder("<tv>");
        for (int i = 0; i < 1000; i++) {
            list.append(entry("tvg-id=\"c" + i + "\"", "Sender " + i));
            guide.append(channel("c" + i, "Sender " + i)).append(channel("u" + i, "Unknown " + i));
        }
        for (int i = 0; i < 1000; i++)
            for (int hour = 0; hour < 48; hour++)
                guide.append(programme("c" + i, "P", hour, hour + 1))
                        .append(programme("u" + i, "P", hour, hour + 1));
        source(list.toString());
        fixture.page("/g", guide.append("</tv>").toString());
        long before = System.nanoTime();
        addGuide("/g");
        long imported = System.nanoTime();
        List<IptvEntry> page = fixture.page(CHANNELS);
        var found = guides(g -> g.programmes(page, NOW, NOW + 3 * HOUR));
        long millis = (System.nanoTime() - imported) / 1_000_000;
        System.out.println("Guide ms " + (imported - before) / 1_000_000 + ", query ms " + millis);
        assertEquals(100, found.size());
        assertEquals(3, found.get(page.get(7)).size());
        assertTrue("Took " + millis, millis < 1500);
        assertEquals(48_000, DatabaseUtils.queryNumEntries(fixture.database.getReadableDatabase(), "programmes"));
    }
}
