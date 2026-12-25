package dev.kadr;

import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

/** Films and series the user wants to see. Every method blocks. */
final class Watchlist {
    private final SQLiteDatabase db;

    Watchlist(SQLiteDatabase db) {
        this.db = db;
    }

    boolean contains(IptvEntry entry) {
        return DatabaseUtils.longForQuery(
                        db,
                        "SELECT COUNT(*) FROM iptv_watchlist WHERE source = ? AND kind = ? AND"
                                + " key = ?",
                        new String[] {"" + entry.source(), entry.kind().name(), entry.key()})
                > 0;
    }

    void set(IptvEntry entry, boolean wanted, long now) {
        if (wanted)
            db.execSQL(
                    "INSERT OR IGNORE INTO iptv_watchlist (source, kind, key, added)"
                            + " VALUES (?, ?, ?, ?)",
                    new Object[] {entry.source(), entry.kind().name(), entry.key(), now});
        else
            db.execSQL(
                    "DELETE FROM iptv_watchlist WHERE source = ? AND kind = ? AND key = ?",
                    new Object[] {entry.source(), entry.kind().name(), entry.key()});
    }
}
