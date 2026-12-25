package dev.kadr.iptv;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;

import java.io.*;
import java.util.*;

public class XtreamSourceTest {
    private static final String LOGIN = Login.query("bob", "p/ w");
    private final Recorder found = new Recorder();
    private final Map<String, String> answers = new HashMap<>();
    private PageServer server;
    private XtreamSource source;

    @Before
    public void start() throws IOException {
        server = new PageServer();
        server.pages.put(
                "/player_api.php",
                query -> {
                    if (!query.startsWith(LOGIN)) return "{\"user_info\":{\"auth\":0}}";
                    int action = query.indexOf("action=");
                    return answers.getOrDefault(action < 0 ? "" : query.substring(action + 7), "[]");
                });
        source = source("p/ w");
    }

    private XtreamSource source(String password) {
        return new XtreamSource(
                new Http(2000, 2000),
                new XtreamAccess(server.root, "bob", password),
                Map.of(),
                XtreamSource.Format.TS);
    }

    @After
    public void stop() {
        server.close();
    }

    private static Reason reason(org.junit.function.ThrowingRunnable action) {
        return assertThrows(IptvException.class, action).reason();
    }

    @Test
    public void reportsTheAccount() throws Exception {
        answers.put(
                "",
                "{\"user_info\":{\"auth\":1,\"status\":\"Active\",\"exp_date\":\"1798761600\","
                        + "\"max_connections\":\"2\",\"active_cons\":1},\"server_info\":{}}");
        Account account = source.account(new Task());
        assertEquals(new Account("Active", 1798761600000L, 2, 1), account);
        account.check();
        answers.put("", "{\"user_info\":{\"auth\":\"1\",\"status\":\"Expired\",\"exp_date\":null}}");
        Account expired = source.account(new Task());
        assertEquals(0, expired.expires());
        assertEquals(Reason.EXPIRED, reason(expired::check));
        assertEquals(Reason.BLOCKED, reason(new Account("Banned", 0, 0, 0)::check));
    }

    @Test
    public void detailsAreLoadedPerFilm() throws Exception {
        answers.put(
                "get_vod_info&vod_id=7",
                "{\"info\":{\"plot\":\"P\",\"cast\":\"A, B\",\"director\":\"D\",\"genre\":\"Drama\","
                        + "\"country\":\"DE\",\"rating_5based\":4,\"releasedate\":\"1999-01-02\","
                        + "\"duration_secs\":\"60\",\"youtube_trailer\":\"abcdefghijk\","
                        + "\"movie_image\":\"http://p\",\"backdrop_path\":[\"x\",\"http://b\"]}}");
        Info info = source.info(Group.Kind.MOVIE, "7", new Task());
        assertEquals(
                new Details(
                        "P", "A, B", "D", "Drama", "DE", "8", 1999, 60_000,
                        "https://www.youtube.com/watch?v=abcdefghijk", "http://p", "http://b"),
                info.details());
        answers.put("get_vod_info&vod_id=8", "{\"info\":[]}");
        assertNull(source.info(Group.Kind.MOVIE, "8", new Task()).details());
    }

    @Test
    public void knowsTheClockOfTheServer() throws Exception {
        answers.put("", "{\"user_info\":{\"auth\":1},\"server_info\":{\"timezone\":\"Asia/Tokyo\"}}");
        assertEquals("Asia/Tokyo", source.zone(new Task()).getId());
        answers.put("", "{\"server_info\":{\"timezone\":\"Nowhere\"}}");
        assertEquals(java.time.ZoneId.systemDefault(), source.zone(new Task()));
    }

    @Test
    public void namesWhyTheLoginFails() {
        assertEquals(Reason.UNAUTHORIZED, reason(() -> source("wrong").account(new Task())));
        answers.put("", "[]");
        assertEquals(Reason.UNAUTHORIZED, reason(() -> source.account(new Task())));
        answers.put("", "<html>hello</html>");
        assertEquals(Reason.WRONG_FORMAT, reason(() -> source.account(new Task())));
        answers.put("", "{\"user_info\":");
        assertEquals(Reason.DAMAGED, reason(() -> source.account(new Task())));
        server.pages.clear();
        assertEquals(Reason.SERVER_ERROR, reason(() -> source.account(new Task())));
    }

    @Test
    public void loadsEverythingDespiteDifferentTypes() throws Exception {
        answers.put("get_live_categories", "[{\"category_id\":1,\"category_name\":\"News\"}]");
        answers.put(
                "get_live_streams",
                """
                {"0":{"num":"3","name":"ARD HD","stream_id":7,"stream_icon":"http:\\/\\/l\\/\\u00fc.png",
                "epg_channel_id":"ard.de","category_id":"1","tv_archive":"1","tv_archive_duration":"5"},
                "1":{"num":null,"name":"Radio","stream_id":"8","stream_type":"radio_streams",
                "epg_channel_id":null,"category_id":null,"category_ids":[1,2],"tv_archive":0},
                "2":{"name":"No id"},"3":"nonsense","4":{"name":"Evil","stream_id":"../../x"}}""");
        answers.put("get_vod_categories", "{}");
        answers.put(
                "get_vod_streams",
                "[{\"stream_id\":5,\"name\":\"Heat 4K\",\"rating\":8.3,\"year\":\"1995\","
                        + "\"container_extension\":\"mkv\",\"category_id\":9,\"stream_icon\":[]}]");
        answers.put("get_series_categories", "false");
        answers.put(
                "get_series",
                "[{\"series_id\":\"4\",\"name\":\"Dark\",\"cover\":\"\",\"plot\":\"P\","
                        + "\"releaseDate\":\"2017-12-01\"}]");
        assertEquals(3, source.load(found, new Task()));
        assertEquals(List.of(new Group(Group.Kind.CHANNEL, "1", "News")), found.groups);
        assertEquals(
                new Channel(
                        "7", "ARD HD", List.of("1"), "http://l/ü.png", 3, false, "ard.de", "ARD HD", 0,
                        new Catchup("xc", "", 5),
                        List.of(new Stream("xtream:live/7", "HD", Map.of(), Map.of()))),
                found.channels.get(0));
        assertTrue(found.channels.get(1).radio());
        assertEquals(List.of("1", "2"), found.channels.get(1).groups());
        assertNull(found.channels.get(1).catchup());
        Movie heat = found.movies.get(0);
        assertEquals("8.3", heat.rating());
        assertEquals(1995, heat.year());
        assertEquals("", heat.logo());
        assertEquals("xtream:movie/5.mkv", heat.stream().address());
        assertEquals(2017, found.series.get(0).year());
        assertEquals(List.of("xtream:guide"), found.guides);
    }

    @Test
    public void addressesAreCompletedWithChosenFormat() {
        String start = server.root + "/live/bob/p%2F%20w/7";
        assertEquals(start + ".ts", source.resolve(new Stream("xtream:live/7")).address());
        XtreamSource hls =
                new XtreamSource(
                        new Http(),
                        new XtreamAccess(server.root, "bob", "p/ w"),
                        Map.of(),
                        XtreamSource.Format.HLS);
        assertEquals(start + ".m3u8", hls.resolve(new Stream("xtream:live/7")).address());
        assertEquals(
                server.root + "/movie/bob/p%2F%20w/5.mkv",
                hls.resolve(new Stream("xtream:movie/5.mkv")).address());
        assertEquals(
                server.root + "/xmltv.php?" + LOGIN,
                source.resolve(new Stream("xtream:guide")).address());
    }

    @Test
    public void readsEpisodesInEveryShape() throws Exception {
        String one =
                "{\"id\":\"11\",\"episode_num\":2,\"title\":\"Two\",\"season\":1,"
                        + "\"container_extension\":\"mp4\",\"info\":{\"duration_secs\":60,\"plot\":\"P\"}}";
        String two = "{\"id\":12,\"episode_num\":\"1\",\"title\":\"One\",\"season\":\"1\",\"info\":[]}";
        String request = "get_series_info&series_id=4";
        for (String shape :
                List.of("{\"1\":[" + one + "," + two + "]}", "[[" + one + "," + two + "]]", "[" + one + "," + two + "]")) {
            answers.put(request, "{\"info\":{},\"episodes\":" + shape + "}");
            List<Episode> episodes = source.episodes("4", new Task());
            assertEquals(shape, 2, episodes.size());
            assertEquals(
                    new Episode(
                            "11", 1, 2, "Two", "P", "", 60_000,
                            new Stream("xtream:series/11.mp4")),
                    episodes.get(0));
        }
        answers.put(request, "{\"episodes\":null}");
        assertEquals(List.of(), source.episodes("4", new Task()));
        answers.put(request, "[]");
        assertEquals(List.of(), source.episodes("4", new Task()));
    }

    @Test
    public void incompleteOrRefusedAnswerFailsTheImport() {
        answers.put("get_live_streams", "[{\"name\":\"A\",\"stream_id\":1},{\"name\"");
        assertEquals(Reason.DAMAGED, reason(() -> source.load(found, new Task())));
        answers.put("get_live_streams", "\"Too many requests\"");
        assertEquals(Reason.WRONG_FORMAT, reason(() -> source.load(found, new Task())));
    }

    private static Object json(String text) throws IOException {
        return Json.read(new ByteArrayInputStream(text.getBytes(UTF_8)));
    }

    @Test
    public void jsonIsReadWithinLimits() throws Exception {
        assertEquals(
                Map.of("a", List.of("1", "-2.5e3", "true", "x\n\"ß\ud83d\ude00"), "c", Map.of()),
                json("\ufeff { \"a\" : [1, -2.5e3, true, \"x\\n\\\"\\u00df\\ud83d\\ude00\", null], \"b\":null, \"c\":{} } "));
        assertEquals(Reason.DAMAGED, reason(() -> json("[".repeat(100_000))));
        assertEquals(Reason.DAMAGED, reason(() -> json("[" + "1,".repeat(300_000) + "1]")));
        assertEquals(Reason.DAMAGED, reason(() -> json("{a:1}")));
        assertEquals(Reason.WRONG_FORMAT, reason(() -> json("[nope]")));
        int[] count = new int[1];
        InputStream large =
                M3uSourceTest.generate(
                        300_002,
                        i -> i == 0 ? "[" : i > 300_000 ? "]" : "{\"stream_id\":" + i + ",\"name\":\"N\"},");
        assertEquals(0, Json.each(large, entry -> count[0]++));
        assertEquals(300_000, count[0]);
    }
}
