package dev.kadr.iptv;

import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;

import java.io.IOException;
import java.util.*;

/** Devices in the home network, rebuilt from the answers they give. */
public class HomeSourcesTest {
    private final Recorder found = new Recorder();
    private final Http http = new Http(2000, 2000);
    private PageServer server;

    @Before
    public void start() throws IOException {
        server = new PageServer();
    }

    @After
    public void stop() {
        server.close();
    }

    private static final String ARD = "1:0:19:283D:3FB:1:C00000:0:0:0:";

    @Test
    public void enigmaOffersItsBouquets() throws Exception {
        server.page(
                "/api/getallservices",
                "{\"result\":true,\"services\":[{\"servicename\":\"Favoriten\",\"servicereference\":"
                        + "\"1:7:1:0:0:0:0:0:0:0:FROM BOUQUET \\\"fav.tv\\\"\",\"subservices\":["
                        + "{\"servicename\":\"Das Erste HD\",\"servicereference\":\"" + ARD + "\",\"pos\":1},"
                        + "{\"servicename\":\"Info\",\"servicereference\":\"1:64:0:0:0:0:0:0:0:0::Info\"},"
                        + "{\"servicename\":\"Radio\",\"servicereference\":\"1:0:2:6DCB:44D:1:C00000:0:0:0:\"},"
                        + "{\"servicename\":\"Netz\",\"servicereference\":"
                        + "\"4097:0:1:0:0:0:0:0:0:0:http%3a//h/1:Netz\"}]}]}");
        Enigma2Source source = new Enigma2Source(http, server.root, "root", "a b", Map.of());
        source.load(found, new Task());
        assertEquals(
                List.of("Das Erste HD", "Radio", "Netz"),
                found.channels.stream().map(Channel::name).toList());
        assertEquals("Favoriten", found.groups.get(0).title());
        assertTrue(found.channels.get(1).radio());
        Stream stored = found.channels.get(0).streams().get(0);
        assertFalse(stored.address().contains("root"));
        assertEquals("http://root:a%20b@127.0.0.1:8001/" + ARD, source.resolve(stored).address());
        assertEquals(
                "http://h/1", source.resolve(found.channels.get(2).streams().get(0)).address());
        assertEquals(
                server.root + "/picon/1_0_19_283D_3FB_1_C00000_0_0_0.png",
                found.channels.get(0).logo());
        assertEquals(1, found.guides.size());
    }

    @Test
    public void enigmaTellsWhatIsOn() throws Exception {
        server.pages.put(
                "/api/epgmulti",
                query ->
                        query.startsWith("bRef=1%3A7%3A1")
                                ? "{\"events\":[{\"sref\":\"" + ARD + "\",\"title\":\"Tatort\","
                                        + "\"begin_timestamp\":1700000000,\"duration_sec\":5400,"
                                        + "\"shortdesc\":\"Kurz\",\"longdesc\":\"Lang\",\"genre\":\"Krimi\"},"
                                        + "{\"sref\":\"x\",\"title\":null}]}"
                                : "{}");
        server.page(
                "/api/getservices",
                "{\"services\":[{\"servicename\":\"Fav\",\"servicereference\":"
                        + "\"1:7:1:0:0:0:0:0:0:0:FROM BOUQUET \\\"fav.tv\\\"\"}]}");
        List<Programme> programmes = new ArrayList<>();
        Enigma2Source source = new Enigma2Source(http, server.root, "", "", Map.of());
        int skipped = source.guide("enigma2:guide").load(sink(programmes), new Task());
        assertEquals(1, skipped);
        assertEquals("Tatort", programmes.get(0).title());
        assertEquals(5_400_000, programmes.get(0).stop() - programmes.get(0).start());
        assertEquals("Lang", programmes.get(0).description());
        assertEquals("enigma2." + ARD.toLowerCase(), Names.id(programmes.get(0).channel()));
        assertNull(source.guide("http://other"));
    }

    private static GuideSink sink(List<Programme> to) {
        return new GuideSink() {
            public void channel(String id, List<String> names) {}

            public void programme(Programme programme) {
                to.add(programme);
            }
        };
    }

    @Test
    public void tvheadendOffersItsChannels() throws Exception {
        server.page("/api/channeltag/grid", "{\"entries\":[{\"uuid\":\"t1\",\"name\":\"HD\",\"enabled\":true}]}");
        server.page(
                "/api/channel/grid",
                "{\"entries\":[{\"uuid\":\"c1\",\"name\":\"ZDF\",\"number\":2,\"enabled\":true,"
                        + "\"tags\":[\"t1\",\"gone\"],\"icon_public_url\":\"imagecache/7\"},"
                        + "{\"uuid\":\"c2\",\"name\":\"Aus\",\"enabled\":false}],\"total\":2}");
        TvheadendSource source =
                new TvheadendSource(http, server.root + "/tvh", "me", "pw", Map.of());
        assertEquals(
                "The folder counts", Reason.SERVER_ERROR,
                assertThrows(IptvException.class, () -> source.load(found, new Task())).reason());
        TvheadendSource right = new TvheadendSource(http, server.root, "me", "pw", Map.of());
        right.load(found, new Task());
        assertEquals(1, found.channels.size());
        Channel channel = found.channels.get(0);
        assertEquals(List.of("t1"), channel.groups());
        assertEquals("c1", channel.guideId());
        assertEquals(server.root + "/imagecache/7", channel.logo());
        String login = server.root.replace("http://", "http://me:pw@");
        assertEquals(
                login + "/stream/channel/c1", right.resolve(channel.streams().get(0)).address());
        assertEquals(
                login + "/xmltv/channels", right.resolve(new Stream(found.guides.get(0))).address());
    }

    @Test
    public void fritzBoxListsBecomeOneSource() throws Exception {
        server.page(
                "/dvb/m3u/tvhd.m3u",
                "#EXTM3U\n#EXTINF:0,Das Erste HD\n#EXTVLCOPT:network-caching=1000\n"
                        + "rtsp://192.168.178.1:554/?avm=1&freq=330&pids=0,16\n");
        server.page("/dvb/m3u/radio.m3u", "#EXTM3U\n#EXTINF:0,Bayern 3\nrtsp://192.168.178.1:554/?avm=1&r\n");
        new FritzBoxSource(http, server.root, Map.of()).load(found, new Task());
        assertEquals(
                List.of("Das Erste HD", "Bayern 3"),
                found.channels.stream().map(Channel::name).toList());
        assertFalse(found.channels.get(0).radio());
        assertTrue(found.channels.get(1).radio());
        assertEquals(List.of("HD", "Radio"), found.groups.stream().map(Group::title).toList());
        assertEquals("1000", found.channels.get(0).streams().get(0).options().get("network-caching"));
        server.pages.clear();
        assertEquals(
                Reason.SERVER_ERROR,
                assertThrows(
                                IptvException.class,
                                () ->
                                        new FritzBoxSource(http, server.root, Map.of())
                                                .load(found, new Task()))
                        .reason());
    }

    @Test
    public void digestAnswersMatchTheStandard() {
        // Example of RFC 2617, section 3.5.
        String challenge =
                "Digest realm=\"testrealm@host.com\", qop=\"auth,auth-int\","
                        + " nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\","
                        + " opaque=\"5ccc069c403ebaf9f0171e9517f40e41\"";
        String answer =
                DigestLogin.answer(
                        challenge, "Mufasa", "Circle Of Life", "GET", "/dir/index.html", "0a4f113b");
        assertTrue(answer, answer.contains("response=\"6629fae49393a05397450978507c4ef1\""));
        assertTrue(answer, answer.contains("opaque=\"5ccc069c403ebaf9f0171e9517f40e41\""));
        assertNull(DigestLogin.answer("Basic realm=\"x\"", "a", "b", "GET", "/", "c"));
        assertNull(DigestLogin.answer("Digest realm=\"x\", nonce=\"n\", algorithm=X", "a", "b", "GET", "/", "c"));
    }
}
