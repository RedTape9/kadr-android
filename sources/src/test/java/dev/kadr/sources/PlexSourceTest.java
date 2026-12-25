package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.util.*;

/** The answers follow the published description; no real server was available. */
public class PlexSourceTest {
    private final Map<String, String> pages = new HashMap<>();
    private FileServer server;

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.handler =
                request -> {
                    String page = pages.get(request.method() + " " + request.path());
                    return page == null ? null : FileServer.Answer.text(200, page);
                };
    }

    @After
    public void stop() {
        server.close();
    }

    @Test
    public void signsInWithACodeAndFindsTheServer() throws Exception {
        PlexAccount account = new PlexAccount(new Web(2000, 2000), server.root, "device");
        pages.put("POST /pins", "{\"id\":12,\"code\":\"FD54\",\"authToken\":null}");
        PlexAccount.Pin pin = account.start(new Task());
        assertEquals("FD54", pin.code());
        pages.put("GET /pins/12", "{\"id\":12,\"authToken\":null}");
        assertEquals("", account.token(pin, new Task()));
        pages.put("GET /pins/12", "{\"id\":12,\"authToken\":\"t0\"}");
        assertEquals("t0", account.token(pin, new Task()));
        int port = Integer.parseInt(server.root.substring(server.root.lastIndexOf(':') + 1));
        pages.put(
                "GET /resources",
                "[{\"name\":\"NAS\",\"provides\":\"server\",\"accessToken\":\"t1\",\"connections\":["
                        + "{\"uri\":\"https://far.example:1\",\"local\":false},"
                        + "{\"uri\":\"https://127.0.0.1:1\",\"address\":\"127.0.0.1\",\"port\":" + port
                        + ",\"local\":true}]},{\"name\":\"TV\",\"provides\":\"player\",\"accessToken\":\"t2\"}]");
        List<PlexAccount.PlexServer> servers = account.servers("t0", new Task());
        assertEquals(1, servers.size());
        assertEquals(
                List.of("https://127.0.0.1:1", server.root, "https://far.example:1"),
                servers.get(0).addresses());
        pages.put("GET /identity", "{}");
        assertEquals(server.root, account.reachable(servers.get(0), new Task()));
        assertNull(server.requests.get(server.requests.size() - 1).headers().getFirst("X-Plex-Token"));
        pages.clear();
        fails(Reason.NOT_FOUND, () -> account.token(pin, new Task()));
    }

    @Test
    public void listsPlaysAndReports() throws Exception {
        Source source = ServerKind.PLEX.open(server.root, new Login("device", "t1"), new Web(2000, 2000), null);
        pages.put(
                "GET /library/sections",
                "{\"MediaContainer\":{\"Directory\":[{\"key\":\"1\",\"type\":\"show\",\"title\":\"Serien\"},"
                        + "{\"key\":\"2\",\"type\":\"artist\",\"title\":\"Musik\"}]}}");
        Entry section = source.list("", new Task()).get(0);
        String item =
                "{\"ratingKey\":\"%s\",\"type\":\"%s\",\"title\":\"T\",\"index\":4,\"year\":2020,"
                        + "\"duration\":60000,\"viewOffset\":5000,\"thumb\":\"/library/metadata/9/thumb/1\","
                        + "\"Media\":[{\"Part\":[{\"key\":\"/library/parts/5/1/file.mkv\",\"size\":7,"
                        + "\"container\":\"mkv\",\"Stream\":[{\"streamType\":3,\"codec\":\"srt\","
                        + "\"key\":\"/library/streams/8\"},{\"streamType\":3,\"codec\":\"srt\"}]}]}]}";
        pages.put(
                "GET /library/sections/1/all",
                "{\"MediaContainer\":{\"Metadata\":[" + String.format(item, "9", "show") + ","
                        + String.format(item, "10", "movie") + "," + String.format(item, "11", "episode") + "]}}");
        List<Entry> entries = source.list(section.id(), new Task());
        assertEquals(List.of("T", "T (2020)", "4. T"), titles(entries));
        assertEquals("/library/metadata/9/children", entries.get(0).id());
        assertEquals(new Entry.Progress(5000, false), entries.get(1).progress());
        pages.put(
                "GET /library/metadata/10",
                "{\"MediaContainer\":{\"Metadata\":[" + String.format(item, "10", "movie") + "]}}");
        server.files.put("/library/parts/5/1/file.mkv", sample(7));
        Location location = source.locate("10", new Task());
        assertEquals("T (2020).mkv", location.name());
        assertEquals(1, location.subtitles().size());
        assertEquals(7, location.content().open(0, new Task()).size());
        FileServer.Request request = server.requests.get(server.requests.size() - 1);
        assertEquals("t1", request.headers().getFirst("X-Plex-Token"));
        pages.put("GET /:/timeline", "{}");
        source.report("10", new Entry.Progress(6000, false), 60_000, new Task());
        assertTrue(server.requests.get(server.requests.size() - 1).query().contains("time=6000&duration=60000"));
        fails(Reason.NOT_FOUND, () -> source.list("/status/sessions", new Task()));
    }
}
