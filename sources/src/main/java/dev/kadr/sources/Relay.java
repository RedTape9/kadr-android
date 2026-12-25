package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Task;

import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/**
 * Hands contents to the video engine over HTTP within this device, so that logins never become part
 * of an address and sources can use any protocol. Addresses cannot be guessed by other apps.
 */
public final class Relay {
    /** Tells devices that they may jump to any byte, and that nothing is converted. */
    static final String FEATURES =
            "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000";

    private static final int KEPT = 64;
    private static final int CONNECTIONS = 16;
    private static final int TIMEOUT = 60_000;
    private final SecureRandom random = new SecureRandom();
    private final ThreadPoolExecutor workers =
            new ThreadPoolExecutor(0, CONNECTIONS, 30, TimeUnit.SECONDS, new SynchronousQueue<>());
    private final Map<String, Content> contents =
            new LinkedHashMap<>(16, .75f, true) {
                protected boolean removeEldestEntry(Map.Entry<String, Content> eldest) {
                    return size() > KEPT;
                }
            };
    private final InetAddress own, guest;
    private ServerSocket server;
    private boolean closed;

    public Relay() {
        this(null, null);
    }

    /**
     * For a device in the network instead of this one.
     *
     * @param own address where the device can reach this one
     * @param guest nobody else gets an answer
     */
    Relay(InetAddress own, InetAddress guest) {
        this.own = own;
        this.guest = guest;
    }

    /** Ends the server; transfers that are running may go on for a moment. */
    public synchronized void close() {
        closed = true;
        contents.clear();
        if (server != null) RawHttp.close(server);
        workers.shutdown();
    }

    /**
     * Valid until many others have been published.
     *
     * @param name lets the engine recognize the format
     */
    public synchronized String publish(Content content, String name) throws SourceException {
        if (closed) throw new SourceException(SourceException.Reason.CANCELLED);
        try {
            if (server == null || server.isClosed()) {
                server = new ServerSocket(0, 50, own == null ? InetAddress.getByName("127.0.0.1") : own);
                ServerSocket current = server;
                Thread thread = new Thread(() -> accept(current), "relay");
                thread.setDaemon(true);
                thread.start();
            }
        } catch (IOException failure) {
            throw new SourceException(SourceException.Reason.UNREACHABLE);
        }
        byte[] key = new byte[16];
        random.nextBytes(key);
        String token = String.format(Locale.ROOT, "%032x", new java.math.BigInteger(1, key));
        contents.put(token, content);
        String host = own == null ? "127.0.0.1" : own.getHostAddress().split("%")[0];
        if (own instanceof Inet6Address) host = "[" + host + "]";
        return "http://" + host + ":" + server.getLocalPort() + "/" + token + "/" + Paths.encode(name);
    }

    private synchronized Content find(String path) {
        String[] parts = path.split("/");
        return parts.length < 2 ? null : contents.get(parts[1]);
    }

    private void accept(ServerSocket server) {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                if (guest != null && !guest.equals(socket.getInetAddress())) {
                    socket.close();
                    continue;
                }
                try {
                    workers.execute(() -> serve(socket));
                } catch (RejectedExecutionException busy) {
                    socket.close();
                }
            } catch (IOException failure) {
                RawHttp.close(server);
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            socket.setSoTimeout(TIMEOUT);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            String[] request = RawHttp.line(in).split(" ");
            Map<String, String> headers = RawHttp.headers(in);
            OutputStream out = socket.getOutputStream();
            boolean head = request[0].equals("HEAD");
            Content content = request.length < 2 ? null : find(request[1]);
            if (!head && !request[0].equals("GET")) answer(out, "405 Method Not Allowed", Map.of());
            else if (content == null) answer(out, "404 Not Found", Map.of());
            else send(content, headers.getOrDefault("range", ""), head, out);
        } catch (IOException | RuntimeException gone) {
            // The engine closes connections whenever it seeks.
        }
    }

    private void send(Content content, String range, boolean head, OutputStream out)
            throws IOException {
        // Other forms, such as the last 500 bytes, may be ignored.
        boolean partial = range.matches("bytes=\\d{1,18}-\\d{0,18}");
        String[] bounds = partial ? range.substring(6).split("-") : new String[0];
        long from = partial ? Long.parseLong(bounds[0]) : 0;
        Content.Part part;
        try {
            part = content.open(from, new Task());
        } catch (SourceException failure) {
            answer(out, status(failure), Map.of());
            return;
        }
        try (part) {
            long end = part.size() < 0 ? -1 : part.size() - 1;
            if (bounds.length > 1 && end >= 0) end = Math.min(end, Long.parseLong(bounds[1]));
            if (partial && end >= 0 && from > end) {
                answer(out, "416 Range Not Satisfiable", Map.of("Content-Range", "bytes */" + part.size()));
                return;
            }
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Accept-Ranges", "bytes");
            if (guest != null) {
                headers.put("transferMode.dlna.org", "Streaming");
                headers.put("contentFeatures.dlna.org", FEATURES);
            }
            if (!part.type().isEmpty()) headers.put("Content-Type", part.type());
            // Without a size there is no valid answer to a range.
            boolean ranged = partial && end >= 0;
            if (!ranged && from > 0) {
                answer(out, "416 Range Not Satisfiable", Map.of());
                return;
            }
            if (end >= 0) headers.put("Content-Length", String.valueOf(end - from + 1));
            if (ranged) headers.put("Content-Range", "bytes " + from + "-" + end + "/" + part.size());
            if (!head) part.skipTo(from);
            answer(out, ranged ? "206 Partial Content" : "200 OK", headers);
            if (!head) copy(part.in(), out, end < 0 ? Long.MAX_VALUE : end - from + 1);
        }
    }

    private static String status(SourceException failure) {
        return switch (failure.reason()) {
            case UNAUTHORIZED -> "403 Forbidden";
            case NOT_FOUND -> "404 Not Found";
            default -> "502 Bad Gateway";
        };
    }

    private static void answer(OutputStream out, String status, Map<String, String> headers)
            throws IOException {
        StringBuilder head = new StringBuilder("HTTP/1.1 " + status + "\r\nConnection: close\r\n");
        headers.forEach(
                (name, value) ->
                        head.append(name).append(": ").append(value.replaceAll("[\\r\\n]", "")).append("\r\n"));
        if (!status.startsWith("20")) head.append("Content-Length: 0\r\n");
        out.write(head.append("\r\n").toString().getBytes(UTF_8));
        out.flush();
    }

    private static void copy(InputStream in, OutputStream out, long count) throws IOException {
        byte[] buffer = new byte[1 << 16];
        for (long left = count; left > 0; ) {
            int read = in.read(buffer, 0, (int) Math.min(buffer.length, left));
            if (read < 0) return;
            out.write(buffer, 0, read);
            left -= read;
        }
    }
}
