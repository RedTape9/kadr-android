package dev.kadr.iptv;

import com.sun.net.httpserver.*;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Local server for tests that sends bytes, also endlessly and to several clients at once. */
public final class StreamServer implements AutoCloseable {
    public interface Page {
        /** Writes the body; an exception cuts the connection. */
        void send(Headers request, OutputStream to) throws Exception;
    }

    public final Map<String, Page> pages = new ConcurrentHashMap<>();

    /** Paths in the order they were asked for. */
    public final List<String> asked = new CopyOnWriteArrayList<>();

    public final Map<String, Map<String, List<String>>> sent = new ConcurrentHashMap<>();
    public final AtomicInteger connections = new AtomicInteger();

    /** Broadcasts that were sent at the same time. */
    public final AtomicInteger most = new AtomicInteger();

    public final String root;
    private final HttpServer server;
    private final ExecutorService threads = Executors.newCachedThreadPool();

    public StreamServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(threads);
        server.createContext("/", this::answer);
        server.start();
        root = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        asked.add(path);
        sent.put(path, exchange.getRequestHeaders());
        Page page = pages.get(path);
        if (page == null) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(200, 0);
        try {
            page.send(exchange.getRequestHeaders(), exchange.getResponseBody());
        } catch (Exception cut) {
            throw new IOException("Cut");
        }
        exchange.close();
    }

    public void bytes(String path, byte[] body) {
        pages.put(path, (request, to) -> to.write(body));
    }

    public void text(String path, String body) {
        bytes(path, body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Sends packets of a transport stream until the client leaves. */
    public void endless(String path) {
        pages.put(
                path,
                (request, to) -> {
                    for (int i = 0; ; i++) {
                        to.write(packets(10, i));
                        to.flush();
                        Thread.sleep(5);
                    }
                });
    }

    /** One packet with the clock at that time, followed by others with the same number inside. */
    public static byte[] second(int time, int packets) {
        byte[] data = packets(packets, time);
        long ticks = time * 1000L * 90;
        data[3] = 0x30;
        data[4] = 7;
        data[5] = 0x10;
        for (int i = 0; i < 4; i++) data[6 + i] = (byte) (ticks >> 25 - 8 * i);
        data[10] = (byte) ((ticks & 1) << 7);
        return data;
    }

    /** A broadcast with a clock that runs fifty times as fast as it should. */
    public void broadcast(String path) {
        pages.put(
                path,
                (request, to) -> {
                    int open = connections.incrementAndGet();
                    most.accumulateAndGet(open, Math::max);
                    try {
                        for (int i = 0; ; i++) {
                            to.write(second(i, 20));
                            to.flush();
                            Thread.sleep(20);
                        }
                    } finally {
                        connections.decrementAndGet();
                    }
                });
    }

    /** Transport stream packets that all contain the same byte. */
    public static byte[] packets(int count, int content) {
        byte[] result = new byte[count * 188];
        Arrays.fill(result, (byte) content);
        for (int i = 0; i < count; i++) {
            result[i * 188] = 0x47;
            result[i * 188 + 1] = 1;
            result[i * 188 + 2] = 0;
            result[i * 188 + 3] = 0x10;
        }
        return result;
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }
}
