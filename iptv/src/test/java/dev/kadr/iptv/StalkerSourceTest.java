package dev.kadr.iptv;

import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Against a portal that only knows what is needed. */
public class StalkerSourceTest {
    private static final String MAC = "00:1A:79:12:34:56";
    private static final String PATH = "/stalker_portal/server/load.php";
    private final Recorder found = new Recorder();
    private final Map<String, String> answers = new HashMap<>();
    private final List<String> asked = new ArrayList<>();
    private int tokens;
    private boolean expired;
    private PageServer server;

    @Before
    public void start() throws IOException {
        server = new PageServer();
        server.pages.put(PATH, this::answer);
        answers.put("get_profile", "{\"id\":\"1\",\"status\":0,\"blocked\":\"0\"}");
        answers.put("get_main_info", "{\"mac\":\"x\",\"end_date\":\"2030-05-01 00:00:00\"}");
    }

    @After
    public void stop() {
        server.close();
    }

    private String answer(String query) {
        Map<String, String> fields = new HashMap<>();
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            fields.put(
                    parts[0],
                    URLDecoder.decode(parts.length < 2 ? "" : parts[1], StandardCharsets.UTF_8));
        }
        String action = fields.get("action");
        String type = fields.get("type");
        asked.add(action);
        if (action.equals("handshake")) {
            expired = false;
            return "{\"js\":{\"token\":\"T" + ++tokens + "\"}}";
        }
        String sent = "" + server.sent.get(PATH).get("Authorization");
        if (expired || !sent.equals("[Bearer T" + tokens + "]")) return "Authorization failed.";
        if (action.equals("create_link"))
            return "{\"js\":{\"cmd\":\"ffmpeg http://s/play/" + type + "/" + tokens + "?c="
                    + fields.get("cmd").replaceAll(".*/", "") + "&n=" + fields.get("series") + "\"}}";
        String page = fields.getOrDefault("p", "");
        String key = type + "/" + action + (page.isEmpty() ? "" : "/" + page);
        String js = answers.getOrDefault(key, answers.getOrDefault(action, "[]"));
        return "{\"js\":" + js + ",\"text\":\"\"}";
    }

    private StalkerSource source(String portal) throws IptvException {
        StalkerAccess access = StalkerAccess.of(server.root + portal, MAC);
        return new StalkerSource(new StalkerSession(new Http(2000, 2000), access, Map.of()));
    }

    private static Reason reason(org.junit.function.ThrowingRunnable action) {
        return assertThrows(IptvException.class, action).reason();
    }

    @Test
    public void macHasToBeComplete() throws Exception {
        assertEquals(MAC, StalkerAccess.of("h", " 00-1a-79-12-34-56 ").mac());
        assertEquals("http://h/c", StalkerAccess.of("h/c/", MAC).portal());
        for (String wrong : List.of("", "00:1A:79", "00:1A:79:12:34:5G", "001A79123456789"))
            assertEquals(Reason.UNAUTHORIZED, reason(() -> StalkerAccess.of("http://h", wrong)));
        assertEquals("StalkerAccess", StalkerAccess.of("http://h", MAC).toString());
    }

    @Test
    public void signsInWithNothingButTheMac() throws Exception {
        for (String portal : List.of("/stalker_portal/c/", "/stalker_portal", "", "/c/")) {
            Account account = source(portal).account(new Task());
            assertEquals(portal, "Active", account.status());
            assertEquals(2030, new Date(account.expires()).getYear() + 1900);
        }
        String cookie = server.sent.get(PATH).get("Cookie").get(0);
        assertTrue(cookie, cookie.startsWith("mac=00%3A1A%3A79%3A12%3A34%3A56;"));
        assertFalse(cookie, cookie.contains("sn="));
    }

    @Test
    public void refusedAccessIsRecognized() throws Exception {
        answers.put("get_profile", "{\"id\":\"1\",\"blocked\":\"1\"}");
        Account blocked = source("").account(new Task());
        assertEquals(Reason.BLOCKED, reason(blocked::check));
        answers.put("get_profile", "{\"id\":null,\"msg\":\"unknown\"}");
        assertEquals(Reason.UNAUTHORIZED, reason(() -> source("").account(new Task())));
        server.pages.clear();
        assertEquals(Reason.SERVER_ERROR, reason(() -> source("").account(new Task())));
    }

    private void catalog() {
        answers.put("itv/get_genres", "[{\"id\":\"*\",\"title\":\"All\"},{\"id\":\"3\",\"title\":\"News\"}]");
        answers.put(
                "itv/get_all_channels",
                "{\"total_items\":2,\"data\":[{\"id\":\"5\",\"name\":\"ARD\",\"number\":\"1\","
                        + "\"tv_genre_id\":\"3\",\"logo\":\"5.png\",\"cmd\":\"ffrt http://localhost/ch/5_\"},"
                        + "{\"id\":\"6\",\"name\":\"\",\"cmd\":\"x\"}]}");
        answers.put("vod/get_categories", "[{\"id\":\"9\",\"title\":\"Kino\"}]");
        answers.put(
                "vod/get_ordered_list/1",
                "{\"total_items\":\"3\",\"max_page_items\":2,\"data\":["
                        + "{\"id\":\"70\",\"name\":\"Film\",\"category_id\":\"9\",\"description\":\"P\","
                        + "\"year\":\"1999-01-01\",\"rating_imdb\":\"7.1\",\"time\":\"90\","
                        + "\"screenshot_uri\":\"http://p/1.jpg\",\"cmd\":\"/media/70.mpg\",\"series\":[],"
                        + "\"added\":\"2024-02-03 10:00:00\"},"
                        + "{\"id\":\"71\",\"name\":\"Dark\",\"category_id\":\"9\",\"cmd\":\"/media/71.mpg\","
                        + "\"series\":[\"1\",\"2\"]}]}");
        answers.put(
                "vod/get_ordered_list/2",
                "{\"total_items\":\"3\",\"max_page_items\":2,\"data\":["
                        + "{\"id\":\"72\",\"name\":\"Film 2\",\"cmd\":\"/media/72.mpg\"}]}");
        answers.put(
                "series/get_ordered_list/1",
                "{\"total_items\":1,\"max_page_items\":14,\"data\":[{\"id\":\"8:8\",\"name\":\"Babylon\"}]}");
    }

    @Test
    public void readsChannelsFilmsAndSeries() throws Exception {
        catalog();
        StalkerSource source = source("/stalker_portal/c/");
        assertEquals(1, source.load(found, new Task()));
        Channel channel = found.channels.get(0);
        assertEquals(List.of("3"), channel.groups());
        assertEquals(1, channel.number());
        assertEquals(server.root + "/stalker_portal/misc/logos/320/5.png", channel.logo());
        assertEquals(
                List.of("CHANNEL News", "MOVIE Kino", "SERIES Kino"),
                found.groups.stream().map(g -> g.kind() + " " + g.title()).toList());
        assertEquals(List.of("Film", "Film 2"), found.movies.stream().map(Movie::name).toList());
        Movie film = found.movies.get(0);
        assertEquals(1999, film.year());
        assertEquals("7.1", film.rating());
        assertEquals(90 * 60_000, film.duration());
        assertTrue(film.added() > 1_700_000_000_000L);
        assertEquals(List.of("Dark", "Babylon"), found.series.stream().map(Series::name).toList());
        assertEquals(2, found.episodes.get(found.series.get(0).key()).size());
    }

    @Test
    public void addressesAreFetchedAnewAndTheSessionRenewed() throws Exception {
        catalog();
        StalkerSource source = source("/stalker_portal/c/");
        source.load(found, new Task());
        Stream stored = found.channels.get(0).streams().get(0);
        assertTrue(stored.address(), stored.address().startsWith("stalker:"));
        assertTrue(source.temporary(stored));
        assertEquals("http://s/play/itv/1?c=5_&n=", source.open(stored, new Task()).address());
        expired = true;
        assertEquals("http://s/play/itv/2?c=5_&n=", source.open(stored, new Task()).address());
        String series = found.series.get(0).key();
        Stream second = found.episodes.get(series).get(1).stream();
        assertEquals("http://s/play/vod/2?c=71.mpg&n=2", source.open(second, new Task()).address());
        asked.clear();
        source.keepAlive(new Task());
        assertEquals(List.of("get_events"), asked);
    }

    @Test
    public void episodesComeWithTheirSeries() throws Exception {
        catalog();
        StalkerSource source = source("/stalker_portal/c/");
        source.load(found, new Task());
        answers.put(
                "series/get_ordered_list/1",
                "{\"total_items\":2,\"max_page_items\":14,\"data\":["
                        + "{\"id\":\"8:1\",\"name\":\"Season 1\",\"cmd\":\"a/s1\",\"series\":[1,2]},"
                        + "{\"id\":\"8:2\",\"name\":\"Season 2\",\"cmd\":\"a/s2\",\"series\":[1]}]}");
        List<Season> seasons =
                Season.of(source.episodes(found.series.get(1).key(), new Task()));
        assertEquals(2, seasons.size());
        assertEquals(2, seasons.get(0).episodes().size());
        Stream stream = seasons.get(1).episodes().get(0).stream();
        assertEquals("http://s/play/vod/1?c=s2&n=1", source.open(stream, new Task()).address());
    }

    @Test
    public void readsTheGuide() throws Exception {
        answers.put(
                "itv/get_epg_info",
                "{\"data\":{\"5\":[{\"start_timestamp\":\"1700000000\",\"stop_timestamp\":1700003600,"
                        + "\"name\":\"Tagesschau\",\"descr\":\"D\"},{\"name\":\"\"}],\"6\":[]}}");
        List<Programme> programmes = new ArrayList<>();
        StalkerSource source = source("/stalker_portal/c/");
        int skipped =
                source.guide("stalker:guide")
                        .load(
                                new GuideSink() {
                                    public void channel(String id, List<String> names) {}

                                    public void programme(Programme programme) {
                                        programmes.add(programme);
                                    }
                                },
                                new Task());
        assertEquals(1, skipped);
        assertEquals("Tagesschau", programmes.get(0).title());
        assertEquals("stalker.5", programmes.get(0).channel());
        assertEquals(3_600_000, programmes.get(0).stop() - programmes.get(0).start());
    }
}
