package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

/** Tables for recordings, version 9 of the {@link Database}. */
final class RecordingSchema {
    private RecordingSchema() {}

    static void create(SQLiteDatabase db) {
        // Recordings outlive their source, so it is no foreign key.
        db.execSQL(
                "CREATE TABLE recordings (id INTEGER PRIMARY KEY, source INTEGER NOT NULL,"
                        + " key TEXT NOT NULL, channel TEXT NOT NULL, title TEXT NOT NULL,"
                        + " start INTEGER NOT NULL, stop INTEGER NOT NULL, begun INTEGER NOT NULL,"
                        + " until INTEGER NOT NULL, options TEXT NOT NULL, repeat TEXT NOT NULL,"
                        + " state TEXT NOT NULL, failure TEXT)");
        db.execSQL("CREATE INDEX recordings_repeat ON recordings (repeat)");
        db.execSQL(
                "CREATE TABLE recording_parts (recording INTEGER NOT NULL REFERENCES recordings(id)"
                        + " ON DELETE CASCADE, number INTEGER NOT NULL, uri TEXT NOT NULL,"
                        + " PRIMARY KEY (recording, number)) WITHOUT ROWID");
        // The key is empty if every channel counts.
        db.execSQL(
                "CREATE TABLE recording_rules (id INTEGER PRIMARY KEY, source INTEGER NOT NULL"
                        + " REFERENCES iptv_sources(id) ON DELETE CASCADE, key TEXT NOT NULL,"
                        + " channel TEXT NOT NULL, title TEXT NOT NULL, search TEXT NOT NULL,"
                        + " repeats INTEGER NOT NULL, options TEXT NOT NULL,"
                        + " UNIQUE (source, key, search))");
    }
}
