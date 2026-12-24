package dev.kadr.iptv;

import java.io.UnsupportedEncodingException;
import java.net.*;
import java.util.*;

/**
 * Server, user name and password of an Xtream account.
 *
 * @param server such as http://host:8080, without a slash at the end
 */
public record XtreamAccess(String server, String user, String password) {
    /** Never reveals the password in logs. */
    @Override
    public String toString() {
        return "XtreamAccess";
    }

    /**
     * Recognizes addresses such as http://host/get.php?username=…&amp;password=…, for which the
     * account offers more than the list: categories, films with details and the programme guide.
     */
    public static Optional<XtreamAccess> parse(String address) {
        try {
            URL url = new URL(address.trim());
            String path = url.getPath();
            String file = path.substring(path.lastIndexOf('/') + 1);
            if (!Set.of("get.php", "player_api.php", "xmltv.php").contains(file))
                return Optional.empty();
            Map<String, String> query = query(url.getQuery());
            String user = query.getOrDefault("username", "");
            String password = query.getOrDefault("password", "");
            if (user.isEmpty() || password.isEmpty()) return Optional.empty();
            String root = address.trim().substring(0, address.trim().indexOf(path));
            String folder = path.substring(0, path.lastIndexOf('/'));
            return Optional.of(new XtreamAccess(server(root + folder), user, password));
        } catch (MalformedURLException | IptvException | IllegalArgumentException other) {
            return Optional.empty();
        }
    }

    /** Completes what was typed, such as "host:8080/". */
    public static String server(String typed) throws IptvException {
        String result = typed.trim();
        if (!result.contains("://")) result = "http://" + result;
        while (result.endsWith("/")) result = result.substring(0, result.length() - 1);
        try {
            URL url = new URL(result);
            if (Set.of("http", "https").contains(url.getProtocol())
                    && !url.getHost().isEmpty()
                    && url.getQuery() == null) return result;
        } catch (MalformedURLException invalid) {
            // Its message contains the address.
        }
        throw new IptvException(IptvException.Reason.INVALID_ADDRESS);
    }

    private static Map<String, String> query(String query) {
        Map<String, String> result = new HashMap<>();
        if (query == null) return result;
        for (String pair : query.split("&")) {
            int at = pair.indexOf('=');
            if (at < 1) continue;
            try {
                result.put(pair.substring(0, at), URLDecoder.decode(pair.substring(at + 1), "UTF-8"));
            } catch (UnsupportedEncodingException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        return result;
    }
}
