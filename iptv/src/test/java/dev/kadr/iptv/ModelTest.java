package dev.kadr.iptv;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class ModelTest {
    @Test
    public void searchIgnoresCaseAccentsAndSpaces() {
        assertEquals("tele zurich", Names.search("  Télé \u00a0 ZÜRICH "));
        assertEquals("россия 1", Names.search("Россия 1"));
        assertEquals("strasse", Names.search("Straße"));
    }

    @Test
    public void guideNamesIgnoreCountryQualityAndPunctuation() {
        for (String name :
                List.of("Das Erste", "DE: Das Erste HD", "|DE| Das-Erste [1080p]", "das erste (H.265) FHD"))
            assertEquals(name, "daserste", Names.match(name));
        assertEquals("rtl+1", Names.match("RTL +1"));
        assertNotEquals(Names.match("Sport 1"), Names.match("Sport 2"));
        assertEquals("hd", Names.match("HD"));
        assertEquals("первыи", Names.match("Первый HD"));
    }

    @Test
    public void rulesRemoveAdditionsButNeverTheWholeName() {
        NameRules all = new NameRules(true, true, true, List.of("backup"));
        assertEquals("Das Erste", all.apply("DE | Das Erste FHD [Backup]"));
        assertEquals("Das Erste", all.apply("|DE| Das Erste (H.265) BACKUP"));
        assertEquals("Первый", all.apply("RU: Первый HD"));
        assertEquals("HD", all.apply("HD"));
        assertEquals("Backup", all.apply("Backup"));
        assertEquals("A (B) HD", NameRules.NONE.apply("A (B) HD"));
    }

    @Test
    public void variantsAreRecognizedPerCountryAndOrderedByQuality() {
        assertEquals(Names.same("DE: Sport 1 FHD"), Names.same("DE: Sport 1"));
        assertNotEquals(Names.same("DE: Sport 1"), Names.same("UK: Sport 1"));
        assertNotEquals(Names.same("Sky (Bundesliga)"), Names.same("Sky"));
        List<String> labels = List.of("SD", "4K", "", "HD", "FHD");
        assertEquals(
                List.of("4K", "FHD", "HD", "", "SD"), Qualities.order(labels, l -> l, 0));
        assertEquals(
                List.of("HD", "", "SD", "FHD", "4K"), Qualities.order(labels, l -> l, 720));
    }

    @Test
    public void findsQuality() {
        assertEquals("FHD", Names.quality("ARD FHD"));
        assertEquals("", Names.quality("HDtv Shop"));
    }

    @Test
    public void keysDoNotDependOnAddressOrGroup() {
        StableKeys first = new StableKeys();
        StableKeys second = new StableKeys();
        second.channel("", "New channel", "News");
        assertEquals(
                first.channel("ard.de", "Das Erste", "TV"),
                second.channel("ARD.de", "das  erste", "Germany"));
    }

    @Test
    public void repeatedChannelIsVariantInSameGroupAndOwnEntryInAnother() {
        StableKeys keys = new StableKeys();
        String key = keys.channel("a", "A", "TV");
        assertEquals(key, keys.channel("a", "A", "TV"));
        String other = keys.channel("a", "A", "Sport");
        assertNotEquals(key, other);
        assertEquals(other, keys.channel("a", "A", "Sport"));
        assertNotEquals(keys.unique("", "Film"), keys.unique("", "Film"));
    }

    @Test
    public void streamExtrasSurviveStoring() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", "A: b=c");
        headers.put("Cookie", "a=1; b=2");
        Stream stream =
                new Stream("http://h/1", "HD", headers, Map.of("network-caching", "1000"));
        assertEquals(stream, Stream.restore("http://h/1", "HD", stream.extras()));
        assertEquals(new Stream("x"), Stream.restore("x", "", new Stream("x").extras()));
        assertEquals(
                List.of(":http-user-agent=A: b=c", ":network-caching=1000"), stream.vlcOptions());
    }

    @Test
    public void extrasCannotSmuggleInLinesOrDangerousOptions() {
        Stream stream =
                new Stream(
                        "x",
                        "",
                        Map.of("Referer", "a\r\nX-Evil: 1"),
                        Map.of("sout", "#file{dst=/x}"));
        assertEquals(1, Stream.restore("x", "", stream.extras()).headers().size());
        assertFalse(stream.vlcOptions().toString().contains("sout"));
    }

    @Test
    public void seasonsAreSorted() {
        List<Episode> episodes = new ArrayList<>();
        for (int[] at : new int[][] {{2, 1}, {1, 2}, {1, 1}})
            episodes.add(new Episode("" + at[0] + at[1], at[0], at[1], "", "", "", 0, new Stream("x")));
        List<Season> seasons = Season.of(episodes);
        assertEquals(List.of("11", "12"), seasons.get(0).episodes().stream().map(Episode::key).toList());
        assertEquals(2, seasons.get(1).number());
    }

    @Test
    public void cancelledTaskStopsAndAborts() throws Exception {
        Task task = new Task();
        var aborted = new java.util.concurrent.CountDownLatch(1);
        task.onCancel(aborted::countDown);
        task.check();
        task.cancel();
        assertTrue(aborted.await(5, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(
                IptvException.Reason.CANCELLED,
                assertThrows(IptvException.class, task::check).reason());
    }
}
