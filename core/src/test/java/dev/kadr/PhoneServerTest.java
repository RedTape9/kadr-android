package dev.kadr;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import org.junit.*;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class PhoneServerTest {
    private static final PhoneServer.Page PAGE =
            new PhoneServer.Page(
                    "de",
                    "Liste <1>",
                    "Hinweis",
                    "Senden",
                    "Fertig",
                    List.of(
                            new PhoneServer.Field("Adresse", PhoneServer.Kind.LINE),
                            new PhoneServer.Field("Text", PhoneServer.Kind.LINES)));
    private final BlockingQueue<List<String>> received = new LinkedBlockingQueue<>();
    private PhoneServer server;
    private URI address;

    @Before
    public void start() throws IOException {
        server = new PhoneServer(InetAddress.getByName("127.0.0.1"), PAGE, received::add);
        address = URI.create(server.address());
    }

    @After
    public void stop() {
        server.close();
    }

    private String request(String text) throws IOException {
        try (Socket socket = new Socket(address.getHost(), address.getPort())) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(text.getBytes(UTF_8));
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = socket.getInputStream().read(buffer)) > 0; ) all.write(buffer, 0, n);
            return new String(all.toByteArray(), UTF_8);
        }
    }

    private String get(String path, String host) throws IOException {
        return request("GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\n\r\n");
    }

    private String post(String body) throws IOException {
        return request(
                "POST "
                        + address.getPath()
                        + " HTTP/1.1\r\nHost: "
                        + address.getAuthority()
                        + "\r\nContent-Length: "
                        + body.length()
                        + "\r\n\r\n"
                        + body);
    }

    @Test
    public void showsTheFormAndTakesOneAnswer() throws Exception {
        String form = get(address.getPath(), address.getAuthority());
        assertTrue(form, form.startsWith("HTTP/1.1 200"));
        assertTrue(form.contains("Liste &lt;1&gt;"));
        assertTrue(form.contains("Adresse"));
        assertTrue(form.contains("no-store"));
        String done = post("f0=http%3A%2F%2Fa.example%2Flist%3Fa%3D1&f1=1%0D%0A2&f7=x&other=y");
        assertTrue(done, done.contains("Fertig"));
        assertEquals(
                List.of("http://a.example/list?a=1", "1\n2"), received.poll(5, TimeUnit.SECONDS));
        assertThrows(IOException.class, () -> post("f0=again"));
        assertTrue(received.isEmpty());
    }

    @Test
    public void theCodeIsNeededAndDiffersEachTime() throws Exception {
        assertTrue(get("/", address.getAuthority()).startsWith("HTTP/1.1 404"));
        String wrong = get("/aaaaaaaaaaaaaaaa", address.getAuthority());
        assertTrue(wrong.startsWith("HTTP/1.1 404"));
        assertFalse(wrong.contains("Liste"));
        try (PhoneServer other =
                new PhoneServer(InetAddress.getByName("127.0.0.1"), PAGE, received::add)) {
            assertNotEquals(address.getPath(), URI.create(other.address()).getPath());
        }
        assertTrue(address.getPath().length() > 16);
    }

    @Test
    public void websitesCannotReachItUnderTheirOwnName() throws Exception {
        assertTrue(get(address.getPath(), "evil.example").startsWith("HTTP/1.1 404"));
    }

    @Test
    public void tooMuchIsRefused() throws Exception {
        String head =
                "POST " + address.getPath() + " HTTP/1.1\r\nHost: " + address.getAuthority() + "\r\n";
        assertTrue(request(head + "Content-Length: 999999\r\n\r\n").startsWith("HTTP/1.1 413"));
        assertTrue(request(head + "\r\n").startsWith("HTTP/1.1 413"));
        assertTrue(post("f0=%zz").startsWith("HTTP/1.1 400"));
        assertTrue(received.isEmpty());
        assertTrue(get(address.getPath(), address.getAuthority()).startsWith("HTTP/1.1 200"));
    }

    @Test
    public void guessingEndsIt() throws Exception {
        boolean closed = false;
        for (int i = 0; i < 60 && !closed; i++)
            try {
                get("/wrong" + i, address.getAuthority());
            } catch (IOException refused) {
                closed = true;
            }
        assertTrue(closed);
    }

    @Test
    public void nobodyListensAfterwards() throws Exception {
        server.close();
        String answer = "";
        try {
            answer = get(address.getPath(), address.getAuthority());
        } catch (IOException refused) {
            // The system may still take a connection for a moment, but nobody answers it.
        }
        assertEquals("", answer);
    }

    @Test
    public void onlyTheHomeNetworkIsAllowed() {
        for (String outside : List.of("0.0.0.0", "8.8.8.8", "::1"))
            assertThrows(
                    IOException.class,
                    () -> new PhoneServer(InetAddress.getByName(outside), PAGE, received::add));
    }
}
