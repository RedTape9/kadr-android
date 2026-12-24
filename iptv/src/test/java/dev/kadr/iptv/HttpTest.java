package dev.kadr.iptv;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import com.sun.net.httpserver.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;

public class HttpTest {
    private final Http http = new Http(2000, 1000);
    private HttpServer server;
    private String root;
    private final Map<String, Headers> received = new ConcurrentHashMap<>();

    @Before
    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        root = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
    }

    @After
    public void stop() {
        server.stop(0);
        ((ExecutorService) server.getExecutor()).shutdownNow();
    }

    private void answer(String path, int status, String location, byte[] body) {
        server.createContext(
                path,
                exchange -> {
                    received.put(path, exchange.getRequestHeaders());
                    if (location != null) exchange.getResponseHeaders().set("Location", location);
                    exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
    }

    private String read(String address, Map<String, String> headers, long limit, Task task)
            throws IOException {
        try (InputStream in = Unpacked.open(http.content(address, headers, limit), 1000, task)) {
            return new String(in.readAllBytes(), UTF_8);
        }
    }

    private IptvException failure(String address, long limit) {
        IptvException failure =
                assertThrows(
                        IptvException.class, () -> read(address, Map.of(), limit, new Task()));
        assertFalse(failure.getMessage(), failure.getMessage().contains("secret"));
        assertNull(failure.getCause());
        return failure;
    }

    @Test
    public void sendsOwnHeadersAndReportsProgress() throws Exception {
        answer("/a", 200, null, "hello".getBytes(UTF_8));
        List<String> progress = new CopyOnWriteArrayList<>();
        Task task = new Task((bytes, total) -> progress.add(bytes + "/" + total));
        assertEquals("hello", read(root + "/a", Map.of("user-agent", "TV", "X-A", "1"), 100, task));
        assertEquals(List.of("TV"), received.get("/a").get("User-Agent"));
        assertEquals("1", received.get("/a").getFirst("X-A"));
        assertEquals("5/5", progress.get(progress.size() - 1));
        read(root + "/a", Map.of(), 100, new Task());
        assertEquals(Http.USER_AGENT, received.get("/a").getFirst("User-Agent"));
    }

    @Test
    public void unpacksCompressedAnswer() throws Exception {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(new GZIPOutputStream(packed))) {
            out.write("hello".getBytes(UTF_8));
        }
        answer("/gz", 200, null, packed.toByteArray());
        assertEquals("hello", read(root + "/gz", Map.of(), 1000, new Task()));
    }

    @Test
    public void followsRedirectsWithoutGivingAwayCredentials() throws Exception {
        String other = root.replace("127.0.0.1", "localhost");
        assertNotEquals(root, other);
        answer("/first", 302, "/second", new byte[0]);
        answer("/second", 307, other + "/third", new byte[0]);
        answer("/third", 200, null, "ok".getBytes(UTF_8));
        Map<String, String> headers = Map.of("Cookie", "c", "Authorization", "x", "User-Agent", "TV");
        assertEquals("ok", read(root + "/first", headers, 100, new Task()));
        assertEquals("c", received.get("/second").getFirst("Cookie"));
        assertNull(received.get("/third").getFirst("Cookie"));
        assertNull(received.get("/third").getFirst("Authorization"));
        assertEquals("TV", received.get("/third").getFirst("User-Agent"));
    }

    @Test
    public void sendsUserInformationOfTheAddress() throws Exception {
        answer("/user", 200, null, "ok".getBytes(UTF_8));
        read(root.replace("://", "://a:b%40c@") + "/user", Map.of(), 100, new Task());
        assertEquals("Basic YTpiQGM=", received.get("/user").getFirst("Authorization"));
    }

    @Test
    public void refusesEndlessRedirectsAndOtherSchemes() {
        answer("/loop", 302, "/loop", new byte[0]);
        answer("/file", 302, "file:///etc/passwd", new byte[0]);
        assertEquals(Reason.SERVER_ERROR, failure(root + "/loop", 100).reason());
        assertEquals(Reason.INVALID_ADDRESS, failure(root + "/file", 100).reason());
        for (String address : List.of("file:///secret", "secret", "http://", "ftp://secret/x"))
            assertEquals(address, Reason.INVALID_ADDRESS, failure(address, 100).reason());
    }

    @Test
    public void namesTheReasonOfFailures() throws Exception {
        answer("/404", 404, null, new byte[0]);
        answer("/403", 403, null, new byte[0]);
        assertEquals(404, failure(root + "/404?secret", 100).status());
        assertEquals(Reason.UNAUTHORIZED, failure(root + "/403", 100).reason());
        int port;
        try (ServerSocket closed = new ServerSocket(0)) {
            port = closed.getLocalPort();
        }
        assertEquals(
                Reason.UNREACHABLE, failure("http://127.0.0.1:" + port + "/secret", 100).reason());
    }

    @Test
    public void limitsTheSize() {
        answer("/big", 200, null, new byte[2000]);
        assertEquals(Reason.TOO_LARGE, failure(root + "/big", 1999).reason());
        assertEquals("Unpacked size", Reason.TOO_LARGE, failure(root + "/big", 5000).reason());
        server.createContext(
                "/chunked",
                exchange -> {
                    exchange.sendResponseHeaders(200, 0);
                    exchange.getResponseBody().write(new byte[900]);
                    exchange.close();
                });
        assertEquals(Reason.TOO_LARGE, failure(root + "/chunked", 800).reason());
    }

    @Test
    public void silentServerTimesOut() {
        CountDownLatch end = new CountDownLatch(1);
        silent(end);
        assertEquals(Reason.TIMEOUT, failure(root + "/silent", 100).reason());
        end.countDown();
    }

    private void silent(CountDownLatch end) {
        server.createContext(
                "/silent",
                exchange -> {
                    exchange.sendResponseHeaders(200, 50);
                    exchange.getResponseBody().write(1);
                    exchange.getResponseBody().flush();
                    try {
                        end.await();
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                    }
                });
    }

    /** The desktop's connection cannot be closed while waiting, so this server never falls silent. */
    @Test
    public void cancelInterruptsReading() throws Exception {
        CountDownLatch closed = new CountDownLatch(1);
        server.createContext(
                "/endless",
                exchange -> {
                    exchange.sendResponseHeaders(200, 0);
                    try (OutputStream out = exchange.getResponseBody()) {
                        while (true) {
                            out.write(1);
                            out.flush();
                            Thread.sleep(5);
                        }
                    } catch (IOException | InterruptedException gone) {
                        closed.countDown();
                    }
                });
        Task[] task = new Task[1];
        task[0] = new Task((bytes, total) -> { if (bytes > 1) task[0].cancel(); });
        IptvException failure =
                assertThrows(
                        IptvException.class,
                        () -> read(root + "/endless", Map.of(), 1 << 20, task[0]));
        assertEquals(Reason.CANCELLED, failure.reason());
        assertTrue("Connection stays open", closed.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void lostConnectionIsNoCompleteAnswer() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread answer =
                    new Thread(
                            () -> {
                                try (Socket client = socket.accept()) {
                                    client.getInputStream().read(new byte[4096]);
                                    client.getOutputStream()
                                            .write("HTTP/1.1 200 OK\r\nContent-Length: 50\r\n\r\nabc".getBytes(UTF_8));
                                } catch (IOException ignored) {
                                }
                            });
            answer.start();
            String address = "http://127.0.0.1:" + socket.getLocalPort() + "/";
            assertEquals(Reason.UNREACHABLE, failure(address, 100).reason());
            answer.join();
        }
    }

    @Test
    public void recognizesXtreamAddresses() throws Exception {
        XtreamAccess access =
                XtreamAccess.parse(
                                "http://h:8080/c/get.php?"
                                        + Login.encoded("a%20b", "c+d")
                                        + "&type=m3u_plus").get();
        assertEquals("http://h:8080/c", access.server());
        assertEquals("a b", access.user());
        assertEquals("c d", access.password());
        assertFalse(access.toString().contains("c d"));
        for (String other : List.of("http://h/get.php?username=a", "http://h/tv.m3u", "", "x"))
            assertTrue(other, XtreamAccess.parse(other).isEmpty());
        assertEquals("http://host:80", XtreamAccess.server(" host:80/ "));
        assertThrows(IptvException.class, () -> XtreamAccess.server("ftp://x"));
    }
}
