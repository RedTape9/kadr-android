package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.sources.SourceAddress;

import java.util.*;

/** Progress that servers have not confirmed yet, one line per video. All methods block. */
final class ProgressOutbox {
    record Waiting(SourceAddress address, ProgressReports.Report report) {}

    private final SQLiteDatabase db;

    ProgressOutbox(SQLiteDatabase db) {
        this.db = db;
    }

    void put(SourceAddress address, ProgressReports.Report report) {
        db.execSQL(
                "INSERT OR REPLACE INTO server_progress (uri, position, duration, finished)"
                        + " VALUES (?, ?, ?, ?)",
                new Object[] {
                    address.toString(),
                    report.position(),
                    report.duration(),
                    report.finished() ? 1 : 0
                });
    }

    List<Waiting> list() {
        List<Waiting> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery("SELECT uri, position, duration, finished FROM server_progress", null)) {
            while (c.moveToNext())
                result.add(
                        new Waiting(
                                SourceAddress.parse(c.getString(0)),
                                new ProgressReports.Report(
                                        c.getLong(1), c.getLong(2), c.getInt(3) != 0)));
        }
        return result;
    }

    boolean contains(SourceAddress address) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT 1 FROM server_progress WHERE uri = ?",
                        new String[] {address.toString()})) {
            return c.moveToFirst();
        }
    }

    /** Keeps the line if something newer has been put there meanwhile. */
    void sent(Waiting waiting) {
        ProgressReports.Report report = waiting.report();
        db.execSQL(
                "DELETE FROM server_progress WHERE uri = ? AND position = ? AND finished = ?",
                new Object[] {
                    waiting.address().toString(), report.position(), report.finished() ? 1 : 0
                });
    }

    void forget(long server) {
        db.execSQL(
                "DELETE FROM server_progress WHERE uri LIKE ?",
                new Object[] {SourceAddress.SCHEME + "://" + server + "/%"});
    }
}
