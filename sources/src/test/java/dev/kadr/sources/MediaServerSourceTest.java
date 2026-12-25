package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.util.*;

/** The answers are shortened ones of Jellyfin 12.4. */
public class MediaServerSourceTest {
    private static final Login TOKEN = new Login("u1", "token");
    private final Map<String, String> pages = new HashMap<>();
    private FileServer server;
    private Source source;

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.handler =
                request -> {
                    String page = pages.get(request.method() + " " + request.path());
                    return page == null ? null : FileServer.Answer.text(page.isEmpty() ? 204 : 200, page);
                };
        source = ServerKind.JELLYFIN.open(server.root, TOKEN, new Web(2000, 2000), null);
    }

    @After
    public void stop() {
        server.close();
    }

    private FileServer.Request last() {
        return server.requests.get(server.requests.size() - 1);
    }

    @Test
    public void exchangesThePasswordForAToken() throws Exception {
        pages.put("POST /Users/AuthenticateByName", "{\"User\":{\"Id\":\"u1\"},\"AccessToken\":\"token\"}");
        Login typed = new Login("an\"na", "p\\w\u0001");
        assertEquals(TOKEN, ServerKind.JELLYFIN.signIn(server.root, typed, new Web(), new Task()));
        assertEquals("{\"Username\":\"an\\\"na\",\"Pw\":\"p\\\\w\\u0001\"}", last().body());
        assertTrue(last().headers().getFirst("Authorization").contains("DeviceId=\""));
        pages.clear();
        fails(Reason.NOT_FOUND, () -> ServerKind.EMBY.signIn(server.root, typed, new Web(), new Task()));
    }

    @Test
    public void showsLibrariesWithProgressAndPosters() throws Exception {
        pages.put(
                "GET /Users/u1/Views",
                "{\"Items\":[{\"Name\":\"Filme\",\"Id\":\"f\",\"IsFolder\":true,\"CollectionType\":\"movies\"},"
                        + "{\"Name\":\"Musik\",\"Id\":\"m\",\"IsFolder\":true,\"CollectionType\":\"music\"}]}");
        assertEquals(List.of("Filme"), titles(source.list("", new Task())));
        assertTrue(last().headers().getFirst("Authorization").contains("Token=\"token\""));
        pages.put(
                "GET /Users/u1/Items",
                "{\"Items\":[{\"Name\":\"Glück\",\"Id\":\"a1\",\"Type\":\"Movie\",\"MediaType\":\"Video\","
                        + "\"IsFolder\":false,\"RunTimeTicks\":600230000,\"ProductionYear\":2020,"
                        + "\"ImageTags\":{\"Primary\":\"abc\"},"
                        + "\"UserData\":{\"PlaybackPositionTicks\":300000000,\"Played\":false}},"
                        + "{\"Name\":\"Start\",\"Id\":\"a2\",\"Type\":\"Episode\",\"MediaType\":\"Video\","
                        + "\"IndexNumber\":3,\"UserData\":{\"Played\":true}},"
                        + "{\"Name\":\"Fehlt\",\"Id\":\"a3\",\"MediaType\":\"Video\",\"LocationType\":\"Virtual\"},"
                        + "{\"Name\":\"Evil\",\"Id\":\"../x\",\"MediaType\":\"Video\"}]}");
        List<Entry> films = source.list("f", new Task());
        assertEquals(List.of("Glück (2020)", "3. Start"), titles(films));
        assertEquals(new Entry.Progress(30_000, false), films.get(0).progress());
        assertEquals(60_023, films.get(0).duration());
        assertTrue(films.get(1).progress().finished());
        server.files.put("/Items/a1/Images/Primary", sample(9));
        assertEquals(9, source.image(films.get(0).image()).open(0, new Task()).size());
        fails(Reason.NOT_FOUND, () -> source.list("../x", new Task()));
    }

    @Test
    public void playsTheOriginalFile() throws Exception {
        pages.put(
                "GET /Users/u1/Items/a1",
                "{\"Name\":\"Glück\",\"Id\":\"a1\",\"Type\":\"Movie\",\"CanDownload\":false,\"MediaSources\":["
                        + "{\"Id\":\"v1\",\"Container\":\"mkv\",\"MediaStreams\":["
                        + "{\"Index\":0,\"Type\":\"Subtitle\",\"Codec\":\"subrip\",\"IsExternal\":true},"
                        + "{\"Index\":1,\"Type\":\"Subtitle\",\"Codec\":\"subrip\",\"IsExternal\":false}]}]}");
        server.files.put("/Videos/a1/stream", sample(100));
        server.files.put("/Videos/a1/v1/Subtitles/0/0/Stream.srt", sample(5));
        Location location = source.locate("a1", new Task());
        assertEquals("", location.address());
        assertEquals("Glück.mkv", location.name());
        assertFalse(location.downloadable());
        try (Content.Part part = location.content().open(40, new Task())) {
            assertEquals(40, part.from());
        }
        assertEquals("static=true&mediaSourceId=v1", last().query());
        assertEquals(1, location.subtitles().size());
        assertEquals(5, location.subtitles().get(0).content().open(0, new Task()).size());
    }

    @Test
    public void reportsProgressAndSignsOut() throws Exception {
        pages.put("POST /Users/u1/Items/a1/UserData", "{}");
        source.report("a1", new Entry.Progress(12_345, false), 60_000, new Task());
        assertEquals("{\"PlaybackPositionTicks\":123450000,\"Played\":false}", last().body());
        pages.put("POST /Sessions/Logout", "");
        source.signOut(new Task());
        assertEquals("/Sessions/Logout", last().path());
    }
}
