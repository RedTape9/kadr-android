package dev.kadr.iptv;

import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.Test;

import java.io.IOException;
import java.util.*;

/** Lists in other formats than M3U. Which one it is only shows in their content. */
public class ListFormatsTest {
    private int skipped;

    private Recorder load(String text) throws IOException {
        Recorder result = new Recorder();
        skipped = new M3uSource(Content.text(text), "").load(result, new Task());
        return result;
    }

    private static List<String> channels(Recorder result) {
        List<String> lines = new ArrayList<>();
        for (Channel each : result.channels)
            lines.add(each.name() + " " + each.streams().get(0).address());
        return lines;
    }

    private Reason failure(String text) {
        return assertThrows(IptvException.class, () -> load(text)).reason();
    }

    @Test
    public void readsXspf() throws Exception {
        Recorder result =
                load(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <!DOCTYPE playlist [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                        <playlist version="1" xmlns="http://xspf.org/ns/0/"><title>TV</title><trackList>
                        <track><location>http://h/1?a=1&amp;b=2</location><title>Das Erste</title>
                        <album>Info</album><image>http://l/1.png</image></track>
                        <track><title>&x;ZDF</title><location> rtsp://h/2 </location></track>
                        <track><location>file:///sdcard/a.ts</location><title>Datei</title></track>
                        <track><title>Ohne</title></track>
                        <track><location>http://h/film.mp4</location><title>Film (1999)</title>
                        <duration>60000</duration></track>
                        </trackList></playlist>
                        """);
        assertEquals(
                List.of("Das Erste http://h/1?a=1&b=2", "&x;ZDF rtsp://h/2"), channels(result));
        assertEquals("http://l/1.png", result.channels.get(0).logo());
        assertEquals("Info", result.groups.get(0).title());
        assertEquals(60_000, result.movies.get(0).duration());
        assertEquals(2, skipped);
    }

    @Test
    public void readsPls() throws Exception {
        Recorder result =
                load(
                        "[Playlist]\nNumberOfEntries=3\nFile1=http://h/1\nTitle1=Radio Eins\nLength1=-1\n"
                                + "Title2=Zwei\nFile2=http://h/2\nFile3=/etc/passwd\nVersion=2\n");
        assertEquals(List.of("Radio Eins http://h/1", "Zwei http://h/2"), channels(result));
        assertEquals(1, skipped);
    }

    @Test
    public void readsAsx() throws Exception {
        Recorder result =
                load(
                        """
                        <ASX version="3.0"><Title>Liste</Title>
                        <Entry><Title>Eins</Title><Ref HREF="mms://h/1"/><Ref href="http://h/b"/></Entry>
                        <entry><ref href="http://h/2"/><title>Zwei</title></entry>
                        <entry><title>Leer</title></entry></ASX>
                        """);
        assertEquals(List.of("Eins mms://h/1", "Zwei http://h/2"), channels(result));
        assertEquals(1, skipped);
    }

    @Test
    public void readsJson() throws Exception {
        Recorder result =
                load(
                        """
                        {"name": "TV", "guide": "http://g/epg.xml", "channels": [
                          {"name": "Das Erste", "address": "http://h/1", "id": "ard.de", "number": 1,
                           "group": "Info", "logo": "http://l/1.png",
                           "headers": {"User-Agent": "TV"},
                           "catchup": {"mode": "append", "source": "?utc={utc}", "days": 7}},
                          {"name": "Radio", "url": "http://h/r", "radio": true},
                          {"name": "Nichts"}, "falsch"]}
                        """);
        assertEquals(List.of("Das Erste http://h/1", "Radio http://h/r"), channels(result));
        Channel first = result.channels.get(0);
        assertEquals("ard.de", first.guideId());
        assertEquals(1, first.number());
        assertEquals(new Catchup("append", "?utc={utc}", 7), first.catchup());
        assertEquals(Map.of("User-Agent", "TV"), first.streams().get(0).headers());
        assertTrue(result.channels.get(1).radio());
        assertEquals(List.of("http://g/epg.xml"), result.guides);
        assertEquals(2, skipped);
        assertEquals(List.of("A http://h/a"), channels(load("[{\"name\":\"A\",\"address\":\"http://h/a\"}]")));
    }

    @Test
    public void readsTheLineupOfATuner() throws Exception {
        Recorder result =
                load(
                        "[{\"GuideNumber\":\"5.1\",\"GuideName\":\"KTVU\",\"HD\":1,"
                                + "\"URL\":\"http://192.168.1.9:5004/auto/v5.1\"},"
                                + "{\"GuideNumber\":\"600\",\"GuideName\":\"Pay\",\"DRM\":1,"
                                + "\"URL\":\"http://192.168.1.9:5004/auto/v600\"}]");
        assertEquals(List.of("KTVU http://192.168.1.9:5004/auto/v5.1"), channels(result));
        assertEquals(5, result.channels.get(0).number());
        assertEquals("Protected channels are left out", 1, skipped);
    }

    @Test
    public void readsBouquetsWithAddresses() throws Exception {
        Recorder result =
                load(
                        "#NAME Favoriten\n#SERVICE 1:64:0:0:0:0:0:0:0:0::Info\n"
                                + "#DESCRIPTION Info\n"
                                + "#SERVICE 4097:0:1:0:0:0:0:0:0:0:http%3a//h%3a80/1:ARD\n#DESCRIPTION Das Erste\n"
                                + "#SERVICE 1:0:19:283D:3FB:1:C00000:0:0:0:\n");
        assertEquals(List.of("Das Erste http://h:80/1"), channels(result));
        assertEquals("Favoriten", result.groups.get(0).title());
        assertEquals("Needs the box itself", 1, skipped);
    }

    @Test
    public void refusesOtherFiles() {
        assertEquals(Reason.WRONG_FORMAT, failure("<html><body>404</body></html>"));
        assertEquals(Reason.EMPTY, failure("[]"));
        assertEquals(Reason.EMPTY, failure("<playlist><trackList/></playlist>"));
        assertEquals(Reason.WRONG_FORMAT, failure("{\"error\":\"no\"}"));
        assertEquals(Reason.DAMAGED, failure("<playlist><trackList><track><title>A"));
        assertEquals(Reason.DAMAGED, failure("[{\"name\":\"A\""));
    }
}
