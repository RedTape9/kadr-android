package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

/**
 * Tables for the guide, reminders and the provider's films, version 6 of the {@link Database}.
 * Entries are remembered by their stable key, which contains neither address nor login.
 */
final class TvSchema {
    private TvSchema() {}

    static void create(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE programmes ADD COLUMN rating TEXT NOT NULL DEFAULT ''");
        // When the provider has added it, in milliseconds since 1970.
        for (String table : new String[] {"iptv_movies", "iptv_series"})
            db.execSQL("ALTER TABLE " + table + " ADD COLUMN added INTEGER NOT NULL DEFAULT 0");
        // The part is the key of an episode or the start of a programme, otherwise empty.
        db.execSQL(
                "CREATE TABLE iptv_progress ("
                        + ENTRY
                        + ", part TEXT NOT NULL, position INTEGER NOT NULL,"
                        + " duration INTEGER NOT NULL, finished INTEGER NOT NULL,"
                        + " updated INTEGER NOT NULL, PRIMARY KEY (source, kind, key, part))"
                        + " WITHOUT ROWID");
        db.execSQL(
                "CREATE TABLE iptv_watchlist ("
                        + ENTRY
                        + ", added INTEGER NOT NULL, PRIMARY KEY (source, kind, key))"
                        + " WITHOUT ROWID");
        db.execSQL(
                "CREATE TABLE iptv_details ("
                        + ENTRY
                        + ", content TEXT NOT NULL, loaded INTEGER NOT NULL,"
                        + " PRIMARY KEY (source, kind, key)) WITHOUT ROWID");
        schedule(db);
    }

    private static final String ENTRY =
            "source INTEGER NOT NULL REFERENCES iptv_sources(id) ON DELETE CASCADE,"
                    + " kind TEXT NOT NULL, key TEXT NOT NULL";

    private static void schedule(SQLiteDatabase db) {
        // What has to happen at a certain time, whatever kind it is; see Schedule.
        db.execSQL(
                "CREATE TABLE appointments (id INTEGER PRIMARY KEY, purpose TEXT NOT NULL,"
                        + " source INTEGER NOT NULL REFERENCES iptv_sources(id) ON DELETE CASCADE,"
                        + " key TEXT NOT NULL, channel TEXT NOT NULL, title TEXT NOT NULL,"
                        + " start INTEGER NOT NULL, stop INTEGER NOT NULL, due INTEGER NOT NULL,"
                        + " options TEXT NOT NULL DEFAULT '', done INTEGER NOT NULL DEFAULT 0,"
                        + " UNIQUE (purpose, source, key, start))");
        db.execSQL("CREATE INDEX appointments_due ON appointments (done, due)");
        db.execSQL(
                "CREATE TABLE keywords (id INTEGER PRIMARY KEY, text TEXT NOT NULL,"
                        + " search TEXT NOT NULL UNIQUE)");
        // Broadcasts the user has already been told about.
        db.execSQL(
                "CREATE TABLE keyword_hits (keyword INTEGER NOT NULL REFERENCES keywords(id)"
                        + " ON DELETE CASCADE, source INTEGER NOT NULL, key TEXT NOT NULL,"
                        + " start INTEGER NOT NULL, PRIMARY KEY (keyword, source, key, start))"
                        + " WITHOUT ROWID");
    }
}
