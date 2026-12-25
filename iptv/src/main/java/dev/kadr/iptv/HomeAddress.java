package dev.kadr.iptv;

/** Address of a device in the home network, optionally with a login. */
final class HomeAddress {
    private HomeAddress() {}

    /** Puts the login into the address, which both downloads and players understand. */
    static String login(String server, String user, String password) {
        if (user.isEmpty()) return server;
        int host = server.indexOf("://") + 3;
        return server.substring(0, host)
                + AddressMask.encode(user)
                + ":"
                + AddressMask.encode(password)
                + "@"
                + server.substring(host);
    }

    /** The same host without port and folder. */
    static String host(String server) {
        return server.replaceFirst("^(https?://(?:\\[[^\\]]*\\]|[^/:]+)).*$", "$1");
    }
}
