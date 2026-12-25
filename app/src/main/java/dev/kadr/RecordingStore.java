package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.*;

import java.util.*;

/** Stores recordings and series, and finds what to record next. Every method blocks. */
final class RecordingStore {
    private static final long MINUTE = 60_000, DAY = 24 * 60 * MINUTE;
    private static final long MUCH = 20 * MINUTE;
    private static final int MOST = 500;
    private final SQLiteDatabase db;
    private final Schedule schedule;

    private final boolean concealing;

    /** Sees everything. */
    RecordingStore(SQLiteDatabase db) {
        this(db, false);
    }

    /**
     * @param concealing whether lists leave out what the active profile must not see
     */
    RecordingStore(SQLiteDatabase db, boolean concealing) {
        this.db = db;
        this.concealing = concealing;
        schedule = new Schedule(db);
    }

    /** Newest first. */
    List<Recording> list() {
        List<Recording> all = find(" ORDER BY start DESC, id DESC");
        if (concealing) all.removeIf(this::locked);
        return all;
    }

    /** The same for one that was just created. */
    boolean concealed(long recording) {
        Recording found = find(recording);
        return found != null && locked(found);
    }

    /** The same for one that is planned. */
    boolean locked(Appointment planned) {
        return new Schedule(db, concealing).locked(planned);
    }

    /** Whether the active profile must not see it. */
    boolean locked(Recording recording) {
        int allowed = new Profiles(db).active().age();
        return allowed > 0 && recording.plan().age() > allowed
                || ProfileLocks.locked(
                        db,
                        IptvKind.CHANNEL,
                        recording.source(),
                        recording.key(),
                        recording.channel());
    }

    /** The highest age among the programmes that take up much of the time, or 0. */
    private int age(Appointment what, RecordingPlan plan) {
        IptvEntry channel =
                new IptvCatalog(db).find(IptvKind.CHANNEL, what.source(), what.key());
        long from = what.start() - plan.before() * MINUTE, to = RecordingPlan.until(what);
        int age = plan.age();
        if (channel != null)
            for (Programme each : new IptvGuides(db).programmes(channel, from, to)) {
                long shared = Math.min(to, each.stop()) - Math.max(from, each.start());
                long much = Math.min(MUCH, (each.stop() - each.start()) / 2);
                if (shared > much) age = Math.max(age, AgeRating.of(each.rating()));
            }
        return age;
    }

    List<Recording> running() {
        return find(" WHERE state = 'RUNNING' ORDER BY until");
    }

    Recording find(long id) {
        List<Recording> found = find(" WHERE id = ?", "" + id);
        return found.isEmpty() ? null : found.get(0);
    }

    private List<Recording> find(String where, String... arguments) {
        List<Recording> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, source, key, channel, title, start, stop, begun, until,"
                                + " options, state, failure FROM recordings"
                                + where,
                        arguments)) {
            while (c.moveToNext())
                result.add(
                        new Recording(
                                c.getLong(0),
                                c.getLong(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getLong(5),
                                c.getLong(6),
                                c.getLong(7),
                                c.getLong(8),
                                RecordingPlan.read(c.getString(9)),
                                Recording.State.valueOf(c.getString(10)),
                                c.getString(11),
                                parts(c.getLong(0))));
        }
        return result;
    }

    private List<String> parts(long recording) {
        List<String> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT uri FROM recording_parts WHERE recording = ? ORDER BY number",
                        new String[] {"" + recording})) {
            while (c.moveToNext()) result.add(c.getString(0));
        }
        return result;
    }

    /**
     * @param failure null while it is running
     */
    long create(Appointment what, long now, IptvException.Reason failure) {
        RecordingPlan plan = RecordingPlan.read(what.options());
        try (var insert =
                db.compileStatement(
                        "INSERT INTO recordings (source, key, channel, title, start, stop, begun,"
                                + " until, options, repeat, state, failure)"
                                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            insert.bindLong(1, what.source());
            insert.bindString(2, what.key());
            insert.bindString(3, what.channel());
            insert.bindString(4, what.title());
            insert.bindLong(5, what.start());
            insert.bindLong(6, what.stop());
            insert.bindLong(7, now);
            insert.bindLong(8, RecordingPlan.until(what));
            insert.bindString(9, plan.withAge(age(what, plan)).write());
            insert.bindString(10, plan.repeat());
            insert.bindString(
                    11, (failure == null ? Recording.State.RUNNING : Recording.State.FAILED).name());
            if (failure == null) insert.bindNull(12);
            else insert.bindString(12, failure.name());
            return insert.executeInsert();
        }
    }

    /** Whether the appointment has been dealt with. An alarm can come twice. */
    boolean done(Appointment what) {
        return exists(
                "SELECT 1 FROM recordings WHERE source = ? AND key = ? AND start = ?",
                "" + what.source(),
                what.key(),
                "" + what.start());
    }

    void addPart(long recording, String uri) {
        db.execSQL(
                "INSERT INTO recording_parts (recording, number, uri) SELECT ?1,"
                        + " coalesce(MAX(number), 0) + 1, ?2 FROM recording_parts WHERE"
                        + " recording = ?1",
                new Object[] {recording, uri});
    }

    void removePart(long recording, String uri) {
        db.execSQL(
                "DELETE FROM recording_parts WHERE recording = ? AND uri = ?",
                new Object[] {recording, uri});
    }

    /**
     * @param failure why it stopped early, or null
     */
    void finish(long recording, IptvException.Reason failure) {
        db.execSQL(
                "UPDATE recordings SET failure = ?1, state = CASE WHEN EXISTS (SELECT 1 FROM"
                        + " recording_parts WHERE recording = ?2) THEN 'DONE' ELSE 'FAILED' END"
                        + " WHERE id = ?2",
                new Object[] {failure == null ? null : failure.name(), recording});
    }

    void delete(long recording) {
        db.execSQL("DELETE FROM recordings WHERE id = ?", new Object[] {recording});
    }

    List<Recording.Rule> rules() {
        List<Recording.Rule> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, source, key, channel, title, repeats, options FROM"
                                + " recording_rules ORDER BY search",
                        null)) {
            while (c.moveToNext())
                result.add(
                        new Recording.Rule(
                                c.getLong(0),
                                c.getLong(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getInt(5) != 0,
                                RecordingPlan.read(c.getString(6))));
        }
        if (concealing)
            result.removeIf(
                    rule ->
                            ProfileLocks.locked(
                                    db,
                                    IptvKind.CHANNEL,
                                    rule.source(),
                                    rule.key(),
                                    rule.channel()));
        return result;
    }

    void addRule(Broadcast example, boolean anyChannel, boolean repeats, int before, int after) {
        String title = example.programme().title();
        String options = new RecordingPlan(before, after, 0, "", "", 0).write();
        Object[] name = {
            example.channel().source(),
            anyChannel ? "" : example.channel().key(),
            Names.search(title)
        };
        // Keeps the id of a known one, which planned recordings refer to.
        db.execSQL(
                "INSERT OR IGNORE INTO recording_rules (source, key, search, channel, title,"
                        + " repeats, options) VALUES (?, ?, ?, ?, ?, 0, '')",
                new Object[] {name[0], name[1], name[2], example.channel().name(), title});
        db.execSQL(
                "UPDATE recording_rules SET repeats = ?, options = ? WHERE source = ? AND key = ?"
                        + " AND search = ?",
                new Object[] {repeats ? 1 : 0, options, name[0], name[1], name[2]});
    }

    /** Also cancels what has been planned for the series. */
    void removeRule(long rule) {
        for (Appointment each : schedule.list(Appointment.Purpose.RECORDING))
            if (RecordingPlan.read(each.options()).rule() == rule) schedule.remove(each.id());
        db.execSQL("DELETE FROM recording_rules WHERE id = ?", new Object[] {rule});
    }

    /** Plans the coming episodes of all series and returns those that are new. */
    List<Appointment> planSeries(long now) {
        List<Appointment> result = new ArrayList<>();
        for (Recording.Rule rule : new RecordingStore(db).rules())
            for (IptvGuides.Hit hit : hits(rule, now)) {
                Appointment wanted = wanted(rule, hit);
                if (known(wanted, rule.repeats())) continue;
                schedule.add(wanted);
                result.add(wanted);
            }
        return result;
    }

    private static Appointment wanted(Recording.Rule rule, IptvGuides.Hit hit) {
        return RecordingPlan.of(
                        hit.programme(), rule.plan().before(), rule.plan().after(), rule.id())
                .at(new Broadcast(hit.channel(), hit.programme()));
    }

    private List<IptvGuides.Hit> hits(Recording.Rule rule, long now) {
        IptvGuides guides = new IptvGuides(db);
        List<IptvGuides.Hit> found = new ArrayList<>();
        if (rule.key().isEmpty()) found.addAll(guides.search(rule.title(), now, MOST));
        else {
            IptvEntry channel =
                    new IptvCatalog(db).find(IptvKind.CHANNEL, rule.source(), rule.key());
            if (channel != null)
                for (Programme each : guides.programmes(channel, now, now + 14 * DAY))
                    found.add(new IptvGuides.Hit(channel, each));
        }
        String title = Names.search(rule.title());
        found.removeIf(
                hit ->
                        hit.programme().start() <= now
                                || !Names.search(hit.programme().title()).equals(title));
        return found;
    }

    /** Planned, recorded, or taken off the list by the user. */
    private boolean known(Appointment wanted, boolean repeats) {
        if (exists(
                "SELECT 1 FROM appointments WHERE purpose = 'RECORDING' AND start = ? AND title ="
                        + " ?",
                "" + wanted.start(),
                wanted.title())) return true;
        String repeat = RecordingPlan.read(wanted.options()).repeat();
        if (repeats || repeat.isEmpty()) return false;
        for (Appointment each : schedule.list(Appointment.Purpose.RECORDING))
            if (RecordingPlan.read(each.options()).repeat().equals(repeat)) return true;
        return exists("SELECT 1 FROM recordings WHERE repeat = ? AND state <> 'FAILED'", repeat);
    }

    private boolean exists(String sql, String... arguments) {
        try (Cursor c = db.rawQuery(sql, arguments)) {
            return c.moveToFirst();
        }
    }

    /**
     * What already needs the connections of the source at that time.
     *
     * @return names; empty if there is room or the limit is unknown
     */
    List<String> conflicts(Appointment wanted) {
        int limit = 0;
        for (IptvSourceInfo source : IptvSources.list(db))
            if (source.id() == wanted.source()) limit = source.connections();
        List<Occupied.Period> known = new ArrayList<>();
        for (Recording each : running())
            if (each.source() == wanted.source() && !same(each, wanted))
                known.add(new Occupied.Period(each.title(), each.begun(), each.until()));
        for (Appointment each : schedule.list(Appointment.Purpose.RECORDING))
            if (each.source() == wanted.source() && !each.name().equals(wanted.name()))
                known.add(period(each));
        return Occupied.conflicts(known, period(wanted), limit);
    }

    private static boolean same(Recording recording, Appointment wanted) {
        return recording.key().equals(wanted.key()) && recording.start() == wanted.start();
    }

    private static Occupied.Period period(Appointment each) {
        return new Occupied.Period(each.title(), each.due(), RecordingPlan.until(each));
    }

    /** Whether nothing else of the source can be watched while it is recorded. */
    boolean exclusive(long source) {
        for (IptvSourceInfo each : IptvSources.list(db))
            if (each.id() == source) return each.connections() == 1;
        return false;
    }
}
