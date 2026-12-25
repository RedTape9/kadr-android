package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.sun.net.httpserver.*;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** A web server that knows ranges and logins and can fail on purpose. */
public final class FileServer implements AutoCloseable {
    public record Request(String method, String path, String query, Headers headers, String body) {
        /** Android's own classes do not include the type of the headers. */
        public String header(String name) {
            return headers.getFirst(name);
        }
    }

    public record Answer(int status, String type, byte[] body) {
        public static Answer text(int status, String body) {
            return new Answer(status, "application/xml", body.getBytes(UTF_8));
        }
    }

    public interface Handler {
        Answer answer(Request request);
    }

    public final Map<String, byte[]> files = new ConcurrentHashMap<>();
    public final List<Request> requests = Collections.synchronizedList(new ArrayList<>());
    public final String root;
    public volatile Handler handler = request -> null;
    public volatile String authorization;
    public volatile boolean ranges = true;
    public volatile String version = "\"1\"";
    public volatile String type = "video/x-matroska";

    /** Cuts the next answers off after so many bytes. */
    public final Queue<Integer> cuts = new ConcurrentLinkedQueue<>();

    private final HttpServer server;

    public FileServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", this::handle);
        server.start();
        root = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            URI uri = exchange.getRequestURI();
            Request request =
                    new Request(
                            exchange.getRequestMethod(),
                            uri.getRawPath(),
                            Objects.toString(uri.getRawQuery(), ""),
                            exchange.getRequestHeaders(),
                            new String(exchange.getRequestBody().readAllBytes(), UTF_8));
            requests.add(request);
            if (authorization != null
                    && !authorization.equals(request.headers.getFirst("Authorization"))) {
                exchange.sendResponseHeaders(401, -1);
                return;
            }
            Answer answer = handler.answer(request);
            byte[] file = files.get(uri.getPath());
            if (answer != null) {
                if (!answer.type.isEmpty()) exchange.getResponseHeaders().set("Content-Type", answer.type);
                boolean moved = answer.status / 100 == 3;
                if (moved)
                    exchange.getResponseHeaders().set("Location", new String(answer.body, UTF_8));
                boolean none = moved || answer.body.length == 0;
                exchange.sendResponseHeaders(answer.status, none ? -1 : answer.body.length);
                if (!none) exchange.getResponseBody().write(answer.body);
            } else if (file == null) exchange.sendResponseHeaders(404, -1);
            else send(exchange, file);
        } catch (IOException closed) {
            // Clients may leave whenever they like.
        }
    }

    private void send(HttpExchange exchange, byte[] file) throws IOException {
        String range = exchange.getRequestHeaders().getFirst("Range");
        int from = 0;
        if (range != null && ranges) from = Integer.parseInt(range.replaceAll("bytes=(\\d+)-.*", "$1"));
        Headers headers = exchange.getResponseHeaders();
        headers.set("ETag", version);
        headers.set("Content-Type", type);
        if (from >= file.length && from > 0) {
            headers.set("Content-Range", "bytes */" + file.length);
            exchange.sendResponseHeaders(416, -1);
            return;
        }
        boolean partial = range != null && ranges && file.length > 0;
        if (partial) headers.set("Content-Range", "bytes " + from + "-" + (file.length - 1) + "/" + file.length);
        int length = file.length - from;
        exchange.sendResponseHeaders(partial ? 206 : 200, length == 0 ? -1 : length);
        Integer cut = cuts.poll();
        exchange.getResponseBody().write(file, from, cut == null ? length : Math.min(cut, length));
        exchange.getResponseBody().flush();
    }

    public void close() {
        server.stop(0);
    }
}
