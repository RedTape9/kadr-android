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

    private final boolean concealing;

    /** Sees everything. */
    IptvCatalog(SQLiteDatabase db) {
        this(db, false);
    }

    /**
     * @param concealing whether to leave out what is locked, unless a filter asks for it
     */
    IptvCatalog(SQLiteDatabase db, boolean concealing) {
        this.db = db;
        this.concealing = concealing;
    }

    /** One page in the order of the user, or of the provider where the user has none. */
    List<IptvEntry> page(IptvFilter filter, int offset, int limit) {
        if (filter.source() == 0
                && filter.group() == 0
                && filter.list() == 0
                && !filter.recent()
                && filter.shelf() == IptvShelf.NONE
                && filter.order() == IptvOrder.PROVIDER
                && !filter.favorites())
            return acrossSources(filter, offset, limit);
        List<String> arguments = new ArrayList<>();
        String sql =
                columns(filter.kind())
                        + where(filter, arguments)
                        + (filter.recent()
                                ? " ORDER BY r.seen DESC"
                                : filter.list() != 0
                                        ? " ORDER BY i.position"
                                        : " ORDER BY "
                                                + (filter.shelf() == IptvShelf.NONE
                                                        ? filter.order().sql
                                                        : filter.shelf().order))
                        + ", e.id LIMIT ? OFFSET ?";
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

    private static final int PLACES = 1000;

    /** The channel with that number in the list, or the one at that place, or null. */
    LiveRequest numbered(IptvFilter filter, int number) {
        List<String> arguments = new ArrayList<>();
        String sql =
                columns(filter.kind())
                        + where(filter, arguments)
                        + " AND e.number = ? ORDER BY e.sort LIMIT 1";
        arguments.add("" + number);
        List<IptvEntry> found = entries(filter.kind(), sql, arguments);
        if (!found.isEmpty())
            return new LiveRequest(filter, place(filter, found.get(0)), found.get(0));
        // Channels with numbers of their own are not counted.
        found = number > 0 ? page(filter, number - 1, 1) : found;
        return found.isEmpty() || found.get(0).number() > 0
                ? null
                : new LiveRequest(filter, number - 1, found.get(0));
    }

    /** Index of an entry in a list, or 0 if it is not in there. */
    int place(IptvFilter filter, IptvEntry entry) {
        for (int offset = 0; ; offset += PLACES) {
            List<IptvEntry> page = page(filter, offset, PLACES);
            for (int i = 0; i < page.size(); i++)
                if (page.get(i).id() == entry.id()) return offset + i;
            if (page.size() < PLACES) return 0;
        }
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
                                + " generation FROM iptv_sources WHERE id = e.source)"
                                + (concealing ? " AND e.locked = 0" : ""),
                        List.of("" + source, key));
        return found.isEmpty() ? null : found.get(0);
    }

    static String columns(IptvKind kind) {
        return "SELECT e.id, e.source, e.key, e.name, e.favorite, e.hidden, "
                + (kind == IptvKind.GROUP ? "0, ''" : "e.grp, e.logo")
                + (kind == IptvKind.CHANNEL ? ", e.number, e.radio, e.catchup_days" : ", 0, 0, 0")
                + ", e.locked"
                + " FROM "
                + kind.table
                + " e";
    }

    private String where(IptvFilter filter, List<String> arguments) {
        StringBuilder sql = new StringBuilder();
        if (filter.list() != 0) {
            sql.append(
                    " JOIN iptv_list_items i ON i.list = ? AND i.kind = ? AND i.source = e.source"
                            + " AND i.key = e.key");
            arguments.add("" + filter.list());
            arguments.add(filter.kind().name());
        }
        if (filter.recent()) {
            sql.append(
                    " JOIN iptv_recent r ON r.profile = "
                            + Profiles.ACTIVE
                            + " AND r.kind = ? AND r.source = e.source AND r.key = e.key");
            arguments.add(filter.kind().name());
        }
        if (filter.shelf() != IptvShelf.NONE) {
            sql.append(filter.shelf().join);
            arguments.add(filter.kind().name());
        }
        sql.append(" WHERE ");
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
            // Most groups are nobody's second one; those can be read in order from the index.
            boolean shared = shared(filter.group());
            sql.append(
                    shared
                            ? " AND (e.grp = ? OR e.id IN (SELECT entry FROM iptv_members WHERE"
                                    + " grp = ?))"
                            : " AND e.grp = ?");
            arguments.add("" + filter.group());
            if (shared) arguments.add("" + filter.group());
        }
        if (filter.groupsOf() != null) {
            sql.append(" AND e.kind = ?");
            arguments.add(filter.groupsOf().name());
        }
        if (filter.favorites()) sql.append(" AND e.favorite = 1");
        sql.append(filter.shelf().condition(filter.kind()));
        if (concealing && !filter.locked()) sql.append(" AND e.locked = 0");
        boolean explicit =
                filter.list() != 0 || filter.recent() || filter.shelf() != IptvShelf.NONE;
        if (filter.hidden()) sql.append(" AND e.hidden < " + IptvMerge.MERGED);
        else if (!explicit) {
            sql.append(" AND e.hidden = 0");
            if (filter.kind() != IptvKind.GROUP && filter.group() == 0 && anyHiddenGroup())
                sql.append(VISIBLE_GROUP);
        }
        for (String word : Names.search(filter.text()).split(" ")) {
            if (word.isEmpty()) continue;
            sql.append(" AND instr(e.search, ?) > 0");
            arguments.add(word);
        }
        return sql.toString();
    }

    /** Without a visible group; entries without any group are always visible. */
    private static final String VISIBLE_GROUP =
            " AND (e.grp IS NULL OR EXISTS (SELECT 1 FROM iptv_groups g WHERE g.hidden = 0 AND"
                    + " (g.id = e.grp OR g.id IN (SELECT grp FROM iptv_members WHERE entry ="
                    + " e.id))))";

    private boolean anyHiddenGroup() {
        return exists("SELECT 1 FROM iptv_groups WHERE hidden = 1 LIMIT 1");
    }

    private boolean shared(long group) {
        return exists("SELECT 1 FROM iptv_members WHERE grp = " + group + " LIMIT 1");
    }

    private boolean exists(String sql) {
        try (Cursor c = db.rawQuery(sql, null)) {
            return c.moveToFirst();
        }
    }

    List<IptvEntry> entries(IptvKind kind, String sql, List<String> arguments) {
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
                                c.getInt(10),
                                c.getInt(11) != 0));
        }
        return result;
    }

    /** A stream as stored, with the source that can resolve it. */
    record Stored(long source, Stream stream) {}

    /** Variants of a channel, starting with its own, or the only stream of a movie. */
    List<Stored> streams(IptvEntry entry) {
        if (entry.kind() == IptvKind.MOVIE)
            return stored(
                    "SELECT source, address, label, extras FROM iptv_movies WHERE id = ?",
                    "" + entry.id());
        if (entry.kind() != IptvKind.CHANNEL)
            throw new IllegalArgumentException("Not playable itself");
        String id = "" + entry.id();
        List<Stored> result = stored(CHANNEL_STREAMS + "c.id = ? ORDER BY t.position", id);
        result.addAll(
                stored(
                        CHANNEL_STREAMS
                                + "c.hidden = 2 AND EXISTS (SELECT 1 FROM iptv_sources s WHERE s.id"
                                + " = c.source AND s.generation = c.generation AND s.enabled = 1)"
                                + " AND (c.id IN (SELECT o.id FROM iptv_channels m JOIN"
                                + " iptv_channels o ON o.same = m.same AND o.source = m.source AND"
                                + " o.radio = m.radio AND m.same <> '' WHERE m.id = ? AND NOT EXISTS"
                                + " (SELECT 1 FROM iptv_custom u WHERE u.source = o.source AND"
                                + " u.kind = 'CHANNEL' AND u.key = o.key AND u.main_key IS NOT"
                                + " NULL)) OR c.id IN (SELECT o.id FROM iptv_custom u JOIN"
                                + " iptv_channels o ON o.source = u.source AND o.key = u.key WHERE"
                                + " u.main_source = ? AND u.main_key = ? AND u.kind = 'CHANNEL'))"
                                + " ORDER BY c.sort, c.id, t.position",
                        id,
                        "" + entry.source(),
                        entry.key()));
        return result;
    }

    private static final String CHANNEL_STREAMS =
            "SELECT c.source, t.address, t.label, t.extras FROM iptv_streams t JOIN iptv_channels c"
                    + " ON c.id = t.channel WHERE ";

    private List<Stored> stored(String sql, String... arguments) {
        List<Stored> result = new ArrayList<>();
        try (Cursor c = db.rawQuery(sql, arguments)) {
            while (c.moveToNext()) result.add(new Stored(c.getLong(0), stream(c, 1)));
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
