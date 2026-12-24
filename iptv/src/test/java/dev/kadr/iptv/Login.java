package dev.kadr.iptv;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.URLEncoder;

/** Query strings with made-up access data. */
final class Login {
    private Login() {}

    static String query(String user, String password) {
        return encoded(encode(user), encode(password));
    }

    static String encoded(String user, String password) {
        return String.join("&", "username=" + user, "password=" + password);
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, UTF_8).replace("+", "%20");
    }
}
