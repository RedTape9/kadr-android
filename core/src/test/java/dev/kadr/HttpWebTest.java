package dev.kadr;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import com.sun.net.httpserver.*;

import org.junit.*;

import java.io.IOException;
import java.net.*;
import java.util.*;

public class HttpWebTest {
    private HttpServer server;
    private String root;
    private final List<String> seen = new ArrayList<>();

    @Before
    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        root = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/", this::answer);
        server.start();
    }

    @After
    public void stop() {
        server.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        seen.add(
                exchange.getRequestMethod()
                        + " "
                        + path
                        + " "
                        + exchange.getRequestHeaders().getFirst("X-Key")
                        + " "
                        + new String(exchange.getRequestBody().readAllBytes(), UTF_8));
        int status = 200;
        if (path.equals("/away")) {
            exchange.getResponseHeaders().add("Location", "http://localhost.example/x");
            status = 302;
        } else if (path.equals("/near")) {
            exchange.getResponseHeaders().add("Location", "/ok");
            status = 301;
        } else if (path.equals("/bad")) status = 422;
        byte[] body = "Grüße".getBytes(UTF_8);
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private WebService.Reply send(String method, String path, String body) throws IOException {
        return new HttpWeb(true)
                .send(new WebService.Request(method, root + path, Map.of("X-Key", "a\r\nb"), body));
    }

    @Test
    public void sendsTextAndReadsRepliesAndErrors() throws IOException {
        assertEquals(new WebService.Reply(200, "Grüße"), send("POST", "/ok", "{\"ü\":1}"));
        assertEquals("POST /ok ab {\"ü\":1}", seen.get(0));
        assertEquals(new WebService.Reply(422, "Grüße"), send("GET", "/bad", null));
        assertEquals(200, send("GET", "/near", null).status());
    }

    @Test
    public void keysNeverReachAnotherServerOrAnOpenConnection() throws IOException {
        for (String address : List.of(root + "/away", "ftp://a/b", "file:///etc/passwd", "nonsense"))
            try {
                new HttpWeb(true).send(new WebService.Request("GET", address, Map.of(), null));
                fail(address);
            } catch (ServiceException expected) {
                assertEquals(ServiceException.Reason.SERVER, expected.reason);
            }
        try {
            new HttpWeb().send(new WebService.Request("GET", root + "/ok", Map.of(), null));
            fail();
        } catch (ServiceException expected) {
            assertEquals(1, seen.size());
        }
    }
}
