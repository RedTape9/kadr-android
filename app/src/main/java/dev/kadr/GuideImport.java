package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import dev.kadr.iptv.*;

import java.io.Closeable;
import java.util.*;
import java.util.function.LongConsumer;

/**
 * Writes one update of a programme guide beside the visible one, in blocks like {@link
 * IptvImport}. Programmes are only stored for channels the user has, and only from as far back as
 * they can be replayed until two weeks ahead.
 */
final class GuideImport implements GuideSink, Closeable {
    private static final long HOUR = 3_600_000;
    private static final long AHEAD = 14 * 24 * HOUR;

    /** Without end and successor, and the most until the successor. */
    private static final long USUAL = HOUR;

    private static final long LONGEST = 6 * HOUR;
    private static final int BLOCK = 500;
    private static final long UNWANTED = 0;

    private final SQLiteDatabase db;
    private final long guide;
    private final long generation;
    private final long now;
    private final long oldest;
    private final Map<String, Long> channels = new HashMap<>();
    private final List<Runnable> pending = new ArrayList<>(BLOCK);
    private final SQLiteStatement channel;
    private final SQLiteStatement name;
    private final SQLiteStatement wanted;
    private final SQLiteStatement store;
    private final SQLiteStatement programme;
    private int programmes;

    GuideImport(SQLiteDatabase db, long guide, long now) {
        this.db = db;
        this.guide = guide;
        this.now = now;
        clean(db, guide);
        generation = generation(db, guide) + 1;
        oldest = now - new IptvGuides(db).keep();
        channel =
                db.compileStatement(
                        "INSERT INTO guide_channels (guide, generation, key, name, search)"
                                + " VALUES (?, ?, ?, ?, ?)");
        name = db.compileStatement("INSERT OR IGNORE INTO guide_names VALUES (?, ?)");
        // The new generation is not visible yet, so the guide is joined without comparing it.
        wanted =
                db.compileStatement(
                        "SELECT "
                                + IptvGuides.WANTED
                                + " FROM guide_channels e JOIN guides g ON g.id = e.guide"
                                + " WHERE e.id = ?");
        store = db.compileStatement("UPDATE guide_channels SET stored = 1 WHERE id = ?");
        programme =
                db.compileStatement(
                        "INSERT OR REPLACE INTO programmes VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
    }

    private static long generation(SQLiteDatabase db, long guide) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT generation FROM guides WHERE id = ? AND generation >= 0",
                        new String[] {"" + guide})) {
            if (!c.moveToFirst()) throw new IllegalStateException("Guide was removed");
            return c.getLong(0);
        }
    }

    /** Removes what a previous generation or an interrupted import has left behind. */
    static void clean(SQLiteDatabase db, long guide) {
        List<Long> old = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT e.id FROM guide_channels e JOIN guides g ON g.id = e.guide WHERE"
                                + " g.id = ? AND e.generation <> g.generation",
                        new String[] {"" + guide})) {
            while (c.moveToNext()) old.add(c.getLong(0));
        }
        inBlocks(
                db,
                old,
                id -> db.execSQL("DELETE FROM guide_channels WHERE id = ?", new Object[] {id}));
    }

    /** A block is small because every channel can have hundreds of programmes. */
    static void inBlocks(SQLiteDatabase db, List<Long> ids, LongConsumer change) {
        int size = 20;
        for (int i = 0; i < ids.size(); i += size) {
            List<Long> block = ids.subList(i, Math.min(ids.size(), i + size));
            Transactions.run(db, () -> block.forEach(change::accept));
        }
    }

    public void channel(String id, List<String> names) {
        add(() -> announce(Names.id(id), names));
    }

    private long announce(String key, List<String> names) {
        Long known = channels.get(key);
        if (known != null) return known;
        String title = names.isEmpty() ? key : names.get(0);
        channel.bindLong(1, guide);
        channel.bindLong(2, generation);
        channel.bindString(3, key);
        channel.bindString(4, title);
        channel.bindString(5, Names.search(title));
        long id = channel.executeInsert();
        for (String other : names) {
            String match = Names.match(other);
            if (match.isEmpty()) continue;
            name.bindString(1, match);
            name.bindLong(2, id);
            name.executeInsert();
        }
        wanted.bindLong(1, id);
        boolean stored = wanted.simpleQueryForLong() != 0;
        if (stored) {
            store.bindLong(1, id);
            store.executeUpdateDelete();
        }
        long result = stored ? id : UNWANTED;
        channels.put(key, result);
        return result;
    }

    public void programme(Programme entry) {
        long latestStop = entry.stop() == 0 ? entry.start() + LONGEST : entry.stop();
        if (latestStop < oldest || entry.start() > now + AHEAD) return;
        String key = Names.id(entry.channel());
        Long known = channels.get(key);
        if (known != null && known == UNWANTED) return;
        add(() -> write(key, entry));
    }

    private void write(String key, Programme entry) {
        long id = announce(key, List.of());
        if (id == UNWANTED) return;
        programme.bindLong(1, id);
        programme.bindLong(2, entry.start());
        programme.bindLong(3, entry.stop());
        programme.bindString(4, entry.title());
        programme.bindString(5, Names.search(entry.title()));
        programme.bindString(6, entry.subtitle());
        programme.bindString(7, entry.description());
        programme.bindString(8, entry.category());
        programme.bindString(9, entry.logo());
        programme.bindString(10, entry.episode());
        programme.bindString(11, entry.rating());
        programme.executeInsert();
        programmes++;
    }

    private void add(Runnable write) {
        pending.add(write);
        if (pending.size() >= BLOCK) flush();
    }

    private void flush() {
        Transactions.run(db, () -> pending.forEach(Runnable::run));
        pending.clear();
    }

    /** Replaces the visible guide. */
    GuideResult commit(int skipped) {
        flush();
        List<Long> stored = new ArrayList<>();
        for (long id : channels.values()) if (id != UNWANTED) stored.add(id);
        inBlocks(db, stored, this::complete);
        Transactions.run(
                db,
                () ->
                        db.execSQL(
                                "UPDATE guides SET generation = ?, updated = ? WHERE id = ?",
                                new Object[] {generation, now, guide}));
        return new GuideResult(guide, channels.size(), programmes, skipped);
    }

    /** Adds missing ends, and past programmes the provider no longer lists. */
    private void complete(long id) {
        db.execSQL(
                "UPDATE programmes SET stop = min(start + ?, coalesce((SELECT n.start FROM"
                        + " programmes n WHERE n.channel = programmes.channel AND n.start >"
                        + " programmes.start ORDER BY n.start LIMIT 1), start + ?))"
                        + " WHERE channel = ? AND stop = 0",
                new Object[] {LONGEST, USUAL, id});
        db.execSQL(
                "INSERT OR IGNORE INTO programmes SELECT f.id, o.start, min(o.stop, f.first),"
                        + " o.title, o.search, o.subtitle, o.description, o.category, o.logo, o.episode, o.rating FROM"
                        + " (SELECT e.id, e.key, e.guide, min(?1, coalesce((SELECT MIN(p.start)"
                        + " FROM programmes p WHERE p.channel = e.id), ?1)) AS first FROM"
                        + " guide_channels e WHERE e.id = ?2) f JOIN guides g ON g.id = f.guide"
                        + " JOIN guide_channels old ON old.guide = g.id AND old.generation ="
                        + " g.generation AND old.key = f.key JOIN programmes o ON o.channel ="
                        + " old.id AND o.start < f.first WHERE o.stop >= ?3",
                new Object[] {now, id, oldest});
    }

    /** Also removes the generation that is no longer needed, whichever that is. */
    public void close() {
        for (SQLiteStatement each : List.of(channel, name, wanted, store, programme)) each.close();
        clean(db, guide);
    }
}
