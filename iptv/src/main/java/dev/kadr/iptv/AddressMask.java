package dev.kadr.iptv;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * Keeps user name and password out of stored addresses. Providers repeat them in the address of
 * every channel, while they should only be kept encrypted.
 */
final class AddressMask {
    static final String PATH = "/{username}/{password}/";
    private static final String USER = "username={username}";
    private static final String PASSWORD = "password={password}";
    private final String user;
    private final String password;

    /**
     * @param user empty to leave addresses as they are
     */
    AddressMask(String user, String password) {
        this.user = encode(user);
        this.password = encode(password);
    }

    static AddressMask of(String address) {
        return XtreamAccess.parse(address)
                .map(access -> new AddressMask(access.user(), access.password()))
                .orElseGet(() -> new AddressMask("", ""));
    }

    static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    String hide(String address) {
        if (user.isEmpty() || password.isEmpty()) return address;
        String result = address.replace("/" + user + "/" + password + "/", PATH);
        if (result.contains("username=" + user) && result.contains("password=" + password))
            result = replace(replace(result, "username=" + user, USER), "password=" + password, PASSWORD);
        return result;
    }

    /** Only whole values: a user named "a" must not match in "abc". */
    private static String replace(String address, String value, String by) {
        int at = address.indexOf(value);
        int end = at + value.length();
        boolean whole = at >= 0 && (end == address.length() || address.charAt(end) == '&');
        return whole ? address.substring(0, at) + by + address.substring(end) : address;
    }

    String reveal(String address) {
        if (user.isEmpty()) return address;
        return address.replace(PATH, "/" + user + "/" + password + "/")
                .replace(USER, "username=" + user)
                .replace(PASSWORD, "password=" + password);
    }
}
