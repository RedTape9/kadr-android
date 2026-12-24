package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class LinksTest {
    @Test
    public void findsPlayableLinksInSharedTexts() {
        assertEquals(
                List.of("https://a.example/film.mp4?x=1", "rtsp://cam:554/1", "http://b/x_(1)"),
                Links.find(
                        "Schau mal: https://a.example/film.mp4?x=1, (rtsp://cam:554/1) und"
                                + " „http://b/x_(1)“. https://a.example/film.mp4?x=1"
                                        .replace("„", "").replace("“", "")));
        assertEquals(List.of(), Links.find("no link, www.example.org"));
        assertEquals(
                List.of(),
                Links.find(
                        "file:///data/x content://a/b javascript://x http:/// https://u:p@h/a"
                                + " intent://x intent:#x ftp://h/x"));
        assertFalse(Links.playable("http://h/" + "a".repeat(9000)));
    }

    @Test
    public void acceptsEveryProtocolOfThePlayer() {
        for (String address :
                List.of("rtmp://h/a", "mms://h/a", "udp://@239.1.1.1:1234", "rtp://h:5004", "HTTPS://h/a"))
            assertTrue(address, Links.playable(address));
    }

    @Test
    public void recognizesPlaylists() {
        for (String name : List.of("a.m3u", "a.b.M3U8", "x.pls", "x.xspf"))
            assertTrue(name, Links.isPlaylist(name, null));
        assertTrue(Links.isPlaylist("download", "Audio/X-MpegURL"));
        assertFalse(Links.isPlaylist("m3u.mkv", "video/x-matroska"));
        assertTrue(Links.isPlaylist("https://h/a/list.m3u8?b=c.mp4"));
        assertTrue(Links.isPlaylist("http://h/get.php?username=u&type=m3u_plus"));
        assertFalse(Links.isPlaylist("http://h/film.mp4?next=a.m3u"));
        assertFalse(Links.isPlaylist("rtsp://h/a.m3u"));
    }

    @Test
    public void recognizesAddressesWithSecrets() {
        for (String address :
                List.of(
                        "https://h/a?token=1",
                        "https://h/a?x=1&api_key=2",
                        "http://h:8080/live/anna/geheim/123.ts",
                        "http://h/anna/geheim/123",
                        "rtsp://anna:geheim@cam/1"))
            assertTrue(address, Links.confidential(address));
        for (String address :
                List.of("https://h/a.mp4", "https://h/a?quality=hd&page=2", "content://a/token", "udp://@239.1.1.1:1"))
            assertFalse(address, Links.confidential(address));
    }
}
