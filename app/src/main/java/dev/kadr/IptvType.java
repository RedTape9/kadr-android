package dev.kadr;

enum IptvType {
    /** A list on a server. */
    M3U_ADDRESS,
    /** A list in a file the user has picked; its permission has to be persisted. */
    M3U_FILE,
    /** A pasted or shared list. It is imported once and cannot be updated. */
    M3U_TEXT,
    /** An account with server, user name and password. */
    XTREAM;

    boolean updatable() {
        return this != M3U_TEXT;
    }
}
