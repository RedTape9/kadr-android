package dev.kadr;

/** Everything the user can rename, hide, sort and mark as favourite. */
enum IptvKind {
    CHANNEL("iptv_channels"),
    MOVIE("iptv_movies"),
    SERIES("iptv_series"),
    GROUP("iptv_groups");

    final String table;

    IptvKind(String table) {
        this.table = table;
    }
}
