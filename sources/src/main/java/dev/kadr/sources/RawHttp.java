package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.*;
import java.net.*;
import java.util.*;

import javax.net.ssl.*;

/** One HTTP/1.1 request on a socket of its own: Java's client refuses methods of WebDAV. */
final class RawHttp {
    private static final int LONGEST_LINE = 1 << 14;
    private static final int MOST_HEADERS = 200;
    private final int connectTimeout;
    private final int readTimeout;

    RawHttp(int connectTimeout, int readTimeout) {
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    Web.Reply send(String method, URL url, Map<String, String> headers, String body, Task task)
            throws IOException {
        Socket socket = connect(url, task);
        try {
            byte[] content = body == null ? new byte[0] : body.getBytes(UTF_8);
            StringBuilder head = new StringBuilder();
            head.append(method).append(' ').append(url.getFile().isEmpty() ? "/" : url.getFile());
            head.append(" HTTP/1.1\r\nHost: ").append(url.getHost());
            if (url.getPort() >= 0) head.append(':').append(url.getPort());
            head.append("\r\nConnection: close\r\nContent-Length: ").append(content.length);
            headers.forEach((name, value) -> head.append("\r\n").append(name).append(": ").append(value));
            head.append("\r\n\r\n");
            OutputStream out = socket.getOutputStream();
            out.write(head.toString().getBytes(UTF_8));
            out.write(content);
            out.flush();
            return read(socket, task);
        } catch (IOException | RuntimeException failure) {
            socket.close();
            throw failure;
        }
    }

    private Socket connect(URL url, Task task) throws IOException {
        Socket plain = new Socket();
        task.onCancel(() -> close(plain));
        try {
            String host = url.getHost();
            if (host.startsWith("[")) host = host.substring(1, host.length() - 1);
            plain.connect(new InetSocketAddress(host, Web.port(url)), connectTimeout);
            plain.setSoTimeout(readTimeout);
            return url.getProtocol().equals("https") ? secure(plain, host, Web.port(url)) : plain;
        } catch (IOException | RuntimeException failure) {
            plain.close();
            throw failure;
        }
    }

    /** Checks the certificate and that it belongs to the host. */
    static Socket secure(Socket plain, String host, int port) throws IOException {
        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        SSLSocket socket = (SSLSocket) factory.createSocket(plain, host, port, true);
        SSLParameters parameters = socket.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        socket.setSSLParameters(parameters);
        socket.startHandshake();
        return socket;
    }

    static void close(Closeable resource) {
        try {
            resource.close();
        } catch (IOException ignored) {
            // Nothing left to lose.
        }
    }

    private static Web.Reply read(Socket socket, Task task) throws IOException {
        InputStream in = new BufferedInputStream(socket.getInputStream(), 1 << 16);
        int status;
        Map<String, String> headers;
        do {
            String[] start = line(in).split(" ", 3);
            if (start.length < 2 || !start[0].startsWith("HTTP/") || !start[1].matches("\\d{3}"))
                throw new SourceException(Reason.WRONG_FORMAT);
            status = Integer.parseInt(start[1]);
            headers = headers(in);
        } while (status / 100 == 1);
        boolean chunked =
                headers.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT).contains("chunked");
        long length = chunked ? -1 : new Web.Reply(status, headers, in).length();
        InputStream body = chunked ? new Chunks(in) : in;
        return new Web.Reply(status, headers, new Web.Body(body, length, () -> close(socket), task));
    }

    static Map<String, String> headers(InputStream in) throws IOException {
        Map<String, String> result = new HashMap<>();
        for (int i = 0; i < MOST_HEADERS; i++) {
            String line = line(in);
            if (line.isEmpty()) return result;
            int colon = line.indexOf(':');
            if (colon > 0)
                result.putIfAbsent(
                        line.substring(0, colon).trim().toLowerCase(Locale.ROOT),
                        line.substring(colon + 1).trim());
        }
        throw new SourceException(Reason.WRONG_FORMAT);
    }

    /** Without the end of the line. */
    static String line(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int b = in.read(); b != '\n'; b = in.read()) {
            if (b < 0) throw new EOFException();
            if (line.size() > LONGEST_LINE) throw new SourceException(Reason.WRONG_FORMAT);
            if (b != '\r') line.write(b);
        }
        return new String(line.toByteArray(), ISO_8859_1);
    }

    private static final class Chunks extends InputStream {
        private final InputStream in;
        private long left;
        private boolean started, ended;

        Chunks(InputStream in) {
            this.in = in;
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        public int read(byte[] to, int from, int size) throws IOException {
            if (left == 0 && !ended) next();
            if (ended) return -1;
            int read = in.read(to, from, (int) Math.min(size, left));
            if (read < 0) throw new EOFException();
            left -= read;
            return read;
        }

        private void next() throws IOException {
            if (started) line(in);
            started = true;
            String size = line(in).split(";", 2)[0].trim();
            if (!size.matches("[0-9a-fA-F]{1,15}")) throw new SourceException(Reason.WRONG_FORMAT);
            left = Long.parseLong(size, 16);
            ended = left == 0;
        }

        public void close() throws IOException {
            in.close();
        }
    }
}
