package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/**
 * How far films, episodes and past programmes have been watched. Survives updates of the source.
 * Every method blocks.
 */
final class IptvProgress {
    /**
     * @param part key of the episode or start of the programme, otherwise empty
     * @param position where to continue in milliseconds, or 0
     * @param finished whether it has been watched to its end
     */
    record State(String part, long position, long duration, boolean finished, long updated) {
        static final State NONE = new State("", 0, 0, false, 0);

        /** From 0 to 100. */
        int share() {
            return duration <= 0 ? 0 : (int) Math.min(100, 100 * position / duration);
        }
    }

    /** Hardly anybody watches the credits. */
    private static final double END = .95;

    private static final long SHORTEST = 10_000;
    private static final int KEPT = 2000;
    private final SQLiteDatabase db;

    IptvProgress(SQLiteDatabase db) {
        this.db = db;
    }

    /** By part; empty if nothing has been watched. */
    Map<String, State> of(IptvEntry entry) {
        Map<String, State> result = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT part, position, duration, finished, updated FROM iptv_progress"
                                + " WHERE profile = "
                                + Profiles.ACTIVE
                                + " AND source = ? AND kind = ? AND key = ?",
                        name(entry))) {
            while (c.moveToNext())
                result.put(
                        c.getString(0),
                        new State(
                                c.getString(0),
                                c.getLong(1),
                                c.getLong(2),
                                c.getInt(3) != 0,
                                c.getLong(4)));
        }
        return result;
    }

    State of(IptvEntry entry, String part) {
        return of(entry).getOrDefault(part, State.NONE);
    }

    private static String[] name(IptvEntry entry) {
        return new String[] {"" + entry.source(), entry.kind().name(), entry.key()};
    }

    /** Once finished, it stays so until the user says otherwise. */
    void save(IptvEntry entry, String part, long position, long duration, long now) {
        boolean end = duration > 0 && position >= duration * END;
        if (!end && position < SHORTEST) return;
        boolean finished = end || of(entry, part).finished();
        write(entry, new State(part, end ? 0 : position, duration, finished, now));
    }

    void finish(IptvEntry entry, String part, boolean finished, long now) {
        if (!finished)
            db.execSQL(
                    "DELETE FROM iptv_progress WHERE profile = "
                            + Profiles.ACTIVE
                            + " AND source = ? AND kind = ? AND key = ? AND"
                            + " part = ?",
                    new Object[] {entry.source(), entry.kind().name(), entry.key(), part});
        else write(entry, new State(part, 0, of(entry, part).duration(), true, now));
    }

    private void write(IptvEntry entry, State state) {
        Transactions.run(
                db,
                () -> {
                    db.execSQL(
                            "INSERT OR REPLACE INTO iptv_progress (profile, source, kind, key,"
                                    + " part, position, duration, finished, updated)"
                                    + " VALUES ("
                                    + Profiles.ACTIVE
                                    + ", ?, ?, ?, ?, ?, ?, ?, ?)",
                            new Object[] {
                                entry.source(),
                                entry.kind().name(),
                                entry.key(),
                                state.part(),
                                state.position(),
                                state.duration(),
                                state.finished() ? 1 : 0,
                                state.updated()
                            });
                    // Past programmes are gone after some days, films may be continued any time.
                    db.execSQL(
                            "DELETE FROM iptv_progress WHERE profile = "
                                    + Profiles.ACTIVE
                                    + " AND kind = 'CHANNEL' AND updated < (SELECT"
                                    + " MIN(updated) FROM (SELECT updated FROM iptv_progress WHERE"
                                    + " profile = "
                                    + Profiles.ACTIVE
                                    + " AND kind = 'CHANNEL' ORDER BY updated DESC LIMIT "
                                    + KEPT
                                    + "))");
                });
    }
}
