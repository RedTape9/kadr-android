package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.sources.SourceException;

import java.util.*;

/** The stored download queue. All methods block. */
final class DownloadQueue {
    private static final String COLUMNS =
            "SELECT id, source, title, state, reason, file, size, done, version FROM downloads";
    private final SQLiteDatabase db;

    DownloadQueue(SQLiteDatabase db) {
        this.db = db;
    }

    /** Asking twice for the same thing starts it again unless it is there already. */
    void add(String source, String title) {
        db.execSQL(
                "INSERT OR IGNORE INTO downloads"
                        + " (source, title, state, reason, file, size, done, version)"
                        + " VALUES (?, ?, 'WAITING', '', '', -1, 0, '')",
                new Object[] {source, title});
        db.execSQL(
                "UPDATE downloads SET state = 'WAITING' WHERE source = ? AND state <> 'DONE'",
                new Object[] {source});
    }

    /**
     * Adds one from a backup unless it is known.
     *
     * @param file of a complete download, or empty
     */
    void restore(String source, String title, String file, long size) {
        db.execSQL(
                "INSERT OR IGNORE INTO downloads"
                        + " (source, title, state, reason, file, size, done, version)"
                        + " VALUES (?, ?, ?, '', ?, ?, ?, '')",
                new Object[] {
                    source, title, file.isEmpty() ? "PAUSED" : "DONE", file, size, Math.max(0, size)
                });
    }

    /** In the order they were added. */
    List<Download> list() {
        return read(COLUMNS + " ORDER BY id");
    }

    /** Null if nothing is left to do. */
    Download next() {
        List<Download> waiting = read(COLUMNS + " WHERE state = 'WAITING' ORDER BY id LIMIT 1");
        return waiting.isEmpty() ? null : waiting.get(0);
    }

    /** Null if it has been removed. */
    Download find(long id) {
        List<Download> found = read(COLUMNS + " WHERE id = ?", String.valueOf(id));
        return found.isEmpty() ? null : found.get(0);
    }

    private List<Download> read(String sql, String... arguments) {
        List<Download> result = new ArrayList<>();
        try (Cursor c = db.rawQuery(sql, arguments)) {
            while (c.moveToNext())
                result.add(
                        new Download(
                                c.getLong(0),
                                c.getString(1),
                                c.getString(2),
                                Download.State.valueOf(c.getString(3)),
                                reason(c.getString(4)),
                                c.getString(5),
                                c.getLong(6),
                                c.getLong(7),
                                c.getString(8)));
        }
        return result;
    }

    private static SourceException.Reason reason(String name) {
        for (SourceException.Reason reason : SourceException.Reason.values())
            if (reason.name().equals(name)) return reason;
        return null;
    }

    /** Leaves alone what is complete. */
    void state(long id, Download.State state) {
        db.execSQL(
                "UPDATE downloads SET state = ?, reason = '' WHERE id = ? AND state <> 'DONE'",
                new Object[] {state.name(), id});
    }

    void fail(long id, SourceException.Reason reason) {
        db.execSQL(
                "UPDATE downloads SET state = 'FAILED', reason = ? WHERE id = ?",
                new Object[] {reason.name(), id});
    }

    void file(long id, String file) {
        db.execSQL("UPDATE downloads SET file = ? WHERE id = ?", new Object[] {file, id});
    }

    void progress(long id, long done, long size, String version) {
        db.execSQL(
                "UPDATE downloads SET done = ?, size = ?, version = ? WHERE id = ?",
                new Object[] {done, size, version, id});
    }

    void complete(long id) {
        db.execSQL("UPDATE downloads SET state = 'DONE', reason = '' WHERE id = ?", new Object[] {id});
    }

    void remove(long id) {
        db.execSQL("DELETE FROM downloads WHERE id = ?", new Object[] {id});
    }
}
