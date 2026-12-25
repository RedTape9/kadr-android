package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.List;

/**
 * Channels that are watched together.
 *
 * @param large whether the first picture is larger than the others
 * @param channels those that still exist, in order
 */
record MultiSet(long id, String name, boolean large, List<IptvEntry> channels) {
    /** Tables, version 9 of the {@link Database}. */
    static void create(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE multi_sets (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE,"
                        + " large INTEGER NOT NULL)");
        db.execSQL(
                "CREATE TABLE multi_items (multi INTEGER NOT NULL REFERENCES multi_sets(id)"
                        + " ON DELETE CASCADE, position INTEGER NOT NULL, source INTEGER NOT NULL"
                        + " REFERENCES iptv_sources(id) ON DELETE CASCADE, key TEXT NOT NULL,"
                        + " PRIMARY KEY (multi, position)) WITHOUT ROWID");
    }

    /** Stores them. Every method blocks. */
    static final class Store {
        private final SQLiteDatabase db;
        private final IptvCatalog catalog;

        /**
         * @param catalog leaves out what is locked
         */
        Store(SQLiteDatabase db, IptvCatalog catalog) {
            this.db = db;
            this.catalog = catalog;
        }

        List<MultiSet> list() {
            List<MultiSet> result = new ArrayList<>();
            try (Cursor c = db.rawQuery("SELECT id, name, large FROM multi_sets ORDER BY name", null)) {
                while (c.moveToNext())
                    result.add(
                            new MultiSet(
                                    c.getLong(0),
                                    c.getString(1),
                                    c.getInt(2) != 0,
                                    channels(c.getLong(0))));
            }
            return result;
        }

        private List<IptvEntry> channels(long set) {
            List<IptvEntry> result = new ArrayList<>();
            try (Cursor c =
                    db.rawQuery(
                            "SELECT source, key FROM multi_items WHERE multi = ? ORDER BY position",
                            new String[] {"" + set})) {
                while (c.moveToNext()) {
                    IptvEntry found =
                            catalog.find(IptvKind.CHANNEL, c.getLong(0), c.getString(1));
                    if (found != null) result.add(found);
                }
            }
            return result;
        }

        /** Replaces one of the same name. */
        void save(String name, boolean large, List<IptvEntry> channels) {
            Transactions.run(
                    db,
                    () -> {
                        db.execSQL("DELETE FROM multi_sets WHERE name = ?", new Object[] {name});
                        db.execSQL(
                                "INSERT INTO multi_sets (name, large) VALUES (?, ?)",
                                new Object[] {name, large ? 1 : 0});
                        for (int i = 0; i < channels.size(); i++)
                            db.execSQL(
                                    "INSERT INTO multi_items (multi, position, source, key)"
                                            + " SELECT id, ?, ?, ? FROM multi_sets WHERE name = ?",
                                    new Object[] {
                                        i, channels.get(i).source(), channels.get(i).key(), name
                                    });
                    });
        }

        void delete(long set) {
            db.execSQL("DELETE FROM multi_sets WHERE id = ?", new Object[] {set});
        }
    }
}
