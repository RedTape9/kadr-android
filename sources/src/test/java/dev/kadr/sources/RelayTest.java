package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import org.junit.*;

import java.net.*;
import java.util.*;

public class RelayTest {
    private final byte[] file = sample(300_000);
    private final Relay relay = new Relay();
    private FileServer server;

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.files.put("/film", file);
    }

    @After
    public void stop() {
        server.close();
    }

    private String publish(String path) throws Exception {
        return relay.publish(
                new WebContent(new Web(2000, 2000), server.root + path, Map.of("Authorization", "secret")),
                "Mein Film.mkv");
    }

    private static HttpURLConnection get(String address, String range) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        if (range != null) connection.setRequestProperty("Range", range);
        return connection;
    }

    private void check(String address, String range, int from, int to) throws Exception {
        HttpURLConnection connection = get(address, range);
        assertEquals(206, connection.getResponseCode());
        assertEquals("bytes " + from + "-" + to + "/300000", connection.getHeaderField("Content-Range"));
        assertArrayEquals(
                Arrays.copyOfRange(file, from, to + 1), connection.getInputStream().readAllBytes());
    }

    @Test
    public void passesOnRangesWithoutRevealingTheLogin() throws Exception {
        String address = publish("/film");
        assertTrue(address, address.matches("http://127\\.0\\.0\\.1:\\d+/[0-9a-f]{32}/Mein%20Film\\.mkv"));
        HttpURLConnection all = get(address, null);
        assertEquals(200, all.getResponseCode());
        assertEquals("video/x-matroska", all.getContentType());
        assertArrayEquals(file, all.getInputStream().readAllBytes());
        assertEquals("secret", server.requests.get(0).headers().getFirst("Authorization"));
        check(address, "bytes=0-", 0, 299_999);
        check(address, "bytes=299000-", 299_000, 299_999);
        check(address, "bytes=10-19", 10, 19);
        assertEquals(416, get(address, "bytes=300000-").getResponseCode());
    }

    @Test
    public void seeksEvenIfTheServerCannot() throws Exception {
        server.ranges = false;
        check(publish("/film"), "bytes=200000-", 200_000, 299_999);
    }

    @Test
    public void unknownAddressesAndFailuresHaveAStatus() throws Exception {
        String address = publish("/film");
        assertEquals(404, get(address.replaceAll("[0-9a-f]{32}", "0".repeat(32)), null).getResponseCode());
        assertEquals(404, get(publish("/missing"), null).getResponseCode());
        server.close();
        assertEquals(502, get(address, null).getResponseCode());
    }
}
