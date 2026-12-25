package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Http;
import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.*;
import java.net.*;
import java.util.*;

/** HTTP with any method, headers and byte ranges. */
public final class Web {
    /** Enough for a folder with many thousands of entries. */
    static final long LISTING = 32 << 20;

    private static final int REDIRECTS = 5;
    private static final Set<String> STANDARD = Set.of("GET", "HEAD", "POST", "PUT", "DELETE");
    /** Everything else might be a login. */
    private static final Set<String> HARMLESS =
            Set.of("user-agent", "accept", "accept-encoding", "range", "if-range", "depth", "content-type");
    private final int connectTimeout;
    private final int readTimeout;

    public Web() {
        this(10_000, 30_000);
    }

    /** Timeouts in milliseconds; the second one applies whenever the server falls silent. */
    public Web(int connectTimeout, int readTimeout) {
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    /**
     * An answer of any status.
     *
     * @param headers with names in lower case
     */
    record Reply(int status, Map<String, String> headers, InputStream body) implements Closeable {
        String header(String name) {
            return headers.getOrDefault(name, "");
        }

        long length() {
            try {
                return Long.parseLong(header("content-length").trim());
            } catch (NumberFormatException unknown) {
                return -1;
            }
        }

        public void close() {
            try {
                body.close();
            } catch (IOException | RuntimeException ignored) {
                // Nothing left to lose.
            }
        }
    }

    static URL url(String address) throws SourceException {
        try {
            URL url = new URL(address.trim());
            boolean web = url.getProtocol().equals("http") || url.getProtocol().equals("https");
            // A login in the address would end up in messages.
            if (web && !url.getHost().isEmpty() && url.getUserInfo() == null) return url;
        } catch (MalformedURLException invalid) {
            // Its message contains the address.
        }
        throw new SourceException(Reason.INVALID_ADDRESS);
    }

    static boolean sameOrigin(URL a, URL b) {
        return a.getProtocol().equals(b.getProtocol())
                && a.getHost().equalsIgnoreCase(b.getHost())
                && port(a) == port(b);
    }

    static int port(URL url) {
        return url.getPort() < 0 ? url.getDefaultPort() : url.getPort();
    }

    /** Answers with a status of 2xx only. */
    Reply send(String method, String address, Map<String, String> headers, String body, Task task)
            throws SourceException {
        Reply reply = exchange(method, address, headers, body, task);
        if (reply.status / 100 == 2) return reply;
        reply.close();
        throw SourceException.status(reply.status);
    }

    /** Follows redirects, but never takes a login to another server. */
    Reply exchange(
            String method, String address, Map<String, String> headers, String body, Task task)
            throws SourceException {
        URL url = url(address);
        Map<String, String> sent = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        sent.put("User-Agent", Http.USER_AGENT);
        sent.put("Accept-Encoding", "identity");
        headers.forEach((name, value) -> sent.put(name, value.replaceAll("[\\r\\n]", "")));
        try {
            for (int i = 0; i <= REDIRECTS; i++) {
                task.check();
                Reply reply =
                        STANDARD.contains(method)
                                ? standard(method, url, sent, body, task)
                                : new RawHttp(connectTimeout, readTimeout)
                                        .send(method, url, sent, body, task);
                String location = reply.header("location");
                if (reply.status / 100 != 3 || location.isEmpty()) return reply;
                reply.close();
                URL next = url(new URL(url, location).toString());
                if (!sameOrigin(url, next))
                    sent.keySet().removeIf(name -> !HARMLESS.contains(name.toLowerCase(Locale.ROOT)));
                url = next;
            }
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
        throw new SourceException(Reason.SERVER_ERROR);
    }

    private Reply standard(
            String method, URL url, Map<String, String> headers, String body, Task task)
            throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        task.onCancel(connection::disconnect);
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(connectTimeout);
            connection.setReadTimeout(readTimeout);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            headers.forEach(connection::setRequestProperty);
            if (body != null) {
                byte[] bytes = body.getBytes(UTF_8);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = connection.getResponseCode();
            Map<String, String> received = new HashMap<>();
            for (var header : connection.getHeaderFields().entrySet())
                if (header.getKey() != null && !header.getValue().isEmpty())
                    received.put(header.getKey().toLowerCase(Locale.ROOT), header.getValue().get(0));
            InputStream in = status < 400 ? connection.getInputStream() : connection.getErrorStream();
            if (in == null || method.equals("HEAD")) in = new ByteArrayInputStream(new byte[0]);
            Reply reply = new Reply(status, received, in);
            long length = method.equals("HEAD") ? -1 : reply.length();
            return new Reply(status, received, new Body(in, length, connection::disconnect, task));
        } catch (IOException | RuntimeException failure) {
            connection.disconnect();
            throw failure;
        }
    }

    /** Reads a short answer as text. */
    static String text(InputStream in, long limit) throws IOException {
        return new String(bytes(in, limit), UTF_8);
    }

    public static byte[] bytes(InputStream in, long limit) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 14];
        for (int read; (read = in.read(buffer)) >= 0; ) {
            result.write(buffer, 0, read);
            if (result.size() > limit) throw new SourceException(Reason.TOO_LARGE);
        }
        return result.toByteArray();
    }

    /** Stops after a number of bytes, so that no answer can fill the memory. */
    static InputStream limited(InputStream in, long limit) {
        return new FilterInputStream(in) {
            private long left = limit;

            public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            public int read(byte[] to, int from, int size) throws IOException {
                int read = in.read(to, from, size);
                left -= Math.max(0, read);
                if (left < 0) throw new SourceException(Reason.TOO_LARGE);
                return read;
            }
        };
    }

    /** Notices a connection that ends too early, and closes it for good. */
    static final class Body extends InputStream {
        private final InputStream in;
        private final Runnable disconnect;
        private final Task task;
        private long left;
        private final boolean known;

        /**
         * @param length -1 if unknown
         */
        Body(InputStream in, long length, Runnable disconnect, Task task) {
            this.in = in;
            this.disconnect = disconnect;
            this.task = task;
            known = length >= 0;
            left = length;
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        public int read(byte[] to, int from, int size) throws IOException {
            if (known && left == 0) return -1;
            try {
                task.check();
                int read = in.read(to, from, known ? (int) Math.min(size, left) : size);
                if (read < 0 && known) throw new EOFException();
                if (known) left -= read;
                return read;
            } catch (IOException | RuntimeException failure) {
                throw SourceException.of(failure, task);
            }
        }

        public void close() {
            // First, because closing the stream might read the rest of it.
            disconnect.run();
            try {
                in.close();
            } catch (IOException | RuntimeException ignored) {
                // Nothing left to lose.
            }
        }
    }
}
