package dev.kadr.iptv;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Local server for tests. Android's own classes do not include one to compile against. */
public final class PageServer implements AutoCloseable {
    /** Body by path, made from the query. Everything else is answered with 404. */
    public final Map<String, Function<String, String>> pages = new ConcurrentHashMap<>();

    /** Header fields of every request, by path. */
    public final Map<String, Map<String, List<String>>> sent = new ConcurrentHashMap<>();

    public final String root;
    private final HttpServer server;

    public PageServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    sent.put(exchange.getRequestURI().getPath(), exchange.getRequestHeaders());
                    var page = pages.get(exchange.getRequestURI().getPath());
                    String query = Objects.toString(exchange.getRequestURI().getRawQuery(), "");
                    byte[] body = page == null ? new byte[0] : page.apply(query).getBytes(UTF_8);
                    exchange.sendResponseHeaders(
                            page == null ? 404 : 200, body.length == 0 ? -1 : body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        root = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void page(String path, String text) {
        pages.put(path, query -> text);
    }

    public void close() {
        server.stop(0);
    }
}
