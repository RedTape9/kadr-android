package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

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
        change(entry, "favorite", favorite ? 1 : 0);
    }

    void hide(IptvEntry entry, boolean hidden) {
        change(entry, "hidden", hidden ? 1 : 0);
    }

    /**
     * @param name null or blank to return to the provider's name
     */
    void rename(IptvEntry entry, String name) {
        String own = name == null || name.isBlank() ? null : name.trim();
        String title =
                own != null ? own : text("SELECT title FROM " + entry.kind().table, entry.id());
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

    void resetOrder(IptvEntry entry) {
        change(entry, "sort", null);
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
                        + ") = (SELECT u.favorite, u.hidden, coalesce(u.name, "
                        + entry
                        + "title), coalesce(u.search, "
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
