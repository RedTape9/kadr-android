package dev.kadr.iptv;

import static java.nio.charset.StandardCharsets.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.Test;
import org.tukaani.xz.*;

import java.io.*;
import java.nio.charset.Charset;
import java.time.*;
import java.util.*;
import java.util.zip.*;

public class XmltvGuideTest {
    private final Map<String, List<String>> channels = new LinkedHashMap<>();
    private final List<Programme> programmes = new ArrayList<>();
    private int skipped;

    private final GuideSink sink =
            new GuideSink() {
                public void channel(String id, List<String> names) {
                    channels.put(id, names);
                }

                public void programme(Programme programme) {
                    programmes.add(programme);
                }
            };

    private void load(byte[] bytes) throws IOException {
        skipped = new XmltvGuide(task -> new ByteArrayInputStream(bytes), "de").load(sink, new Task());
    }

    private void load(String text) throws IOException {
        load(text.getBytes(UTF_8));
    }

    private static Reason refused(byte[] bytes) {
        return assertThrows(IptvException.class, () -> new XmltvGuideTest().load(bytes)).reason();
    }

    private static final String SMALL =
            "<tv><channel id=\"a\"><display-name>A</display-name></channel></tv>";

    @Test
    public void readsChannelsAndProgrammes() throws Exception {
        load(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE tv SYSTEM "xmltv.dtd">
                <tv generator-info-name="x">
                <!-- <channel id="no"/> -->
                <channel id="ard.de"><display-name lang="de">Das Erste</display-name>
                <display-name>ARD &amp; Co</display-name><icon src="http://l"/></channel>
                <programme start="20261224201500 +0100" stop='20261224220000 +0100' channel="ard.de">
                <title lang="en">News</title><title lang="de">Tagesschau</title>
                <sub-title>Teil &#50;</sub-title><desc><![CDATA[<b>Text</b> & mehr]]></desc>
                <credits><actor>Nobody</actor></credits><category>Info</category>
                <episode-num system="xmltv_ns">1 . 4/10 . </episode-num><icon src="https://p"/>
                <rating><value>12</value></rating></programme>
                <programme start="20261224220000 +0100" channel="ard.de"><title>Ende</title></programme>
                </tv>
                """);
        assertEquals(Map.of("ard.de", List.of("Das Erste", "ARD & Co")), channels);
        long start = Instant.parse("2026-12-24T19:15:00Z").toEpochMilli();
        assertEquals(
                new Programme(
                        "ard.de", start, start + 105 * 60_000, "Tagesschau", "Teil 2",
                        "<b>Text</b> & mehr", "Info", "https://p", "S2E5", "12"),
                programmes.get(0));
        assertEquals(0, programmes.get(1).stop());
        assertEquals(0, skipped);
    }

    @Test
    public void unpacksEveryFormat() throws Exception {
        ByteArrayOutputStream gzip = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(gzip)) {
            out.write(SMALL.getBytes(UTF_8));
        }
        ByteArrayOutputStream xz = new ByteArrayOutputStream();
        try (OutputStream out = new XZOutputStream(xz, new LZMA2Options(LZMA2Options.PRESET_MIN))) {
            out.write(SMALL.getBytes(UTF_8));
        }
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(zip)) {
            out.putNextEntry(new ZipEntry("folder/"));
            out.putNextEntry(new ZipEntry("folder/guide.xml"));
            out.write(SMALL.getBytes(UTF_8));
        }
        for (var packed : List.of(gzip, xz, zip)) {
            channels.clear();
            load(packed.toByteArray());
            assertEquals(Set.of("a"), channels.keySet());
            byte[] cut = Arrays.copyOf(packed.toByteArray(), packed.size() / 2);
            assertEquals(Reason.DAMAGED, refused(cut));
        }
    }

    @Test
    public void neitherReadsOtherFilesNorExpandsEntities() throws Exception {
        File secret = File.createTempFile("secret", ".txt");
        try (Writer out = new FileWriter(secret)) {
            out.write("topsecret");
        }
        load(
                "<?xml version=\"1.0\"?><!DOCTYPE tv [<!ENTITY x SYSTEM \"" + secret.toURI()
                        + "\"><!ENTITY a \"]>aaaaaaaaaa\"><!ENTITY b \"&a;&a;&a;\">]>"
                        + "<tv><channel id=\"c\"><display-name>&x;&b;</display-name></channel></tv>");
        assertEquals(List.of("&x;&b;"), channels.get("c"));
        assertTrue(secret.delete());
    }

    @Test
    public void toleratesCommonMistakesAndCountsLostEntries() throws Exception {
        load(
                "\ufeff<tv><channel id=\"a\"><display-name>R & B < 3 \u0001x</display-name></channel>"
                        + "<channel><display-name>None</display-name></channel>"
                        + "<programme start=\"soon\" channel=\"a\"><title>X</title></programme>"
                        + "<programme start=\"20260101\" channel=\"\"><title>X</title></programme>"
                        + "<programme start=\"20260101\" stop=\"20251231\" channel=\"b\"/>"
                        + "<programme start=\"20260102\" channel=\"b\"><title>Open</programme></tv>");
        assertEquals(List.of("R & B < 3 x"), channels.get("a"));
        assertEquals(2, programmes.size());
        assertEquals(0, programmes.get(0).stop());
        assertEquals(3, skipped);
    }

    @Test
    public void readsDeclaredEncodings() throws Exception {
        String text = "<?xml version=\"1.0\" encoding=\"windows-1251\"?><tv><channel id=\"a\">"
                + "<display-name>Россия</display-name></channel></tv>";
        load(text.getBytes(Charset.forName("windows-1251")));
        assertEquals(List.of("Россия"), channels.get("a"));
        load(text.replace("windows-1251", "UTF-16").getBytes(UTF_16));
        assertEquals(List.of("Россия"), channels.get("a"));
    }

    @Test
    public void refusesOtherAndIncompleteFiles() {
        assertEquals(Reason.WRONG_FORMAT, refused("<html><tv></tv></html>".getBytes(UTF_8)));
        assertEquals(Reason.WRONG_FORMAT, refused("#EXTM3U".getBytes(UTF_8)));
        assertEquals(Reason.WRONG_FORMAT, refused(new byte[0]));
        for (int cut : new int[] {5, 14, 20, 35, SMALL.length() - 3})
            assertEquals(
                    "" + cut,
                    cut < 4 ? Reason.WRONG_FORMAT : Reason.DAMAGED,
                    refused(SMALL.substring(0, cut).getBytes(UTF_8)));
    }

    private static Instant time(String text) {
        return Instant.ofEpochMilli(new XmltvTime(ZoneId.of("Europe/Berlin")).parse(text));
    }

    @Test
    public void understandsZonesAndClockChanges() {
        Map.of(
                        "20261025023000 +0200", "2026-10-25T00:30:00Z",
                        "20261025023000 +0100", "2026-10-25T01:30:00Z",
                        "20260329030000 +0200", "2026-03-29T01:00:00Z",
                        "20260329033000", "2026-03-29T01:30:00Z",
                        "20260701120000", "2026-07-01T10:00:00Z",
                        "20260101120000 America/New_York", "2026-01-01T17:00:00Z",
                        "202601011200Z", "2026-01-01T12:00:00Z",
                        "20260701120000 CEST", "2026-07-01T10:00:00Z",
                        "20260101 -03:30", "2026-01-01T03:30:00Z",
                        "20260101120000 nonsense", "2026-01-01T11:00:00Z")
                .forEach((text, expected) -> assertEquals(text, Instant.parse(expected), time(text)));
        XmltvTime utc = new XmltvTime(ZoneOffset.UTC);
        for (String text : List.of("", "2026", "20261301000000", "20260101250000 +0100"))
            assertEquals(text, XmltvTime.INVALID, utc.parse(text));
    }

    @Test
    public void readsThreeHundredMegabytesInLittleMemory() throws Exception {
        String text = "Beschreibung ".repeat(75);
        int count = 300_000;
        long[] seen = new long[1];
        GuideSink counter =
                new GuideSink() {
                    public void channel(String id, List<String> names) {}

                    public void programme(Programme programme) {
                        seen[0]++;
                    }
                };
        Content large =
                task ->
                        M3uSourceTest.generate(
                                count + 2,
                                i ->
                                        i == 0
                                                ? "<tv>"
                                                : i > count
                                                        ? "</tv>"
                                                        : "<programme start=\"20261224201500 +0100\""
                                                                + " channel=\"c" + i % 500
                                                                + "\"><title>T" + i + "</title><desc>"
                                                                + text + "</desc></programme>\n");
        assertEquals(0, new XmltvGuide(large, "").load(counter, new Task()));
        assertEquals(count, seen[0]);
    }
}
