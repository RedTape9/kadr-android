package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import dev.kadr.iptv.*;

import java.util.*;

/** Reads channels, movies, series and groups. Every method blocks but never waits for writers. */
final class IptvCatalog {
    static final String INSERT_EPISODE =
            "INSERT OR REPLACE INTO iptv_episodes (series, season, number, key, title, plot, logo,"
                    + " duration, address, label, extras) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private final SQLiteDatabase db;

    IptvCatalog(SQLiteDatabase db) {
        this.db = db;
    }

    /** One page in the order of the user, or of the provider where the user has none. */
    List<IptvEntry> page(IptvFilter filter, int offset, int limit) {
        if (filter.source() == 0 && filter.group() == 0 && !filter.favorites())
            return acrossSources(filter, offset, limit);
        List<String> arguments = new ArrayList<>();
        String sql =
                columns(filter.kind())
                        + where(filter, arguments)
                        + " ORDER BY e.sort, e.id LIMIT ? OFFSET ?";
        arguments.add("" + limit);
        arguments.add("" + offset);
        return entries(filter.kind(), sql, arguments);
    }

    /** One source after the other, because only within one an index provides the order. */
    private List<IptvEntry> acrossSources(IptvFilter filter, int offset, int limit) {
        List<IptvEntry> result = new ArrayList<>();
        int skip = offset;
        for (long source : enabled()) {
            IptvFilter part = filter.in(source);
            result.addAll(page(part, skip, limit - result.size()));
            if (result.size() >= limit) break;
            skip = result.isEmpty() ? Math.max(0, skip - count(part)) : 0;
        }
        return result;
    }

    private List<Long> enabled() {
        List<Long> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id FROM iptv_sources WHERE enabled = 1 AND generation >= 0"
                                + " ORDER BY position, id",
                        null)) {
            while (c.moveToNext()) result.add(c.getLong(0));
        }
        return result;
    }

    int count(IptvFilter filter) {
        List<String> arguments = new ArrayList<>();
        String sql =
                "SELECT COUNT(*) FROM " + filter.kind().table + " e" + where(filter, arguments);
        try (Cursor c = db.rawQuery(sql, arguments.toArray(new String[0]))) {
            c.moveToFirst();
            return c.getInt(0);
        }
    }

    /** Looks up a remembered entry, or returns null if the provider no longer offers it. */
    IptvEntry find(IptvKind kind, long source, String key) {
        List<IptvEntry> found =
                entries(
                        kind,
                        columns(kind)
                                + " WHERE e.source = ? AND e.key = ? AND e.generation = (SELECT"
                                + " generation FROM iptv_sources WHERE id = e.source)",
                        List.of("" + source, key));
        return found.isEmpty() ? null : found.get(0);
    }

    private static String columns(IptvKind kind) {
        return "SELECT e.id, e.source, e.key, e.name, e.favorite, e.hidden, "
                + (kind == IptvKind.GROUP ? "0, ''" : "e.grp, e.logo")
                + (kind == IptvKind.CHANNEL ? ", e.number, e.radio, e.catchup_days" : ", 0, 0, 0")
                + " FROM "
                + kind.table
                + " e";
    }

    private static String where(IptvFilter filter, List<String> arguments) {
        StringBuilder sql = new StringBuilder(" WHERE ");
        if (filter.source() != 0) {
            sql.append(
                    "e.source = ? AND e.generation = (SELECT generation FROM iptv_sources"
                            + " WHERE id = ?)");
            arguments.add("" + filter.source());
            arguments.add("" + filter.source());
        } else {
            sql.append(
                    "(e.source, e.generation) IN (SELECT id, generation FROM iptv_sources"
                            + " WHERE enabled = 1)");
        }
        if (filter.group() != 0) {
            sql.append(" AND e.grp = ?");
            arguments.add("" + filter.group());
        }
        if (filter.groupsOf() != null) {
            sql.append(" AND e.kind = ?");
            arguments.add(filter.groupsOf().name());
        }
        if (filter.favorites()) sql.append(" AND e.favorite = 1");
        if (!filter.hidden()) {
            sql.append(" AND e.hidden = 0");
            if (filter.kind() != IptvKind.GROUP && filter.group() == 0)
                sql.append(
                        " AND NOT EXISTS (SELECT 1 FROM iptv_groups g WHERE g.id = e.grp"
                                + " AND g.hidden = 1)");
        }
        for (String word : Names.search(filter.text()).split(" ")) {
            if (word.isEmpty()) continue;
            sql.append(" AND instr(e.search, ?) > 0");
            arguments.add(word);
        }
        return sql.toString();
    }

    private List<IptvEntry> entries(IptvKind kind, String sql, List<String> arguments) {
        List<IptvEntry> result = new ArrayList<>();
        try (Cursor c = db.rawQuery(sql, arguments.toArray(new String[0]))) {
            while (c.moveToNext())
                result.add(
                        new IptvEntry(
                                kind,
                                c.getLong(0),
                                c.getLong(1),
                                c.getString(2),
                                c.getString(3),
                                c.getLong(6),
                                c.getString(7),
                                c.getInt(4) != 0,
                                c.getInt(5) != 0,
                                c.getInt(8),
                                c.getInt(9) != 0,
                                c.getInt(10)));
        }
        return result;
    }

    /** Variants of a channel, or the only stream of a movie. */
    List<Stream> streams(IptvEntry entry) {
        String sql =
                switch (entry.kind()) {
                    case CHANNEL ->
                            "SELECT address, label, extras FROM iptv_streams WHERE channel = ?"
                                    + " ORDER BY position";
                    case MOVIE -> "SELECT address, label, extras FROM iptv_movies WHERE id = ?";
                    default -> throw new IllegalArgumentException("Not playable itself");
                };
        List<Stream> result = new ArrayList<>();
        try (Cursor c = query(sql, entry)) {
            while (c.moveToNext()) result.add(stream(c, 0));
        }
        return result;
    }

    /** How to reach past programmes, or null. */
    Catchup catchup(IptvEntry channel) {
        try (Cursor c =
                query(
                        "SELECT catchup, catchup_source, catchup_days FROM iptv_channels"
                                + " WHERE id = ?",
                        channel)) {
            return c.moveToFirst() && !c.isNull(0)
                    ? new Catchup(c.getString(0), c.getString(1), c.getInt(2))
                    : null;
        }
    }

    /** What is known about a movie or series, or null if it is gone. */
    IptvDetails details(IptvEntry entry) {
        boolean movie = entry.kind() == IptvKind.MOVIE;
        try (Cursor c =
                query(
                        "SELECT year, rating, plot, "
                                + (movie ? "duration" : "0")
                                + " FROM "
                                + entry.kind().table
                                + " WHERE id = ?",
                        entry)) {
            return c.moveToFirst()
                    ? new IptvDetails(
                            c.getInt(0), c.getString(1), c.getString(2), c.getLong(3))
                    : null;
        }
    }

    /** Seasons stored so far; {@link Iptv#seasons} also loads missing ones. */
    List<Season> seasons(IptvEntry series) {
        List<Episode> result = new ArrayList<>();
        try (Cursor c =
                query(
                        "SELECT key, season, number, title, plot, logo, duration, address, label,"
                                + " extras FROM iptv_episodes WHERE series = ?",
                        series)) {
            while (c.moveToNext())
                result.add(
                        new Episode(
                                c.getString(0),
                                c.getInt(1),
                                c.getInt(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                                c.getLong(6),
                                stream(c, 7)));
        }
        return Season.of(result);
    }

    /** Keeps episodes that were loaded separately until the next update of the source. */
    void save(IptvEntry series, List<Episode> episodes) {
        Transactions.run(
                db,
                () -> {
                    try (SQLiteStatement insert = db.compileStatement(INSERT_EPISODE)) {
                        for (Episode episode : episodes)
                            bind(insert, series.id(), episode).executeInsert();
                    }
                });
    }

    static SQLiteStatement bind(SQLiteStatement insert, long series, Episode episode) {
        insert.bindLong(1, series);
        insert.bindLong(2, episode.season());
        insert.bindLong(3, episode.number());
        insert.bindString(4, episode.key());
        insert.bindString(5, episode.title());
        insert.bindString(6, episode.plot());
        insert.bindString(7, episode.logo());
        insert.bindLong(8, episode.duration());
        IptvImport.bind(insert, 9, episode.stream());
        return insert;
    }

    private Cursor query(String sql, IptvEntry entry) {
        return db.rawQuery(sql, new String[] {"" + entry.id()});
    }

    private static Stream stream(Cursor c, int from) {
        return Stream.restore(c.getString(from), c.getString(from + 1), c.getString(from + 2));
    }
}
