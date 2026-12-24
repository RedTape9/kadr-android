package dev.kadr.iptv;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.Test;

import java.io.*;
import java.nio.charset.Charset;
import java.util.*;
import java.util.function.IntFunction;
import java.util.zip.*;

public class M3uSourceTest {
    private final Recorder found = new Recorder();
    private int skipped;

    private void load(String text) throws IOException {
        load(text.getBytes(UTF_8), "");
    }

    private void load(byte[] bytes, String address) throws IOException {
        skipped = new M3uSource(task -> new ByteArrayInputStream(bytes), address).load(found, new Task());
    }

    private static void refused(Reason reason, String text) {
        IptvException failure =
                assertThrows(IptvException.class, () -> new M3uSourceTest().load(text));
        assertEquals(reason, failure.reason());
    }

    @Test
    public void readsAllAttributes() throws Exception {
        load(
                """
                #EXTM3U url-tvg="http://e/1.xml.gz,https://e/2.xml" x-tvg-url="http://ignored"
                #EXTINF:-1 tvg-id="ard.de" tvg-name="Das Erste" tvg-logo="http://l/a,b.png" \
                tvg-chno="12" tvg-shift="-1.5" group-title="News, DE" catchup="Append" \
                catchup-source="?utc=${start}" catchup-days="7",ARD, HD
                http://h/1.ts
                #EXTINF:0 radio="true" timeshift="3",Radio
                #EXTGRP:Hörfunk
                rtmp://h/radio
                """);
        assertEquals(List.of("http://e/1.xml.gz", "https://e/2.xml"), found.guides);
        Channel ard = found.channels.get(0);
        assertEquals("ARD, HD", ard.name());
        assertEquals("ard.de", ard.guideId());
        assertEquals("Das Erste", ard.guideName());
        assertEquals("http://l/a,b.png", ard.logo());
        assertEquals(12, ard.number());
        assertEquals(-90, ard.shiftMinutes());
        assertEquals(new Catchup("append", "?utc=${start}", 7), ard.catchup());
        assertEquals("HD", ard.streams().get(0).label());
        assertEquals("http://h/1.ts", ard.streams().get(0).address());
        Channel radio = found.channels.get(1);
        assertTrue(radio.radio());
        assertEquals(new Catchup("shift", "", 3), radio.catchup());
        assertEquals(
                List.of("News, DE", "Hörfunk"), found.groups.stream().map(Group::title).toList());
        assertEquals(List.of(found.groups.get(1).key()), radio.groups());
        assertEquals(0, skipped);
    }

    @Test
    public void readsPlayerOptionsAndAppendedHeaders() throws Exception {
        load(
                """
                #EXTM3U
                #EXTINF:-1,A
                #EXTVLCOPT:http-user-agent=Mozilla/5.0 (X; Y)
                #EXTVLCOPT:http-referrer=http://r/
                #EXTVLCOPT:network-caching=1000
                #EXTVLCOPT:sout=#file{dst=/sdcard/x}
                #KODIPROP:inputstream.adaptive.stream_headers=Cookie=a%3D1
                http://h/1
                #EXTINF:-1,B
                http://h/2.m3u8|User-Agent=My%20Agent&Referer=http://r/?a=b&Bad Name=x&Cookie=k=v
                #EXTINF:-1,C
                http://h/3
                """);
        Stream a = found.channels.get(0).streams().get(0);
        assertEquals(
                Map.of("User-Agent", "Mozilla/5.0 (X; Y)", "Referer", "http://r/", "Cookie", "a=1"),
                a.headers());
        assertEquals(Map.of("network-caching", "1000"), a.options());
        Stream b = found.channels.get(1).streams().get(0);
        assertEquals("http://h/2.m3u8", b.address());
        assertEquals(
                Map.of("User-Agent", "My Agent", "Referer", "http://r/?a=b", "Cookie", "k=v"),
                b.headers());
        assertEquals(new Stream("http://h/3"), found.channels.get(2).streams().get(0));
    }

    @Test
    public void toleratesDamagedLinesAndCountsThem() throws Exception {
        load(
                """
                #EXTM3U
                #EXTINF:-1,No address
                #EXTINF tvg-id="x"
                #EXTINF:-1 tvg-name="Quote "in" name" group-title=TV,Good
                http://h/1
                #EXTINF:-1,Local
                file:///sdcard/secret.mp4
                #EXTINF:-1,Script
                javascript:alert(1)
                #EXTINF:-1,Relative without base
                sub/2.ts
                #EXTINF:abc
                http://h/path/name.ts?token=1
                http://h/bare
                #EXTINF:-1 tvg-id="unclosed,Lost
                """);
        assertEquals(
                List.of("Good", "name.ts", "bare"),
                found.channels.stream().map(Channel::name).toList());
        assertEquals("Quote \"in\" name", found.channels.get(0).guideName());
        assertEquals(List.of("tv"), found.channels.get(0).groups());
        assertEquals(5, skipped);
    }

    @Test
    public void channelCanBelongToSeveralGroups() throws Exception {
        load("#EXTM3U\n#EXTINF:-1 group-title=\"News; Sport;news;\",A\nhttp://h/1");
        assertEquals(List.of("news", "sport"), found.channels.get(0).groups());
        assertEquals(List.of("News", "Sport"), found.groups.stream().map(Group::title).toList());
    }

    @Test
    public void completesRelativeAddresses() throws Exception {
        load("#EXTM3U\n#EXTINF:-1,A\n../x/1 a.ts".getBytes(UTF_8), "http://h/lists/tv.m3u?k=1");
        assertEquals("http://h/x/1%20a.ts", found.channels.get(0).streams().get(0).address());
    }

    @Test
    public void tellsStreamsFromLists() {
        refused(
                Reason.SINGLE_STREAM,
                "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nhttp://h/1.ts");
        refused(
                Reason.SINGLE_STREAM,
                "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nhttp://h/low.m3u8");
        refused(Reason.EMPTY, "#EXTM3U\n");
        refused(Reason.WRONG_FORMAT, "<html><body>Not found</body></html>");
        refused(Reason.WRONG_FORMAT, "");
        refused(Reason.WRONG_FORMAT, "x\n".repeat(1 << 20));
    }

    @Test
    public void readsOldEncodingsAndByteOrderMark() throws Exception {
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        list.write("\ufeff#EXTM3U x-tvg-url=\"http://e\"\r\n".getBytes(UTF_8));
        list.write("#EXTINF:-1,Россия 1 и К\r\nhttp://h/1\r\n".getBytes(Charset.forName("windows-1251")));
        list.write("#EXTINF:-1,Télé Zürich für Öl\rhttp://h/2\r".getBytes(Charset.forName("windows-1252")));
        list.write("#EXTINF:-1,Первый\nhttp://h/3".getBytes(UTF_8));
        load(list.toByteArray(), "");
        assertEquals(List.of("http://e"), found.guides);
        assertEquals(
                List.of("Россия 1 и К", "Télé Zürich für Öl", "Первый"),
                found.channels.stream().map(Channel::name).toList());
    }

    @Test
    public void unpacksGzipAndSurvivesVeryLongLines() throws Exception {
        String picture = "data:image/png;base64," + "A".repeat(500_000);
        String list =
                "#EXTM3U\n#EXTINF:-1 tvg-logo=\"" + picture + "\",A\nhttp://h/1\n#EXTINF:-1,"
                        + "B".repeat(3 << 20) + "\nhttp://h/2\n#EXTINF:-1,C\nhttp://h/3\n";
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(packed)) {
            out.write(list.getBytes(UTF_8));
        }
        load(packed.toByteArray(), "");
        assertEquals(List.of("A", "2", "C"), found.channels.stream().map(Channel::name).toList());
        assertEquals("", found.channels.get(0).logo());
        assertEquals(1, skipped);

        byte[] cut = Arrays.copyOf(packed.toByteArray(), packed.size() / 2);
        assertEquals(
                Reason.DAMAGED,
                assertThrows(IptvException.class, () -> new M3uSourceTest().load(cut, "")).reason());
    }

    @Test
    public void separatesFilmsAndEpisodes() throws Exception {
        load(
                """
                #EXTM3U
                #EXTINF:5400 group-title="Kino",Heat (1995)
                http://h/movie/u/p/1.mkv
                #EXTINF:-1 group-title="Serien",Dark S01E02 Lügen
                http://h/series/u/p/2.mkv
                #EXTINF:-1 group-title="Serien",Dark - s02 e10
                http://h/x/3.mp4?t=1
                #EXTINF:-1,Dark 1x03
                http://h/x/4.mp4
                #EXTINF:-1,24 S1E1 Live
                http://h/5.m3u8
                """);
        Movie heat = found.movies.get(0);
        assertEquals(1995, heat.year());
        assertEquals(5_400_000, heat.duration());
        assertEquals(1, found.series.size());
        assertEquals("Dark", found.series.get(0).name());
        List<Episode> dark = found.episodes.get("dark");
        assertEquals(3, dark.size());
        assertEquals("Lügen", dark.get(0).title());
        assertEquals(2, dark.get(1).season());
        assertEquals(10, dark.get(1).number());
        assertEquals(3, dark.get(2).number());
        assertEquals(1, found.channels.size());
        assertEquals(
                List.of(Group.Kind.MOVIE, Group.Kind.SERIES),
                found.groups.stream().map(Group::kind).toList());
    }

    @Test
    public void credentialsOfTheListAreNotStored() throws Exception {
        String address = "http://h:80/get.php?username=bob&password=s%26cret&type=m3u_plus";
        load(
                """
                #EXTM3U url-tvg="http://h:80/xmltv.php?username=bob&password=s%26cret"
                #EXTINF:-1,A
                http://h:80/live/bob/s%26cret/1.ts
                #EXTINF:-1,B
                http://h:80/play?username=bob&password=s%26cret&id=2
                #EXTINF:-1,C
                http://other/bobby/3
                """
                        .getBytes(UTF_8),
                address);
        String all = found.channels + " " + found.guides;
        assertFalse(all, all.contains("cret"));
        M3uSource source = new M3uSource(Content.text(""), address);
        assertEquals(
                List.of(
                        "http://h:80/live/bob/s%26cret/1.ts",
                        "http://h:80/play?username=bob&password=s%26cret&id=2",
                        "http://other/bobby/3"),
                found.channels.stream()
                        .map(c -> source.resolve(c.streams().get(0)).address())
                        .toList());
        assertEquals(
                "http://h:80/xmltv.php?username=bob&password=s%26cret",
                source.resolve(new Stream(found.guides.get(0))).address());
    }

    @Test
    public void cancellationStopsReading() {
        Task task = new Task();
        task.cancel();
        assertEquals(
                Reason.CANCELLED,
                assertThrows(
                                IptvException.class,
                                () -> new M3uSource(Content.text("#EXTM3U"), "").load(found, task))
                        .reason());
    }

    /** Creates its content while being read, so only the reader needs memory. */
    static InputStream generate(int count, IntFunction<String> part) {
        return new SequenceInputStream(
                new Enumeration<>() {
                    private int next;

                    public boolean hasMoreElements() {
                        return next < count;
                    }

                    public InputStream nextElement() {
                        return new ByteArrayInputStream(part.apply(next++).getBytes(UTF_8));
                    }
                });
    }

    @Test
    public void readsHundredThousandEntriesOfHundredMegabytes() throws Exception {
        String logo = "http://logos/" + "x".repeat(900);
        int[] count = new int[1];
        CatalogSink counter =
                new CatalogSink() {
                    public void group(Group group) {}

                    public void channel(Channel channel) {
                        count[0]++;
                    }

                    public void movie(Movie movie) {}

                    public void series(Series series) {}

                    public void episode(String key, Episode episode) {}

                    public void guide(String address) {}
                };
        Content list =
                task ->
                        generate(
                                100_000,
                                i ->
                                        "#EXTINF:-1 tvg-id=\"" + i + "\" tvg-logo=\"" + logo
                                                + "\" group-title=\"G" + i % 300 + "\",Sender " + i
                                                + "\nhttp://h/" + i + "\n");
        assertEquals(0, new M3uSource(list, "").load(counter, new Task()));
        assertEquals(100_000, count[0]);
    }
}
