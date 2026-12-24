package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.PlaylistFile.*;
import dev.kadr.PlaylistReader.Kind;

import org.junit.*;

import java.io.IOException;
import java.nio.charset.*;
import java.util.*;

public class PlaylistFileTest {
    private static final PlaylistFile LIST =
            new PlaylistFile(
                    "Für später",
                    List.of(
                            new Entry("Filme/Übergröße & Co <1>.mkv", "Übergröße & <Co>", 61000),
                            new Entry("Фильмы/Море 100%.avi", "Море", 0),
                            new Entry("https://host/a.mp4?x=1&y=2", "Live, heute", 5000)));

    @Test
    public void everyFormatKeepsNamesTitlesAndLengths() throws Exception {
        for (Format format : Format.values()) {
            String text = PlaylistWriter.write(LIST, format);
            assertEquals(text, Kind.PLAYLIST, PlaylistReader.kind(text));
            PlaylistFile read =
                    PlaylistReader.read(PlaylistReader.text(text.getBytes(StandardCharsets.UTF_8)));
            assertEquals(format == Format.PLS ? "" : LIST.name(), read.name());
            assertEquals(LIST.entries().size(), read.entries().size());
            for (int i = 0; i < 3; i++) {
                assertEquals(LIST.entries().get(i).title(), read.entries().get(i).title());
                assertEquals(LIST.entries().get(i).length(), read.entries().get(i).length());
                if (format != Format.XSPF)
                    assertEquals(LIST.entries().get(i), read.entries().get(i));
            }
        }
        assertTrue(PlaylistWriter.write(LIST, Format.XSPF).contains("Filme/%C3%9Cbergr"));
    }

    @Test
    public void lineBreaksCannotAddEntries() throws Exception {
        PlaylistFile evil =
                new PlaylistFile("a\nhttp://x", List.of(new Entry("#a\nb.mkv", "t\r\nhttp://y", 0)));
        List<Entry> read = PlaylistReader.read(PlaylistWriter.write(evil, Format.M3U)).entries();
        assertEquals(List.of(new Entry("./#a b.mkv", "t http://y", 0)), read);
        assertEquals(1, PlaylistReader.read(PlaylistWriter.write(evil, Format.PLS)).entries().size());
    }

    @Test
    public void understandsOldFilesFromOtherPrograms() throws Exception {
        byte[] old = "#EXTM3U\r\n#EXTINF:12,Größe\r\nC:\\Filme\\Größe.avi\r\n"
                .getBytes("windows-1252");
        assertEquals(
                List.of(new Entry("C:\\Filme\\Größe.avi", "Größe", 12000)),
                PlaylistReader.read(PlaylistReader.text(old)).entries());
        assertEquals(
                List.of(new Entry("a.mkv", "", 0), new Entry("b.mkv", "", 0)),
                PlaylistReader.read("a.mkv\nb.mkv").entries());
        assertEquals(
                "Море",
                PlaylistReader.text("\ufeffМоре".getBytes(StandardCharsets.UTF_16LE)));
        String pls = "[Playlist]\nfile2=b\nFile1=a\nTitle1=A\nLength1=-1\nNumberOfEntries=2";
        assertEquals(
                List.of(new Entry("a", "A", 0), new Entry("b", "", 0)),
                PlaylistReader.read(pls).entries());
    }

    @Test
    public void commasInAttributesDoNotCutTheTitle() throws Exception {
        String text = "#EXTINF:-1 tvg-name=\"A, B\" group-title=\"X\",Sender, eins\nhttp://h/1";
        assertEquals("Sender, eins", PlaylistReader.read(text).entries().get(0).title());
    }

    @Test
    public void tellsStreamsChannelListsAndPlaylistsApart() {
        assertEquals(Kind.HLS, PlaylistReader.kind("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow.m3u8"));
        assertEquals(
                Kind.HLS,
                PlaylistReader.kind("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nseg1.ts"));
        assertEquals(
                Kind.CHANNELS,
                PlaylistReader.kind("#EXTM3U\n#EXTINF:-1 tvg-id=\"a\" group-title=\"N\",A\nhttp://h/1"));
        assertEquals(Kind.CHANNELS, PlaylistReader.kind("#EXTM3U url-tvg=\"http://h/g.xml\"\n"));
        assertEquals(Kind.PLAYLIST, PlaylistReader.kind("#EXTM3U\n#EXTINF:60,A\na.mkv"));
        assertEquals(Kind.UNKNOWN, PlaylistReader.kind("<html><body>404</body></html>"));
        assertEquals(Kind.UNKNOWN, PlaylistReader.kind(""));
    }

    @Test
    public void xmlCannotReachOutsideItself() {
        String attack =
                "<?xml version=\"1.0\"?><!DOCTYPE p [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                        + "<playlist><trackList><track><location>&x;</location></track></trackList></playlist>";
        assertThrows(IOException.class, () -> PlaylistReader.read(attack));
        assertThrows(IOException.class, () -> PlaylistReader.read("<playlist><trackList>"));
    }

    private static MediaFiles files(Library library) {
        MediaFiles files = new MediaFiles(new CatalogTest.NoFiles(), () -> 1);
        library.listen(files);
        for (String name : List.of("Filme", "Alt")) {
            MediaFolder folder = new MediaFolder("tree:" + name, name, true);
            files.welcome(folder);
            files.scanned(
                    new FolderScan(
                            folder,
                            List.of(
                                    new FolderScan.Item(name + ":1", "Море.mkv", "Серии"),
                                    new FolderScan.Item(name + ":2", "Größe 1.mkv", "")),
                            true),
                    library);
        }
        return files;
    }

    private static PlaylistFile list(String... addresses) {
        return new PlaylistFile(
                "", Arrays.stream(addresses).map(address -> new Entry(address, "", 0)).toList());
    }

    @Test
    public void localEntriesFindTheirVideosInTheLibrary() {
        Library library = new MemoryStore().open();
        PlaylistMatcher matcher = new PlaylistMatcher(library, files(library));
        assertEquals(
                List.of("Alt:1", "Filme:1", "Filme:2", "Alt:2"),
                matcher.match(
                                list(
                                        "../Alt/Серии/Море.mkv",
                                        "file:///sdcard/Filme/%D0%A1%D0%B5%D1%80%D0%B8%D0%B8/%D0%9C%D0%BE%D1%80%D0%B5.mkv",
                                        "D:\\Filme\\GRÖSSE 1.MKV".replace("ÖSS", "öß"),
                                        "./Alt/x/../Gro\u0308ße 1.mkv"),
                                "")
                        .uris());
    }

    @Test
    public void exportedListsFindTheSameVideosAgain() throws Exception {
        Library library = new MemoryStore().open();
        PlaylistMatcher matcher = new PlaylistMatcher(library, files(library));
        library.add("https://host/Фильм?a=1", "Stream");
        List<String> uris =
                List.of("Alt:1", "https://host/Фильм?a=1", "Filme:2", "Filme:1", "Alt:2");
        for (Format format : Format.values()) {
            String text = PlaylistWriter.write(matcher.export("X", uris), format);
            assertEquals(uris, matcher.match(PlaylistReader.read(text), "").uris());
        }
    }

    @Test
    public void foreignListsNeverReachLocalFiles() {
        Library library = new MemoryStore().open();
        PlaylistMatcher matcher = new PlaylistMatcher(library, files(library));
        PlaylistFile evil =
                list(
                        "file:///data/data/dev.kadr.player/databases/kadr.db",
                        "FILE:/etc/hosts",
                        "content://dev.kadr.private/1",
                        "javascript:alert(1)",
                        "https://user:secret@host/a",
                        "/proc/self/maps",
                        "Filme/Серии/Море.mkv",
                        "clips/a 1.mp4",
                        "//other/b.mp4",
                        "rtsp://cam/1");
        PlaylistMatcher.Result remote = matcher.match(evil, "https://host/lists/x.m3u");
        assertEquals(
                List.of(
                        "https://host/proc/self/maps",
                        "https://host/lists/Filme/Серии/Море.mkv",
                        "https://host/lists/clips/a%201.mp4",
                        "https://other/b.mp4",
                        "rtsp://cam/1"),
                remote.uris());
        assertEquals(5, remote.skipped());
        PlaylistMatcher.Result local = matcher.match(evil, "");
        assertEquals(List.of("Filme:1", "rtsp://cam/1"), local.uris());
        assertEquals(Set.of("rtsp://cam/1"), local.streams().keySet());
    }
}
