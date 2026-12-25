package dev.kadr;

/** Lists of films and series that result from what the user does. */
enum IptvShelf {
    /** Everything, no list of its own. */
    NONE("", ""),
    /** Begun but not finished; a series also between two episodes. */
    CONTINUE(
            " JOIN (SELECT source AS s, key AS k, MAX(updated) AS moment, SUM(finished) AS ends,"
                    + " MAX(position) AS place FROM iptv_progress WHERE profile = "
                    + Profiles.ACTIVE
                    + " AND kind = ? GROUP BY source,"
                    + " key) h ON h.s = e.source AND h.k = e.key",
            "h.moment DESC"),
    WATCHLIST(
            " JOIN iptv_watchlist h ON h.profile = "
                    + Profiles.ACTIVE
                    + " AND h.kind = ? AND h.source = e.source AND h.key = e.key",
            "h.added DESC");

    /** Expects the kind as its argument. */
    final String join;

    final String order;

    IptvShelf(String join, String order) {
        this.join = join;
        this.order = order;
    }

    /** Leaves out what has been watched to its end. */
    String condition(IptvKind kind) {
        if (this != CONTINUE) return "";
        return kind == IptvKind.SERIES
                ? " AND (h.place > 0 OR h.ends < (SELECT COUNT(*) FROM iptv_episodes x WHERE"
                        + " x.series = e.id) OR NOT EXISTS (SELECT 1 FROM iptv_episodes x WHERE"
                        + " x.series = e.id))"
                : " AND h.place > 0";
    }
}
