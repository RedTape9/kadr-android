package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import dev.kadr.iptv.*;

import java.io.Closeable;
import java.util.*;

/**
 * Writes one update of a source beside the visible catalog. Only {@link #commit} makes it visible;
 * closing without it leaves everything as it was. Rows are collected and written in blocks, so
 * other writers never wait for more than one block, however slowly the source delivers.
 */
final class IptvImport implements CatalogSink, Closeable {
    static final int BLOCK = 500;

    private final SQLiteDatabase db;
    private final long source;
    private final long generation;
    private final Map<String, Long> groups = new HashMap<>();
    private final Set<String> guides = new LinkedHashSet<>();
    private final Map<IptvKind, SQLiteStatement> inserts = new EnumMap<>(IptvKind.class);
    private final SQLiteStatement stream;
    private final SQLiteStatement member;
    private final SQLiteStatement episode;
    private final NameRules rules;
    private final Map<IptvKind, Integer> counts = new EnumMap<>(IptvKind.class);
    private final List<Runnable> pending = new ArrayList<>(BLOCK);
    private boolean committed;

    IptvImport(SQLiteDatabase db, long source, NameRules rules) {
        this.db = db;
        this.source = source;
        this.rules = rules;
        clean(db, source);
        generation = generation(db, source) + 1;
        String entry = "source, generation, key, title, clean, name, search, position, sort";
        prepare(IptvKind.GROUP, entry + ", kind");
        prepare(
                IptvKind.CHANNEL,
                entry
                        + ", grp, logo, number, own_number, radio, same, guide_key, guide_name, shift,"
                        + " catchup, catchup_source, catchup_days");
        prepare(
                IptvKind.MOVIE,
                entry
                        + ", grp, logo, year, rating, plot, duration, address, label, extras, added");
        prepare(IptvKind.SERIES, entry + ", grp, logo, year, rating, plot, added");
        stream =
                db.compileStatement(
                        "INSERT INTO iptv_streams (channel, position, address, label, extras)"
                                + " SELECT ?1, (SELECT COUNT(*) FROM iptv_streams WHERE channel ="
                                + " ?1), ?2, ?3, ?4");
        member =
                db.compileStatement("INSERT OR IGNORE INTO iptv_members (grp, entry) VALUES (?, ?)");
        episode = db.compileStatement(IptvCatalog.INSERT_EPISODE);
    }

    private void prepare(IptvKind kind, String columns) {
        String values = columns.replaceAll("[a-z_]+", "?");
        inserts.put(
                kind,
                db.compileStatement(
                        "INSERT OR IGNORE INTO "
                                + kind.table
                                + " ("
                                + columns
                                + ") VALUES ("
                                + values
                                + ")"));
        counts.put(kind, 0);
    }

    static long generation(SQLiteDatabase db, long source) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT generation FROM iptv_sources WHERE id = ?",
                        new String[] {"" + source})) {
            if (!c.moveToFirst()) throw new IllegalStateException("Source was removed");
            return c.getLong(0);
        }
    }

    /** Removes what a previous generation or an interrupted import has left behind. */
    static void clean(SQLiteDatabase db, long source) {
        for (IptvKind kind : IptvKind.values()) // groups last, the others refer to them
            Transactions.drain(
                    db,
                    "DELETE FROM "
                            + kind.table
                            + " WHERE id IN (SELECT id FROM "
                            + kind.table
                            + " WHERE source = ?1 AND generation <> (SELECT generation FROM"
                            + " iptv_sources WHERE id = ?1) LIMIT "
                            + BLOCK
                            + ")",
                    source);
    }

    int count(IptvKind kind) {
        return counts.get(kind);
    }

    boolean empty() {
        flush();
        return count(IptvKind.CHANNEL) + count(IptvKind.MOVIE) + count(IptvKind.SERIES) == 0;
    }

    public void group(Group group) {
        add(() -> write(group));
    }

    private void write(Group group) {
        String key = key(group.kind(), group.key());
        if (groups.containsKey(key)) return;
        SQLiteStatement insert = entry(IptvKind.GROUP, key, group.title());
        insert.bindString(10, group.kind().name());
        groups.put(key, insert(IptvKind.GROUP, insert));
    }

    private static String key(Group.Kind kind, String key) {
        return kind.name().toLowerCase(Locale.ROOT) + ":" + key;
    }

    public void channel(Channel channel) {
        add(() -> write(channel));
    }

    private void write(Channel channel) {
        SQLiteStatement insert = entry(IptvKind.CHANNEL, channel.key(), channel.name());
        member(insert, Group.Kind.CHANNEL, channel.groups(), channel.logo());
        insert.bindLong(12, channel.number());
        insert.bindLong(13, channel.number());
        insert.bindLong(14, channel.radio() ? 1 : 0);
        insert.bindString(15, Names.same(channel.name()));
        insert.bindString(16, Names.id(channel.guideId()));
        insert.bindString(17, Names.match(channel.guideName()));
        insert.bindLong(18, channel.shiftMinutes());
        Catchup catchup = channel.catchup();
        if (catchup != null) {
            insert.bindString(19, catchup.mode());
            insert.bindString(20, catchup.source());
        }
        insert.bindLong(21, catchup == null ? 0 : catchup.days());
        long id = insert(IptvKind.CHANNEL, insert);
        if (id < 0) id = existing(IptvKind.CHANNEL, channel.key());
        else others(id, Group.Kind.CHANNEL, channel.groups());
        for (Stream variant : channel.streams()) {
            stream.bindLong(1, id);
            bind(stream, 2, variant);
            stream.executeInsert();
        }
    }

    public void movie(Movie movie) {
        add(() -> write(movie));
    }

    private void write(Movie movie) {
        SQLiteStatement insert = entry(IptvKind.MOVIE, movie.key(), movie.name());
        member(insert, Group.Kind.MOVIE, movie.groups(), movie.logo());
        insert.bindLong(12, movie.year());
        insert.bindString(13, movie.rating());
        insert.bindString(14, movie.plot());
        insert.bindLong(15, movie.duration());
        bind(insert, 16, movie.stream());
        insert.bindLong(19, movie.added());
        long id = insert(IptvKind.MOVIE, insert);
        if (id >= 0) others(id, Group.Kind.MOVIE, movie.groups());
    }

    public void series(Series series) {
        add(() -> write(series));
    }

    private void write(Series series) {
        SQLiteStatement insert = entry(IptvKind.SERIES, series.key(), series.name());
        member(insert, Group.Kind.SERIES, series.groups(), series.logo());
        insert.bindLong(12, series.year());
        insert.bindString(13, series.rating());
        insert.bindString(14, series.plot());
        insert.bindLong(15, series.added());
        long id = insert(IptvKind.SERIES, insert);
        if (id >= 0) others(id, Group.Kind.SERIES, series.groups());
    }

    public void episode(String series, Episode entry) {
        add(
                () ->
                        IptvCatalog.bind(episode, existing(IptvKind.SERIES, series), entry)
                                .executeInsert());
    }

    public void guide(String address) {
        guides.add(address);
    }

    private SQLiteStatement entry(IptvKind kind, String key, String name) {
        SQLiteStatement insert = inserts.get(kind);
        insert.clearBindings();
        int position = counts.get(kind);
        insert.bindLong(1, source);
        insert.bindLong(2, generation);
        insert.bindString(3, key);
        String clean = kind == IptvKind.GROUP ? name : rules.apply(name);
        insert.bindString(4, name);
        insert.bindString(5, clean);
        insert.bindString(6, clean);
        insert.bindString(7, Names.search(clean));
        insert.bindLong(8, position);
        insert.bindDouble(9, position);
        return insert;
    }

    private void member(
            SQLiteStatement insert, Group.Kind kind, List<String> keys, String logo) {
        Long id = keys.isEmpty() ? null : groups.get(key(kind, keys.get(0)));
        if (id != null) insert.bindLong(10, id);
        insert.bindString(11, logo);
    }

    private void others(long entry, Group.Kind kind, List<String> keys) {
        for (int i = 1; i < keys.size(); i++) {
            Long group = groups.get(key(kind, keys.get(i)));
            if (group == null) continue;
            member.bindLong(1, group);
            member.bindLong(2, entry);
            member.executeInsert();
        }
    }

    static void bind(SQLiteStatement statement, int from, Stream stream) {
        statement.bindString(from, stream.address());
        statement.bindString(from + 1, stream.label());
        statement.bindString(from + 2, stream.extras());
    }

    private long insert(IptvKind kind, SQLiteStatement insert) {
        long id = insert.executeInsert();
        if (id >= 0) counts.merge(kind, 1, Integer::sum);
        return id;
    }

    private long existing(IptvKind kind, String key) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT id FROM "
                                + kind.table
                                + " WHERE source = ? AND generation = ? AND key = ?",
                        new String[] {"" + source, "" + generation, key})) {
            if (!c.moveToFirst()) throw new IllegalStateException("Entry without parent");
            return c.getLong(0);
        }
    }

    private void add(Runnable write) {
        pending.add(write);
        if (pending.size() >= BLOCK) flush();
    }

    private void flush() {
        Transactions.run(db, () -> pending.forEach(Runnable::run));
        pending.clear();
    }

    /** Replaces the visible catalog. */
    void commit(int skipped, long now, boolean merge) {
        flush();
        Map<String, String> renamed = new IptvRenames(db, source, generation).find();
        Transactions.run(
                db,
                () -> {
                    renamed.forEach(
                            (from, to) -> {
                                    Profiles.rename(db, source, from, to);
                                    db.execSQL(
                                            "UPDATE OR IGNORE iptv_custom SET key = ? WHERE source"
                                                    + " = ? AND kind = 'CHANNEL' AND key = ?",
                                            new Object[] {to, source, from});
                            });
                    for (IptvKind kind : IptvKind.values())
                        IptvCustom.apply(db, kind, source, generation);
                    IptvMerge.apply(db, source, generation, merge);
                    ProfileLocks.apply(db, source, generation);
                    IptvGuides.sync(db, source, guides);
                    db.execSQL(
                            "UPDATE iptv_sources SET generation = ?, updated = ?, skipped = ?"
                                    + " WHERE id = ?",
                            new Object[] {generation, now, skipped, source});
                });
        committed = true;
    }

    /** Also removes the generation that is no longer needed, whichever that is. */
    public void close() {
        inserts.values().forEach(SQLiteStatement::close);
        stream.close();
        member.close();
        episode.close();
        clean(db, source);
    }

    boolean committed() {
        return committed;
    }
}
