package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/** The user's own groups and what was watched lately. Entries are kept by their stable key. */
final class IptvLists {
    private static final int RECENT = 50;
    private final SQLiteDatabase db;

    IptvLists(SQLiteDatabase db) {
        this.db = db;
    }

    List<IptvList> list() {
        List<IptvList> result = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT id, name FROM iptv_lists ORDER BY position, id", null)) {
            while (c.moveToNext()) result.add(new IptvList(c.getLong(0), c.getString(1)));
        }
        return result;
    }

    long create(String name) {
        try (var insert =
                db.compileStatement(
                        "INSERT INTO iptv_lists (name, position) SELECT ?,"
                                + " coalesce(MAX(position), 0) + 1 FROM iptv_lists")) {
            insert.bindString(1, name);
            return insert.executeInsert();
        }
    }

    void rename(long list, String name) {
        db.execSQL("UPDATE iptv_lists SET name = ? WHERE id = ?", new Object[] {name, list});
    }

    void delete(long list) {
        db.execSQL("DELETE FROM iptv_lists WHERE id = ?", new Object[] {list});
    }

    /** Appends entries that are not yet in the list. */
    void add(long list, List<IptvEntry> entries) {
        Transactions.run(
                db,
                () -> {
                    for (IptvEntry entry : entries)
                        db.execSQL(
                                "INSERT OR IGNORE INTO iptv_list_items (list, source, kind, key,"
                                        + " position) SELECT ?1, ?2, ?3, ?4,"
                                        + " coalesce(MAX(position), 0) + 1 FROM iptv_list_items"
                                        + " WHERE list = ?1",
                                new Object[] {
                                    list, entry.source(), entry.kind().name(), entry.key()
                                });
                });
    }

    void remove(long list, List<IptvEntry> entries) {
        Transactions.run(
                db,
                () -> {
                    for (IptvEntry entry : entries)
                        db.execSQL(
                                "DELETE FROM iptv_list_items WHERE list = ? AND source = ? AND"
                                        + " kind = ? AND key = ?",
                                new Object[] {
                                    list, entry.source(), entry.kind().name(), entry.key()
                                });
                });
    }

    /** Rearranges the entries among the places they take now. */
    void reorder(long list, List<IptvEntry> entries) {
        Transactions.run(
                db,
                () -> {
                    double[] places = new double[entries.size()];
                    for (int i = 0; i < places.length; i++) places[i] = position(list, entries.get(i));
                    Arrays.sort(places);
                    for (int i = 0; i < places.length; i++) move(list, entries.get(i), places[i]);
                });
    }

    /** Moves entries in front of another one, or to the end if it is null. */
    void place(long list, List<IptvEntry> entries, IptvEntry before) {
        double end = before == null ? Double.MAX_VALUE : position(list, before);
        double start = 0;
        try (Cursor c =
                db.rawQuery(
                        "SELECT MAX(position) FROM iptv_list_items WHERE list = ? AND"
                                + " position < ?",
                        new String[] {"" + list, "" + end})) {
            if (c.moveToFirst() && !c.isNull(0)) start = c.getDouble(0);
        }
        double from = start;
        double step = before == null ? 1 : (end - start) / (entries.size() + 1);
        Transactions.run(
                db,
                () -> {
                    for (int i = 0; i < entries.size(); i++)
                        move(list, entries.get(i), from + step * (i + 1));
                });
    }

    private void move(long list, IptvEntry entry, double position) {
        db.execSQL(
                "UPDATE iptv_list_items SET position = ? WHERE list = ? AND source = ? AND kind = ?"
                        + " AND key = ?",
                new Object[] {position, list, entry.source(), entry.kind().name(), entry.key()});
    }

    private double position(long list, IptvEntry entry) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT position FROM iptv_list_items WHERE list = ? AND source = ? AND"
                                + " kind = ? AND key = ?",
                        new String[] {
                            "" + list, "" + entry.source(), entry.kind().name(), entry.key()
                        })) {
            return c.moveToFirst() ? c.getDouble(0) : 0;
        }
    }

    /** Remembers that the entry has just been watched. */
    void watched(IptvEntry entry, long now) {
        Transactions.run(
                db,
                () -> {
                    db.execSQL(
                            "INSERT OR REPLACE INTO iptv_recent (profile, source, kind, key,"
                                    + " seen) VALUES ("
                                    + Profiles.ACTIVE
                                    + ", ?, ?, ?, ?)",
                            new Object[] {entry.source(), entry.kind().name(), entry.key(), now});
                    db.execSQL(
                            "DELETE FROM iptv_recent WHERE profile = "
                                    + Profiles.ACTIVE
                                    + " AND seen < (SELECT MIN(seen) FROM (SELECT"
                                    + " seen FROM iptv_recent WHERE profile = "
                                    + Profiles.ACTIVE
                                    + " ORDER BY seen DESC LIMIT "
                                    + RECENT
                                    + "))");
                });
    }

    void forgetWatched() {
        db.execSQL("DELETE FROM iptv_recent WHERE profile = " + Profiles.ACTIVE);
    }
}
