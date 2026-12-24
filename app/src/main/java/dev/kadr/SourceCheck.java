package dev.kadr;

import android.net.Uri;
import android.util.Base64;

import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Asks a server why an address failed, because the engine does not tell. */
final class SourceCheck {
    private static final int TIMEOUT = 5000;

    private SourceCheck() {}

    /** Blocks; {@link Failure#NETWORK} also means that nothing more could be found out. */
    static Failure of(String source, MediaOptions options) {
        Uri uri = Uri.parse(source);
        if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme()))
            return Failure.NETWORK;
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(source).openConnection();
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(TIMEOUT);
            header(connection, "User-Agent", options.userAgent());
            header(connection, "Referer", options.referer());
            if (uri.getUserInfo() != null)
                header(connection, "Authorization", basic(uri.getUserInfo()));
            return Failure.fromStatus(connection.getResponseCode());
        } catch (IOException | RuntimeException unreachable) {
            return Failure.NETWORK;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static void header(HttpURLConnection connection, String name, String value) {
        if (!value.isEmpty()) connection.setRequestProperty(name, value);
    }

    private static String basic(String login) {
        byte[] bytes = login.getBytes(StandardCharsets.UTF_8);
        return "Basic " + Base64.encodeToString(bytes, Base64.NO_WRAP);
    }
}
