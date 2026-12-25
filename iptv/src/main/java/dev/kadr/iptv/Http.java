package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.*;
import java.net.*;
import java.util.*;

/** Downloads with timeouts, size limits, redirects, progress and cancellation. */
public final class Http {
    public static final String USER_AGENT = "Kadr/0.1 (Android)";
    private static final int REDIRECTS = 8;
    private final int connectTimeout;
    private final int readTimeout;
    private final Proxy proxy;

    public Http() {
        this(15_000, 30_000);
    }

    /** Timeouts in milliseconds; the second one applies whenever the server falls silent. */
    public Http(int connectTimeout, int readTimeout) {
        this(connectTimeout, readTimeout, null);
    }

    private Http(int connectTimeout, int readTimeout, Proxy proxy) {
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        this.proxy = proxy;
    }

    /** With another timeout for silent servers. */
    public Http patience(int milliseconds) {
        return new Http(Math.min(connectTimeout, milliseconds), milliseconds, proxy);
    }

    /**
     * @param address such as host:8080, or empty for the proxy of the system
     */
    public Http through(String address) throws IptvException {
        if (address.isEmpty()) return new Http(connectTimeout, readTimeout, null);
        if (!validProxy(address)) throw new IptvException(Reason.INVALID_ADDRESS);
        int colon = address.lastIndexOf(':');
        // Resolved when connecting, because this may run where no network access is allowed.
        InetSocketAddress server =
                InetSocketAddress.createUnresolved(
                        address.substring(0, colon), Integer.parseInt(address.substring(colon + 1)));
        return new Http(connectTimeout, readTimeout, new Proxy(Proxy.Type.HTTP, server));
    }

    public static boolean validProxy(String address) {
        return address.matches("[A-Za-z0-9.-]{1,253}:\\d{1,5}")
                && Integer.parseInt(address.substring(address.lastIndexOf(':') + 1)) < 65_536;
    }

    /** Fetches the address whenever the content is opened. */
    public Content content(String address, Map<String, String> headers, long limit) {
        return task -> open(address, headers, limit, task);
    }

    /**
     * @param headers replace the default ones of the same name
     * @param limit most bytes to transfer
     * @return closes the connection when it is closed
     * @throws IptvException whatever goes wrong, also while reading
     */
    public InputStream open(String address, Map<String, String> headers, long limit, Task task)
            throws IptvException {
        return ask(address, headers, limit, task).body();
    }

    /**
     * @param address where the content was found after all redirects
     */
    record Answer(InputStream body, String address) {
        @Override
        public String toString() {
            return "Answer";
        }
    }

    /** The same as {@link #open} for content that refers to addresses next to its own. */
    Answer ask(String address, Map<String, String> headers, long limit, Task task)
            throws IptvException {
        URL url = parse(null, address);
        Map<String, String> sent = headers(headers);
        for (int i = 0; i <= REDIRECTS; i++) {
            HttpURLConnection connection = null;
            try {
                connection = connect(url, sent, task);
                int status = connection.getResponseCode();
                String location = connection.getHeaderField("Location");
                if (status / 100 == 3 && location != null) {
                    URL next = parse(url, location);
                    if (!sameOrigin(url, next)) {
                        sent.remove("Authorization");
                        sent.remove("Cookie");
                    }
                    url = next;
                    connection.disconnect();
                    continue;
                }
                String answer = status == 401 ? digest(connection, url, sent) : null;
                if (answer != null) {
                    sent.put("Authorization", answer);
                    connection.disconnect();
                    continue;
                }
                if (status == 401 || status == 403)
                    throw new IptvException(Reason.UNAUTHORIZED, status);
                if (status / 100 != 2) throw new IptvException(Reason.SERVER_ERROR, status);
                long length = connection.getContentLengthLong();
                if (length > limit) throw new IptvException(Reason.TOO_LARGE);
                return new Answer(
                        new Download(connection, length, limit, task), url.toString());
            } catch (IOException | RuntimeException failure) {
                if (connection != null) connection.disconnect();
                throw translate(failure, task);
            }
        }
        throw new IptvException(Reason.SERVER_ERROR);
    }

    private HttpURLConnection connect(URL url, Map<String, String> headers, Task task)
            throws IOException {
        HttpURLConnection connection = (HttpURLConnection)
                        (proxy == null ? url.openConnection() : url.openConnection(proxy));
        task.onCancel(connection::disconnect);
        connection.setConnectTimeout(connectTimeout);
        connection.setReadTimeout(readTimeout);
        // Followed by hand: Java refuses to change between http and https.
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        headers.forEach(connection::setRequestProperty);
        if (url.getUserInfo() != null && !headers.containsKey("Authorization"))
            connection.setRequestProperty(
                    "Authorization",
                    "Basic " + Base64.getEncoder().encodeToString(login(url).getBytes("UTF-8")));
        return connection;
    }

    /** User name and password with a colon between them. */
    private static String login(URL url) throws IOException {
        return URLDecoder.decode(url.getUserInfo().replace("+", "%2B"), "UTF-8");
    }

    /** Null if the server does not ask for this kind of login, or has already refused it. */
    private static String digest(
            HttpURLConnection connection, URL url, Map<String, String> sent) throws IOException {
        if (url.getUserInfo() == null || sent.containsKey("Authorization")) return null;
        String login = login(url);
        int colon = login.indexOf(':');
        List<String> challenges = new ArrayList<>();
        connection
                .getHeaderFields()
                .forEach(
                        (name, values) -> {
                            if ("WWW-Authenticate".equalsIgnoreCase(name)) challenges.addAll(values);
                        });
        for (String challenge : challenges) {
            String answer =
                    DigestLogin.answer(
                            challenge,
                            colon < 0 ? login : login.substring(0, colon),
                            colon < 0 ? "" : login.substring(colon + 1),
                            "GET",
                            url.getFile().isEmpty() ? "/" : url.getFile());
            if (answer != null) return answer;
        }
        return null;
    }

    private static Map<String, String> headers(Map<String, String> own) {
        Map<String, String> result = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        result.put("User-Agent", USER_AGENT);
        // Set explicitly, so that unpacking is left to Unpacked on every platform.
        result.put("Accept-Encoding", "gzip");
        own.forEach((name, value) -> result.put(Names.line(name), Names.line(value)));
        return result;
    }

    static URL parse(URL base, String address) throws IptvException {
        try {
            URL url = new URL(base, address.trim().replace(" ", "%20"));
            boolean web = url.getProtocol().equals("http") || url.getProtocol().equals("https");
            if (web && !url.getHost().isEmpty()) return url;
        } catch (MalformedURLException invalid) {
            // Its message contains the address.
        }
        throw new IptvException(Reason.INVALID_ADDRESS);
    }

    static boolean sameOrigin(URL a, URL b) {
        return a.getProtocol().equals(b.getProtocol())
                && a.getHost().equalsIgnoreCase(b.getHost())
                && port(a) == port(b);
    }

    private static int port(URL url) {
        return url.getPort() < 0 ? url.getDefaultPort() : url.getPort();
    }

    private static IptvException translate(Exception failure, Task task) {
        if (task.cancelled()) return new IptvException(Reason.CANCELLED);
        if (failure instanceof IptvException known) return known;
        if (failure instanceof SocketTimeoutException) return new IptvException(Reason.TIMEOUT);
        if (failure instanceof IllegalArgumentException)
            return new IptvException(Reason.INVALID_ADDRESS);
        return new IptvException(Reason.UNREACHABLE);
    }

    private static final class Download extends InputStream {
        private final HttpURLConnection connection;
        private final InputStream in;
        private final long length;
        private final long limit;
        private final Task task;
        private long count;

        Download(HttpURLConnection connection, long length, long limit, Task task)
                throws IOException {
            this.connection = connection;
            this.length = length;
            this.limit = limit;
            this.task = task;
            in = connection.getInputStream();
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        public int read(byte[] to, int from, int size) throws IOException {
            task.check();
            int read;
            try {
                read = in.read(to, from, size);
            } catch (IOException | RuntimeException failure) {
                throw translate(failure, task);
            }
            task.check();
            if (read < 0) {
                // Java does not complain when a server closes the connection too early.
                if (count < length) throw new IptvException(Reason.UNREACHABLE);
                task.progress(count, count);
                return -1;
            }
            count += read;
            if (count > limit) throw new IptvException(Reason.TOO_LARGE);
            task.progress(count, length);
            return read;
        }

        public void close() {
            // First, because closing the stream might read the rest of it.
            connection.disconnect();
            try {
                in.close();
            } catch (IOException | RuntimeException ignored) {
                // Nothing left to lose.
            }
        }
    }
}
