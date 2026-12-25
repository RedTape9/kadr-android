package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.NameRules;
import dev.kadr.iptv.Names;

import java.util.*;

/**
 * The user's own names, numbers, order, favourites and guide assignments. They outlive updates,
 * and even entries the provider removes for a while.
 */
final class IptvCustom {
    private final SQLiteDatabase db;

    IptvCustom(SQLiteDatabase db) {
        this.db = db;
    }

    void favorite(IptvEntry entry, boolean favorite) {
        Object[] name = {entry.source(), entry.kind().name(), entry.key()};
        Transactions.run(
                db,
                () -> {
                    Profiles.favorite(db, name, favorite);
                    change(entry, "favorite", favorite ? 1 : 0);
                });
    }

    void hide(IptvEntry entry, boolean hidden) {
        change(entry, "hidden", hidden ? 1 : 0);
    }

    /**
     * @param name null or blank to return to the provider's name
     */
    void rename(IptvEntry entry, String name) {
        String own = name == null || name.trim().isEmpty() ? null : name.trim();
        String title =
                own != null ? own : text("SELECT clean FROM " + entry.kind().table, entry.id());
        if (title == null) return;
        Transactions.run(
                db,
                () -> {
                    set(entry, "name", own);
                    set(entry, "search", own == null ? null : Names.search(own));
                    db.execSQL(
                            "UPDATE " + entry.kind().table + " SET search = ? WHERE id = ?",
                            new Object[] {Names.search(title), entry.id()});
                    apply(entry);
                });
    }

    /**
     * @param number null to return to the provider's number
     */
    void renumber(IptvEntry channel, Integer number) {
        change(channel, "number", number);
    }

    /**
     * Rearranges the entries among the places they take now, so entries that are not listed stay
     * where they are.
     */
    void reorder(List<IptvEntry> entries) {
        Transactions.run(
                db,
                () -> {
                    double[] places = new double[entries.size()];
                    for (int i = 0; i < places.length; i++) places[i] = sort(entries.get(i));
                    Arrays.sort(places);
                    for (int i = 0; i < places.length; i++) {
                        if (i > 0) places[i] = Math.max(places[i], Math.nextUp(places[i - 1]));
                        set(entries.get(i), "sort", places[i]);
                        apply(entries.get(i));
                    }
                });
    }

    /** Moves entries in front of another one of the same source, or behind all if it is null. */
    void place(List<IptvEntry> entries, IptvEntry before) {
        IptvEntry first = entries.get(0);
        String table = first.kind().table;
        String active =
                " WHERE source = ? AND generation = (SELECT generation FROM iptv_sources WHERE id ="
                        + " source)";
        double end =
                before != null
                        ? sort(before)
                        : android.database.DatabaseUtils.longForQuery(
                                        db,
                                        "SELECT CAST(coalesce(MAX(sort), 0) AS INTEGER) + 2 FROM "
                                                + table
                                                + active,
                                        new String[] {"" + first.source()});
        double start = end - 1;
        try (Cursor c =
                db.rawQuery(
                        "SELECT MAX(sort) FROM " + table + active + " AND sort < ?",
                        new String[] {"" + first.source(), "" + end})) {
            if (c.moveToFirst() && !c.isNull(0)) start = Math.max(c.getDouble(0), end - 1);
        }
        double step = (end - start) / (entries.size() + 1);
        double from = start;
        Transactions.run(
                db,
                () -> {
                    for (int i = 0; i < entries.size(); i++) {
                        set(entries.get(i), "sort", from + step * (i + 1));
                        apply(entries.get(i));
                    }
                });
    }

    void resetOrder(IptvEntry entry) {
        change(entry, "sort", null);
    }

    /** Applies one change to many entries at once. */
    void all(List<IptvEntry> entries, java.util.function.Consumer<IptvEntry> change) {
        Transactions.run(db, () -> entries.forEach(change));
    }

    void renumber(List<IptvEntry> channels, int first) {
        int[] next = {first};
        all(channels, channel -> renumber(channel, next[0]++));
    }

    /** Replaces a text in the names, regardless of case. Names never become empty. */
    void replace(List<IptvEntry> entries, String text, String by) {
        var pattern =
                java.util.regex.Pattern.compile(
                        java.util.regex.Pattern.quote(text),
                        java.util.regex.Pattern.CASE_INSENSITIVE
                                | java.util.regex.Pattern.UNICODE_CASE);
        String plain = java.util.regex.Matcher.quoteReplacement(by);
        all(
                entries,
                entry -> {
                    String name = pattern.matcher(entry.name()).replaceAll(plain).trim();
                    if (!name.isEmpty() && !name.equals(entry.name())) rename(entry, name);
                });
    }

    /** Makes channels variants of the first one. They can come from different sources. */
    void merge(List<IptvEntry> channels) {
        IptvEntry main = channels.get(0);
        all(
                channels.subList(1, channels.size()),
                channel -> {
                    // What was combined with this one before follows it.
                    db.execSQL(
                            "UPDATE iptv_custom SET main_source = ?, main_key = ? WHERE"
                                    + " main_source = ? AND main_key = ?",
                            new Object[] {main.source(), main.key(), channel.source(), channel.key()});
                    set(channel, "main_source", main.source());
                    set(channel, "main_key", main.key());
                });
        IptvMerge.apply(db);
    }

    /** Undoes {@link #merge} for all variants of a channel. */
    void separate(IptvEntry main) {
        db.execSQL(
                "UPDATE iptv_custom SET main_source = NULL, main_key = NULL WHERE main_source = ?"
                        + " AND main_key = ?",
                new Object[] {main.source(), main.key()});
        IptvMerge.apply(db);
    }

    /**
     * Fixes the channel of the programme guide by hand.
     *
     * @param guide null to return to automatic assignment
     */
    void assignGuide(IptvEntry channel, GuideChannel guide) {
        Transactions.run(
                db,
                () -> {
                    set(channel, "guide", guide == null ? null : guide.guide());
                    set(channel, "guide_key", guide == null ? null : guide.key());
                });
    }

    /**
     * @param minutes to be added to the guide's times instead of what the list says; null to
     *     follow the list again
     */
    void shift(IptvEntry channel, Integer minutes) {
        change(channel, "shift", minutes);
    }

    private double sort(IptvEntry entry) {
        String value = text("SELECT sort FROM " + entry.kind().table, entry.id());
        return value == null ? 0 : Double.parseDouble(value);
    }

    private String text(String select, long id) {
        try (Cursor c = db.rawQuery(select + " WHERE id = ?", new String[] {"" + id})) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    private void change(IptvEntry entry, String column, Object value) {
        Transactions.run(
                db,
                () -> {
                    set(entry, column, value);
                    apply(entry);
                });
    }

    private void set(IptvEntry entry, String column, Object value) {
        Object[] key = {entry.source(), entry.kind().name(), entry.key()};
        db.execSQL("INSERT OR IGNORE INTO iptv_custom (source, kind, key) VALUES (?, ?, ?)", key);
        db.execSQL(
                "UPDATE iptv_custom SET "
                        + column
                        + " = ? WHERE source = ? AND kind = ? AND key = ?",
                new Object[] {value, key[0], key[1], key[2]});
    }

    private void apply(IptvEntry entry) {
        apply(
                db,
                entry.kind(),
                entry.source(),
                IptvImport.generation(db, entry.source()),
                " AND key = ?",
                entry.key());
    }

    /** Applies new rules to the provider's names; the user's own names stay. */
    void clean(NameRules rules) {
        for (IptvKind kind : List.of(IptvKind.CHANNEL, IptvKind.MOVIE, IptvKind.SERIES)) {
            long last = 0;
            while (last >= 0) last = clean(kind, rules, last);
        }
        for (IptvSourceInfo source : IptvSources.list(db))
            Transactions.run(
                    db,
                    () -> {
                        for (IptvKind kind : IptvKind.values())
                            apply(db, kind, source.id(), IptvImport.generation(db, source.id()));
                        IptvMerge.apply(
                                db,
                                source.id(),
                                IptvImport.generation(db, source.id()),
                                source.options().merge());
                        ProfileLocks.apply(
                                db, source.id(), IptvImport.generation(db, source.id()));
                    });
    }

    /**
     * @return id of the last row of this block, or -1 at the end
     */
    private long clean(IptvKind kind, NameRules rules, long after) {
        long[] last = {-1};
        Transactions.run(
                db,
                () -> {
                    try (Cursor c =
                                    db.rawQuery(
                                            "SELECT id, title FROM "
                                                    + kind.table
                                                    + " WHERE id > ? ORDER BY id LIMIT "
                                                    + IptvImport.BLOCK,
                                            new String[] {"" + after});
                            var update =
                                    db.compileStatement(
                                            "UPDATE "
                                                    + kind.table
                                                    + " SET clean = ?1, name = ?1, search = ?2"
                                                    + " WHERE id = ?3")) {
                        while (c.moveToNext()) {
                            String name = rules.apply(c.getString(1));
                            last[0] = c.getLong(0);
                            update.bindString(1, name);
                            update.bindString(2, Names.search(name));
                            update.bindLong(3, last[0]);
                            update.executeUpdateDelete();
                        }
                    }
                });
        return last[0];
    }

    /** Copies everything the user has changed to the rows of a generation. */
    static void apply(SQLiteDatabase db, IptvKind kind, long source, long generation) {
        apply(
                db,
                kind,
                source,
                generation,
                " AND key IN (SELECT key FROM iptv_custom WHERE source = ? AND kind = ?)",
                source,
                kind.name());
    }

    private static void apply(
            SQLiteDatabase db,
            IptvKind kind,
            long source,
            long generation,
            String which,
            Object... keys) {
        String entry = kind.table + ".";
        boolean numbered = kind == IptvKind.CHANNEL;
        List<Object> arguments = new ArrayList<>(List.of(kind.name(), source, generation));
        arguments.addAll(Arrays.asList(keys));
        db.execSQL(
                "UPDATE "
                        + kind.table
                        + " SET (favorite, hidden, name, search, sort"
                        + (numbered ? ", number" : "")
                        + ") = (SELECT u.favorite, CASE "
                        + entry
                        + "hidden WHEN 2 THEN 2 ELSE u.hidden END, coalesce(u.name, "
                        + entry
                        + "clean), coalesce(u.search, "
                        + entry
                        + "search), coalesce(u.sort, "
                        + entry
                        + "position)"
                        + (numbered ? ", coalesce(u.number, " + entry + "own_number)" : "")
                        + " FROM iptv_custom u WHERE u.source = "
                        + entry
                        + "source AND u.kind = ? AND u.key = "
                        + entry
                        + "key) WHERE source = ? AND generation = ?"
                        + which,
                arguments.toArray());
    }
}
