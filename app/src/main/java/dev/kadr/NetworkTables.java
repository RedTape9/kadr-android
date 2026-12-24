package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

/** Schema of the network features. */
final class NetworkTables {
    private NetworkTables() {}

    static void create(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE servers (id INTEGER PRIMARY KEY, kind TEXT NOT NULL,"
                        + " name TEXT NOT NULL, address TEXT NOT NULL)");
        db.execSQL(
                "CREATE TABLE server_progress (uri TEXT PRIMARY KEY, position INTEGER NOT NULL,"
                        + " duration INTEGER NOT NULL, finished INTEGER NOT NULL) WITHOUT ROWID");
    }
}
