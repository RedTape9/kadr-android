package dev.kadr;

enum IptvType {
    /** A list on a server. */
    M3U_ADDRESS,
    /** A list in a file the user has picked; its permission has to be persisted. */
    M3U_FILE,
    /** A pasted or shared list. It is imported once and cannot be updated. */
    M3U_TEXT,
    /** An account with server, user name and password. */
    XTREAM,
    /** A Stalker or Ministra portal; the MAC address is kept as the user name. */
    PORTAL,
    /** Devices in the home network. */
    ENIGMA2,
    TVHEADEND,
    HDHOMERUN,
    FRITZBOX;

    /** Whether the access consists of a server and perhaps a login, not of a list. */
    boolean server() {
        return compareTo(XTREAM) >= 0;
    }

    /** Whether a user name and password belong to it. */
    boolean login() {
        return this == XTREAM || this == ENIGMA2 || this == TVHEADEND;
    }

    boolean updatable() {
        return this != M3U_TEXT;
    }
}
