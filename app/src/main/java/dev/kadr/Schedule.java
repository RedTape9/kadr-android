package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.Programme;

import java.util.*;

/** Stores appointments of every purpose. They survive restarts and updates. Every method blocks. */
final class Schedule {
    private static final long HOUR = 3_600_000;
    private static final String SELECT =
            "SELECT id, purpose, source, key, channel, title, start, stop, due, options"
                    + " FROM appointments WHERE done = 0";
    private final SQLiteDatabase db;

    /** Channels that are not locked for the active profile. */
    static final String OPEN =
            " AND NOT EXISTS (SELECT 1 FROM iptv_channels c JOIN iptv_sources s ON s.id = c.source"
                    + " AND s.generation = c.generation WHERE c.locked = 1 AND c.source ="
                    + " %1$s.source AND c.key = %1$s.key)";

    private final String visible;

    /** Sees everything. */
    Schedule(SQLiteDatabase db) {
        this(db, false);
    }

    /**
     * @param concealing whether {@link #list} leaves out locked channels
     */
    Schedule(SQLiteDatabase db, boolean concealing) {
        this.db = db;
        visible = concealing ? String.format(OPEN, "appointments") : "";
    }

    /** Whether nobody should be told about it now. */
    boolean locked(Appointment appointment) {
        if (visible.isEmpty()) return false;
        int allowed = new Profiles(db).active().age();
        return allowed > 0 && RecordingPlan.read(appointment.options()).age() > allowed
                || ProfileLocks.locked(
                        db,
                        IptvKind.CHANNEL,
                        appointment.source(),
                        appointment.key(),
                        appointment.channel());
    }

    /** Replaces another one of the same purpose for the same programme. */
    void add(Appointment wanted) {
        db.execSQL(
                "INSERT OR REPLACE INTO appointments (purpose, source, key, channel, title, start,"
                        + " stop, due, options) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[] {
                    wanted.purpose().name(),
                    wanted.source(),
                    wanted.key(),
                    wanted.channel(),
                    wanted.title(),
                    wanted.start(),
                    wanted.stop(),
                    wanted.due(),
                    wanted.options()
                });
    }

    void remove(long id) {
        db.execSQL("DELETE FROM appointments WHERE id = ?", new Object[] {id});
    }

    /** What is still to come, the next one first. */
    List<Appointment> list(Appointment.Purpose purpose) {
        List<Appointment> found =
                find(" AND purpose = ?" + visible + " ORDER BY start", purpose.name());
        int allowed = visible.isEmpty() ? 0 : new Profiles(db).active().age();
        if (allowed > 0)
            found.removeIf(each -> RecordingPlan.read(each.options()).age() > allowed);
        return found;
    }

    Appointment find(Appointment.Purpose purpose, Broadcast broadcast) {
        List<Appointment> found =
                find(
                        " AND purpose = ? AND source = ? AND key = ? AND start = ?",
                        purpose.name(),
                        "" + broadcast.channel().source(),
                        broadcast.channel().key(),
                        "" + broadcast.programme().start());
        return found.isEmpty() ? null : found.get(0);
    }

    /** Everything that should have happened by now. */
    List<Appointment> due(long now) {
        return find(" AND due <= ? ORDER BY due", "" + now);
    }

    /** When there is something to do again, or 0. */
    long next() {
        List<Appointment> first = find(" ORDER BY due LIMIT 1");
        return first.isEmpty() ? 0 : first.get(0).due();
    }

    void finish(Appointment appointment) {
        db.execSQL(
                "UPDATE appointments SET done = 1 WHERE id = ?", new Object[] {appointment.id()});
    }

    /** The same appointment needs attention once more. */
    void postpone(Appointment appointment, long due) {
        db.execSQL(
                "UPDATE appointments SET due = ? WHERE id = ?",
                new Object[] {due, appointment.id()});
    }

    void clean(long now) {
        db.execSQL(
                "DELETE FROM appointments WHERE stop < ?", new Object[] {now - 24 * HOUR});
    }

    /** Follows programmes that the guide has moved by up to three hours. */
    void adjust(IptvCatalog catalog, IptvGuides guides, long now) {
        for (Appointment each : find(" AND start > ?", "" + now)) {
            IptvEntry channel = catalog.find(IptvKind.CHANNEL, each.source(), each.key());
            if (channel == null) continue;
            Programme nearest = null;
            for (Programme programme :
                    guides.programmes(channel, each.start() - 3 * HOUR, each.start() + 3 * HOUR))
                if (programme.title().equals(each.title())
                        && (nearest == null
                                || distance(programme, each) < distance(nearest, each)))
                    nearest = programme;
            if (nearest == null) continue;
            long moved = nearest.start() - each.start();
            if (moved != 0 || nearest.stop() != each.stop())
                db.execSQL(
                        "UPDATE OR IGNORE appointments SET start = ?, stop = ?, due = ?"
                                + " WHERE id = ?",
                        new Object[] {
                            nearest.start(), nearest.stop(), each.due() + moved, each.id()
                        });
        }
    }

    private static long distance(Programme programme, Appointment appointment) {
        return Math.abs(programme.start() - appointment.start());
    }

    private List<Appointment> find(String where, String... arguments) {
        List<Appointment> result = new ArrayList<>();
        try (Cursor c = db.rawQuery(SELECT + where, arguments)) {
            while (c.moveToNext())
                result.add(
                        new Appointment(
                                c.getLong(0),
                                Appointment.Purpose.valueOf(c.getString(1)),
                                c.getLong(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                                c.getLong(6),
                                c.getLong(7),
                                c.getLong(8),
                                c.getString(9)));
        }
        return result;
    }
}
