package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

/**
 * Tables for profiles, version 9 of the {@link Database}. Everything from before belongs to the
 * first profile, whose empty name is shown as a translated one.
 */
final class ProfileSchema {
    private static final String ENTRY =
            "profile INTEGER NOT NULL REFERENCES iptv_profiles(id) ON DELETE CASCADE,"
                    + " source INTEGER NOT NULL REFERENCES iptv_sources(id) ON DELETE CASCADE,"
                    + " kind TEXT NOT NULL, key TEXT NOT NULL";

    private ProfileSchema() {}

    static void create(SQLiteDatabase db) {
        // Rows of the catalog are marked for the active profile, see ProfileLocks.
        db.execSQL(
                "CREATE TABLE iptv_profiles (id INTEGER PRIMARY KEY, name TEXT NOT NULL,"
                        + " active INTEGER NOT NULL DEFAULT 0, age INTEGER NOT NULL DEFAULT 0,"
                        + " words TEXT NOT NULL DEFAULT '', listed INTEGER NOT NULL DEFAULT 0,"
                        + " settings INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("INSERT INTO iptv_profiles (id, name, active) VALUES (1, '', 1)");
        for (String table :
                new String[] {"iptv_groups", "iptv_channels", "iptv_movies", "iptv_series"})
            db.execSQL("ALTER TABLE " + table + " ADD COLUMN locked INTEGER NOT NULL DEFAULT 0");
        db.execSQL(
                "CREATE TABLE iptv_locks ("
                        + ENTRY
                        + ", locked INTEGER NOT NULL, PRIMARY KEY (profile, source, kind, key))"
                        + " WITHOUT ROWID");
        // Favourites of all profiles; iptv_custom has a copy of those of the active one.
        db.execSQL(
                "CREATE TABLE iptv_favorites ("
                        + ENTRY
                        + ", PRIMARY KEY (profile, source, kind, key)) WITHOUT ROWID");
        db.execSQL(
                "INSERT INTO iptv_favorites SELECT 1, source, kind, key FROM iptv_custom WHERE"
                        + " favorite = 1");
        divide(db, "iptv_recent", ", seen INTEGER NOT NULL", "", "seen");
        divide(
                db,
                "iptv_progress",
                ", part TEXT NOT NULL, position INTEGER NOT NULL, duration INTEGER NOT NULL,"
                        + " finished INTEGER NOT NULL, updated INTEGER NOT NULL",
                ", part",
                "part, position, duration, finished, updated");
        divide(db, "iptv_watchlist", ", added INTEGER NOT NULL", "", "added");
    }

    /** SQLite cannot extend a primary key, so the rows move to a new table. */
    private static void divide(
            SQLiteDatabase db, String table, String columns, String key, String names) {
        db.execSQL("ALTER TABLE " + table + " RENAME TO old_" + table);
        db.execSQL(
                "CREATE TABLE "
                        + table
                        + " ("
                        + ENTRY
                        + columns
                        + ", PRIMARY KEY (profile, source, kind, key"
                        + key
                        + ")) WITHOUT ROWID");
        db.execSQL(
                "INSERT INTO "
                        + table
                        + " (profile, source, kind, key, "
                        + names
                        + ") SELECT 1, source, kind, key, "
                        + names
                        + " FROM old_"
                        + table);
        db.execSQL("DROP TABLE old_" + table);
    }
}
