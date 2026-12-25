package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.util.*;

public class DlnaSourceTest {
    private static final String TYPE = "urn:schemas-upnp-org:service:ContentDirectory:1";
    private FileServer server;
    private final Map<String, String> folders = new HashMap<>();
    private String id = "uuid:1", control = "/control";

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.handler = this::answer;
    }

    @After
    public void stop() {
        server.close();
    }

    private FileServer.Answer answer(FileServer.Request request) {
        if (request.path().equals("/desc.xml"))
            return FileServer.Answer.text(
                    200,
                    "<root><device><friendlyName>NAS &amp; Co</friendlyName><UDN>" + id
                            + "</UDN><serviceList><service><serviceType>urn:x:ConnectionManager:1"
                            + "</serviceType><controlURL>/no</controlURL></service><service><serviceType>"
                            + TYPE + "</serviceType><controlURL>" + control
                            + "</controlURL></service></serviceList></device></root>");
        if (!request.path().equals("/control")) return null;
        String object = request.body().replaceAll("(?s).*<ObjectID>(.*)</ObjectID>.*", "$1");
        int start = Integer.parseInt(request.body().replaceAll("(?s).*<StartingIndex>(\\d+)<.*", "$1"));
        String flag = request.body().contains("BrowseMetadata") ? "@" : "";
        assertEquals("\"" + TYPE + "#Browse\"", request.headers().getFirst("SOAPACTION"));
        String didl = folders.get(flag + object + (start == 0 ? "" : "+" + start));
        if (didl == null)
            return FileServer.Answer.text(500, "<s:Fault><UPnPError><errorCode>701</errorCode></UPnPError></s:Fault>");
        String text = "<DIDL-Lite>" + didl + "</DIDL-Lite>";
        int count = didl.split("(<item|<container) ", -1).length - 1;
        return FileServer.Answer.text(
                200,
                "<s:Envelope><u:BrowseResponse><Result>"
                        + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        + "</Result><NumberReturned>" + count
                        // Some servers never know this number.
                        + "</NumberReturned><TotalMatches>0</TotalMatches></u:BrowseResponse></s:Envelope>");
    }

    private static String item(String id, String title, String... resources) {
        return "<item id=\"" + id + "\"><dc:title>" + title
                + "</dc:title><upnp:class>object.item.videoItem.movie</upnp:class>"
                + "<upnp:albumArtURI>http://nas/art.jpg</upnp:albumArtURI>"
                + String.join("", resources) + "</item>";
    }

    private static String resource(String protocol, String address) {
        return "<res protocolInfo=\"" + protocol + "\" size=\"77\" duration=\"1:02:03.500\">" + address + "</res>";
    }

    private DlnaSource source() {
        return new DlnaSource(new Web(2000, 2000), server.root + "/desc.xml#uuid:1", (id, task) -> null);
    }

    @Test
    public void listsFoldersAndPrefersTheOriginal() throws Exception {
        folders.put(
                "0",
                item(
                                "7&amp;8",
                                "Größe &amp;amp; Glück",
                                resource("http-get:*:video/mpeg:DLNA.ORG_CI=1", "http://nas/small.mpg"),
                                resource("http-get:*:video/x-matroska:DLNA.ORG_CI=0", "http://nas/a.mkv?x=1&amp;y=2"),
                                resource("rtsp:*:video/x:*", "rtsp://nas/a"),
                                resource("http-get:*:text/srt:*", "http://nas/a.srt"))
                        + item("9", "Lied", resource("http-get:*:audio/mpeg:*", "http://nas/a.mp3"))
                        + item("10", "Nur für Geräte", resource("http-get:*:application/x-dtcp1:*", "http://nas/x"))
                        + "<container id=\"64\"><dc:title>Ordner</dc:title></container>");
        List<Entry> entries = source().list("", new Task());
        assertEquals("Größe &amp; Glück".replace("&amp;", "&amp;"), entries.get(1).title());
        assertEquals(
                List.of(Entry.Kind.FOLDER, Entry.Kind.VIDEO, Entry.Kind.OTHER, Entry.Kind.OTHER),
                entries.stream().map(Entry::kind).toList());
        Entry film = entries.get(1);
        assertEquals("7&8", film.id());
        assertEquals(3_723_000, film.duration());
        assertEquals("http://nas/art.jpg", film.image());
        folders.put("@7&amp;8", folders.get("0"));
        Location location = source().locate(film.id(), new Task());
        assertEquals("http://nas/a.mkv?x=1&y=2", location.address());
        assertTrue(location.name(), location.name().endsWith(".mkv"));
        assertEquals("http://nas/a.srt", location.subtitles().get(0).address());
        fails(Reason.NOT_FOUND, () -> source().list("gone", new Task()));
    }

    @Test
    public void readsLargeFoldersInPages() throws Exception {
        StringBuilder first = new StringBuilder();
        for (int i = 0; i < 200; i++) first.append("<container id=\"").append(i).append("\"><title>x</title></container>");
        folders.put("5", first.toString());
        folders.put("5+200", "<container id=\"last\"><title>Ende</title></container>");
        List<Entry> entries = source().list("5", new Task());
        assertEquals(201, entries.size());
        assertEquals("Ende", entries.get(200).title());
    }

    @Test
    public void findsTheDeviceAgainAtItsNewAddress() throws Exception {
        folders.put("0", "");
        DlnaSource moved =
                new DlnaSource(
                        new Web(2000, 2000),
                        "http://127.0.0.1:1/desc.xml#uuid:1",
                        (id, task) -> id.equals("uuid:1") ? server.root + "/desc.xml" : null);
        assertEquals(List.of(), moved.list("", new Task()));
        // Another device lives there now.
        id = "uuid:2";
        fails(Reason.UNREACHABLE, () -> source().list("", new Task()));
    }

    @Test
    public void refusesDevicesThatPointElsewhere() {
        control = "http://example.com/control";
        fails(Reason.WRONG_FORMAT, () -> DlnaDevice.describe(new Web(), server.root + "/desc.xml", new Task()));
    }
}
