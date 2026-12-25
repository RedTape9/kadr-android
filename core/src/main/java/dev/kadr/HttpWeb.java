package dev.kadr;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Sends requests to web services, only encrypted and without following redirects to other servers,
 * which would learn the keys.
 */
public final class HttpWeb implements WebService {
    private static final int TIMEOUT = 15_000, REDIRECTS = 3, MOST = 8 << 20;
    private final boolean plain;

    public HttpWeb() {
        this(false);
    }

    /**
     * @param plain allows unencrypted connections, for tests
     */
    HttpWeb(boolean plain) {
        this.plain = plain;
    }

    @Override
    public Reply send(Request request) throws IOException {
        URL url = address(null, request.address());
        for (int i = 0; ; i++) {
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            try {
                Reply reply = send(connection, request);
                String target = connection.getHeaderField("Location");
                if (reply.status() / 100 != 3 || target == null) return reply;
                URL next = address(url, target);
                boolean same =
                        next.getHost().equalsIgnoreCase(url.getHost())
                                && next.getPort() == url.getPort();
                if (i >= REDIRECTS || !same || request.body() != null)
                    throw new ServiceException(ServiceException.Reason.SERVER);
                url = next;
            } catch (RuntimeException unusable) {
                throw new ServiceException(ServiceException.Reason.SERVER);
            } finally {
                connection.disconnect();
            }
        }
    }

    private URL address(URL base, String text) throws IOException {
        try {
            URL url = new URL(base, text);
            String protocol = url.getProtocol();
            if (protocol.equals("https") || plain && protocol.equals("http")) return url;
        } catch (MalformedURLException quotesIt) {
            /* Its message contains the address. */
        }
        throw new ServiceException(ServiceException.Reason.SERVER);
    }

    private static Reply send(HttpURLConnection connection, Request request) throws IOException {
        connection.setConnectTimeout(TIMEOUT);
        connection.setReadTimeout(TIMEOUT);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setRequestMethod(request.method());
        connection.setRequestProperty("Accept", "application/json");
        for (Map.Entry<String, String> header : request.headers().entrySet())
            connection.setRequestProperty(
                    header.getKey(), header.getValue().replaceAll("\\p{Cntrl}+", ""));
        if (request.body() != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(request.body().getBytes(StandardCharsets.UTF_8));
            }
        }
        int status = connection.getResponseCode();
        try (InputStream in =
                status < 400 ? connection.getInputStream() : connection.getErrorStream()) {
            return new Reply(status, in == null ? "" : text(in));
        }
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 14];
        for (int count; (count = in.read(buffer)) >= 0; ) {
            out.write(buffer, 0, count);
            if (out.size() > MOST) throw new ServiceException(ServiceException.Reason.SERVER);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Escapes one value of a query. */
    static String escape(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
