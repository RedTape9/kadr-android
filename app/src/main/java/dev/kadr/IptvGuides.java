package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.*;

import java.util.*;

/**
 * Programme guides and what is on. Which channel of which guide belongs to a channel is decided
 * when asked, so it is always up to date: first by the user's choice, then by identifier, then by
 * name, and among equals by the priority of the guide. Every method blocks.
 */
final class IptvGuides {
    private static final long MINUTE = 60_000;

    /** No programme lasts longer; keeps the search for the current one short. */
    private static final long LONGEST = 24 * 60 * MINUTE;

    /** How far ahead programmes are searched. */
    private static final long SEARCHED = 14 * LONGEST;

    /** Guide channels e of visible generations, with their guide g. */
    private static final String ACTIVE =
            " FROM guide_channels e JOIN guides g ON g.id = e.guide AND g.generation ="
                    + " e.generation";

    /** Whether any channel of the user might show the programmes of the guide channel e. */
    static final String WANTED =
            "(EXISTS (SELECT 1 FROM iptv_custom u WHERE u.guide = g.id AND u.guide_key = e.key)"
                    + " OR EXISTS (SELECT 1 FROM iptv_channels c JOIN iptv_sources s ON s.id ="
                    + " c.source AND s.generation = c.generation AND s.enabled = 1 WHERE"
                    + " c.guide_key = e.key AND"
                    + " (g.source IS NULL OR g.source = c.source))"
                    + " OR EXISTS (SELECT 1 FROM guide_names n JOIN iptv_channels c ON"
                    + " c.guide_name = n.name JOIN iptv_sources s ON s.id = c.source AND"
                    + " s.generation = c.generation AND s.enabled = 1 WHERE n.channel = e.id AND"
                    + " (g.source IS NULL OR g.source = c.source)))";

    private static final String ENABLED =
            "(source IS NULL OR source IN (SELECT id FROM iptv_sources WHERE enabled = 1))";

    private final SQLiteDatabase db;

    private final boolean concealing;
    private final int age;

    /** Sees everything. */
    IptvGuides(SQLiteDatabase db) {
        this(db, false, 0);
    }

    /**
     * @param concealing whether to leave out channels that are locked
     * @param age up to which programmes are shown, or 0 for all
     */
    IptvGuides(SQLiteDatabase db, boolean concealing, int age) {
        this.db = db;
        this.concealing = concealing;
        this.age = age;
    }

    /** The same without leaving out anything. */
    IptvGuides unlimited() {
        return new IptvGuides(db);
    }

    /** In the order of their priority. */
    List<GuideInfo> list() {
        List<GuideInfo> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, coalesce(source, 0), name, priority, shift, updated FROM guides"
                                + " WHERE generation >= 0 ORDER BY priority, id",
                        null)) {
            while (c.moveToNext())
                result.add(
                        new GuideInfo(
                                c.getLong(0),
                                c.getLong(1),
                                c.getString(2),
                                c.getInt(3),
                                c.getInt(4),
                                c.getLong(5)));
        }
        return result;
    }

    /** The first guide has the highest priority. */
    void reorder(List<Long> guides) {
        Transactions.run(
                db,
                () -> {
                    for (int i = 0; i < guides.size(); i++)
                        db.execSQL(
                                "UPDATE guides SET priority = ? WHERE id = ?",
                                new Object[] {i, guides.get(i)});
                });
    }

    void shift(long guide, int minutes) {
        db.execSQL("UPDATE guides SET shift = ? WHERE id = ?", new Object[] {minutes, guide});
    }

    void rename(long guide, String name) {
        db.execSQL("UPDATE guides SET name = ? WHERE id = ?", new Object[] {name, guide});
    }

    /**
     * Channels to choose from when assigning one by hand.
     *
     * @param text words that all have to occur in the name, or empty
     */
    List<GuideChannel> channels(long guide, String text, int offset, int limit) {
        StringBuilder sql =
                new StringBuilder("SELECT e.guide, e.key, e.name, e.stored" + ACTIVE)
                        .append(" WHERE g.id = ?");
        List<String> arguments = new ArrayList<>(List.of("" + guide));
        for (String word : Names.search(text).split(" ")) {
            if (word.isEmpty()) continue;
            sql.append(" AND (instr(e.search, ?) > 0 OR instr(e.key, ?) > 0)");
            arguments.add(word);
            arguments.add(word);
        }
        sql.append(" ORDER BY e.search, e.key LIMIT ? OFFSET ?");
        arguments.add("" + limit);
        arguments.add("" + offset);
        List<GuideChannel> result = new ArrayList<>();
        try (Cursor c = db.rawQuery(sql.toString(), arguments.toArray(new String[0]))) {
            while (c.moveToNext()) result.add(channel(c));
        }
        return result;
    }

    private static GuideChannel channel(Cursor c) {
        return new GuideChannel(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3) != 0);
    }

    /** The guide channel that is used for a channel, or null. */
    GuideChannel assigned(IptvEntry channel) {
        Link link = link(channel);
        if (link == null) return null;
        try (Cursor c =
                db.rawQuery(
                        "SELECT guide, key, name, stored FROM guide_channels WHERE id = ?",
                        new String[] {"" + link.channel()})) {
            return c.moveToFirst() ? channel(c) : null;
        }
    }

    /**
     * Programmes that overlap a period, in order and with all time shifts applied.
     *
     * @param from in milliseconds since 1970
     */
    List<Programme> programmes(IptvEntry channel, long from, long to) {
        Link link = link(channel);
        if (link == null) return List.of();
        List<Programme> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT start, stop, title, subtitle, description, category, logo, episode,"
                                + " rating"
                                + " FROM programmes WHERE channel = ? AND start > ? AND start < ?"
                                + " AND stop > ? ORDER BY start",
                        new String[] {
                            "" + link.channel(),
                            "" + (from - link.shift() - LONGEST),
                            "" + (to - link.shift()),
                            "" + (from - link.shift())
                        })) {
            while (c.moveToNext())
                result.add(
                        new Programme(
                                link.key(),
                                c.getLong(0) + link.shift(),
                                c.getLong(1) + link.shift(),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                                c.getString(6),
                                c.getString(7),
                                c.getString(8)));
        }
        result.removeIf(programme -> Parental.tooOld(programme, age));
        return result;
    }

    /** The same for the visible part of a list; channels without programmes are left out. */
    Map<IptvEntry, List<Programme>> programmes(List<IptvEntry> channels, long from, long to) {
        Map<IptvEntry, List<Programme>> result = new LinkedHashMap<>();
        for (IptvEntry channel : channels) {
            List<Programme> found = programmes(channel, from, to);
            if (!found.isEmpty()) result.put(channel, found);
        }
        return result;
    }

    /** A programme together with the channel that shows it. */
    record Hit(IptvEntry channel, Programme programme) {}

    /** Running and coming programmes whose title contains all words, the next ones first. */
    List<Hit> search(String text, long now, int limit) {
        List<String> arguments = new ArrayList<>();
        StringBuilder sql =
                new StringBuilder("SELECT p.channel, p.start FROM programmes p JOIN guide_channels e")
                        .append(" ON e.id = p.channel JOIN guides g ON g.id = e.guide AND")
                        .append(" g.generation = e.generation WHERE p.start > ? AND p.start < ?")
                        .append(" AND p.stop > ?");
        arguments.add("" + (now - LONGEST));
        arguments.add("" + (now + SEARCHED));
        arguments.add("" + now);
        boolean empty = true;
        for (String word : Names.search(text).split(" ")) {
            if (word.isEmpty()) continue;
            empty = false;
            sql.append(" AND instr(p.search, ?) > 0");
            arguments.add(word);
        }
        List<Hit> result = new ArrayList<>();
        if (empty) return result;
        sql.append(" ORDER BY p.start LIMIT ").append(limit);
        try (Cursor c = db.rawQuery(sql.toString(), arguments.toArray(new String[0]))) {
            while (c.moveToNext()) {
                IptvEntry channel = channel(c.getLong(0));
                if (channel == null) continue;
                long shift = link(channel).shift();
                long start = c.getLong(1) + shift;
                programmes(channel, start, start + 1).stream()
                        .filter(programme -> programme.start() == start)
                        .findFirst()
                        .ifPresent(programme -> result.add(new Hit(channel, programme)));
            }
        }
        return result;
    }

    /** The first visible channel that uses a guide channel, or null. */
    private IptvEntry channel(long guideChannel) {
        List<IptvEntry> candidates =
                new IptvCatalog(db)
                        .entries(
                                IptvKind.CHANNEL,
                                IptvCatalog.columns(IptvKind.CHANNEL)
                                        + " JOIN iptv_sources s ON s.id = e.source AND s.generation"
                                        + " = e.generation AND s.enabled = 1 WHERE e.hidden = 0"
                                        + (concealing ? " AND e.locked = 0" : "")
                                        + " AND"
                                        + " (e.guide_key = (SELECT key FROM guide_channels WHERE id"
                                        + " = ?1) OR e.guide_name IN (SELECT name FROM guide_names"
                                        + " WHERE channel = ?1) OR EXISTS (SELECT 1 FROM iptv_custom"
                                        + " u JOIN guide_channels o ON o.guide = u.guide AND o.key ="
                                        + " u.guide_key WHERE o.id = ?1 AND u.source = e.source AND"
                                        + " u.kind = 'CHANNEL' AND u.key = e.key)) ORDER BY"
                                        + " s.position, e.sort LIMIT 5",
                                List.of("" + guideChannel));
        for (IptvEntry candidate : candidates) {
            Link link = link(candidate);
            if (link != null && link.channel() == guideChannel) return candidate;
        }
        return null;
    }

    /**
     * @param shift in milliseconds
     */
    private record Link(long channel, String key, long shift) {}

    private Link link(IptvEntry channel) {
        String key;
        String name;
        long shift;
        try (Cursor c =
                db.rawQuery(
                        "SELECT c.guide_key, c.guide_name, coalesce(u.shift, c.shift), u.guide,"
                                + " u.guide_key FROM iptv_channels c LEFT JOIN iptv_custom u ON"
                                + " u.source = c.source AND u.kind = 'CHANNEL' AND u.key = c.key"
                                + " WHERE c.id = ?",
                        new String[] {"" + channel.id()})) {
            if (!c.moveToFirst()) return null;
            key = c.getString(0);
            name = c.getString(1);
            shift = c.getLong(2) * MINUTE;
            if (!c.isNull(3)) {
                Link own =
                        link(
                                " WHERE g.id = ? AND e.key = ?",
                                shift,
                                c.getString(3),
                                c.getString(4));
                if (own != null) return own;
            }
        }
        String mine = " AND (g.source IS NULL OR g.source = ?) ORDER BY NOT EXISTS (SELECT 1 FROM"
                + " programmes p WHERE p.channel = e.id), g.priority, g.id LIMIT 1";
        String source = "" + channel.source();
        Link byKey = key.isEmpty() ? null : link(" WHERE e.key = ?" + mine, shift, key, source);
        if (byKey != null && filled(byKey) || name.isEmpty()) return byKey;
        Link byName =
                link(
                        " JOIN guide_names n ON n.channel = e.id WHERE n.name = ?" + mine,
                        shift,
                        name,
                        source);
        return byName != null && (byKey == null || filled(byName)) ? byName : byKey;
    }

    private boolean filled(Link link) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT 1 FROM programmes WHERE channel = ? LIMIT 1",
                        new String[] {"" + link.channel()})) {
            return c.moveToFirst();
        }
    }

    private Link link(String where, long shift, String... arguments) {
        try (Cursor c = db.rawQuery("SELECT e.id, e.key, g.shift" + ACTIVE + where, arguments)) {
            return c.moveToFirst()
                    ? new Link(c.getLong(0), c.getString(1), shift + c.getLong(2) * MINUTE)
                    : null;
        }
    }

    /**
     * Guides that have to be loaded (again) to show everything: new ones, and those with
     * programmes that were left out because no channel needed them at that time.
     */
    List<Long> incomplete() {
        List<Long> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id FROM guides WHERE generation = 0 AND "
                                + ENABLED
                                + " UNION SELECT DISTINCT g.id"
                                + ACTIVE
                                + " WHERE e.stored = 0 AND "
                                + WANTED,
                        null)) {
            while (c.moveToNext()) result.add(c.getLong(0));
        }
        return result;
    }

    /** Guides that were last loaded before the given time. */
    List<Long> outdated(long time) {
        List<Long> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id FROM guides WHERE generation >= 0 AND updated < ? AND "
                                + ENABLED,
                        new String[] {"" + time})) {
            while (c.moveToNext()) result.add(c.getLong(0));
        }
        return result;
    }

    /** How long past programmes are worth keeping: as far back as any channel can be replayed. */
    long keep() {
        long days =
                android.database.DatabaseUtils.longForQuery(
                        db, "SELECT coalesce(MAX(catchup_days), 0) FROM iptv_channels", null);
        return Math.max(1, Math.min(days, 30)) * 24 * 60 * MINUTE;
    }

    /** Removes programmes that are too old. Updates do so as well. */
    void prune(long now) {
        List<Long> channels = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT id FROM guide_channels WHERE stored = 1", null)) {
            while (c.moveToNext()) channels.add(c.getLong(0));
        }
        long oldest = now - keep();
        GuideImport.inBlocks(
                db,
                channels,
                id ->
                        db.execSQL(
                                "DELETE FROM programmes WHERE channel = ? AND start < ? AND"
                                        + " stop < ?",
                                new Object[] {id, oldest, oldest}));
    }

    /**
     * Takes over the guides a source names and keeps the user's settings for known ones. Runs
     * within the transaction of the import.
     */
    static void sync(SQLiteDatabase db, long source, Collection<String> addresses) {
        Set<String> added = new LinkedHashSet<>(addresses);
        List<Long> gone = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, address FROM guides WHERE source = ? AND generation >= 0"
                                + " AND address <> ''",
                        new String[] {"" + source})) {
            while (c.moveToNext()) if (!added.remove(c.getString(1))) gone.add(c.getLong(0));
        }
        // Their content is removed in blocks later.
        for (long id : gone)
            db.execSQL("UPDATE guides SET generation = -1 WHERE id = ?", new Object[] {id});
        for (String address : added)
            db.execSQL(
                    "INSERT INTO guides (source, name, address, priority) SELECT id, name, ?,"
                            + " (SELECT coalesce(MAX(priority), 0) + 1 FROM guides) FROM"
                            + " iptv_sources WHERE id = ?",
                    new Object[] {address, source});
    }
}
