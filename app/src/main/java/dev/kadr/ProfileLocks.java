package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.LockWords;

import java.util.List;

/**
 * Marks what is locked for the active profile: what the user has locked, what is in a locked
 * group, and what has one of the words in its name. An entry the user has allowed stays free.
 */
final class ProfileLocks {
    private static final List<IptvKind> MEMBERS =
            List.of(IptvKind.CHANNEL, IptvKind.MOVIE, IptvKind.SERIES);
    private static final String VISIBLE = " WHERE source = ? AND generation = ?";

    private ProfileLocks() {}

    /** All visible entries. */
    static void apply(SQLiteDatabase db) {
        for (IptvSourceInfo source : IptvSources.list(db))
            apply(db, source.id(), IptvImport.generation(db, source.id()));
    }

    static void apply(SQLiteDatabase db, long source, long generation) {
        Profile profile = new Profiles(db).active();
        LockWords words = new LockWords(profile.words());
        Object[] which = {source, generation};
        Transactions.run(
                db,
                () -> {
                    for (IptvKind kind : IptvKind.values())
                        db.execSQL(
                                "UPDATE " + kind.table + " SET locked = 0" + VISIBLE
                                        + " AND locked = 1",
                                which);
                    if (profile.locks() == 0 && words.empty()) return;
                    if (!words.empty()) words(db, IptvKind.GROUP, words, which);
                    own(db, IptvKind.GROUP, which);
                    for (IptvKind kind : MEMBERS) {
                        groups(db, kind, which);
                        if (!words.empty()) words(db, kind, words, which);
                        own(db, kind, which);
                    }
                });
    }

    /** What the user says about an entry counts more than everything else. */
    private static void own(SQLiteDatabase db, IptvKind kind, Object[] which) {
        String key =
                " FROM iptv_locks k WHERE k.profile = "
                        + Profiles.ACTIVE
                        + " AND k.source = "
                        + kind.table
                        + ".source AND k.kind = '"
                        + kind.name()
                        + "'";
        db.execSQL(
                "UPDATE "
                        + kind.table
                        + " SET locked = (SELECT k.locked"
                        + key
                        + " AND k.key = "
                        + kind.table
                        + ".key)"
                        + VISIBLE
                        + " AND key IN (SELECT k.key"
                        + key
                        + ")",
                which);
    }

    private static void groups(SQLiteDatabase db, IptvKind kind, Object[] which) {
        String locked =
                "(SELECT g.id FROM iptv_groups g WHERE g.source = "
                        + which[0]
                        + " AND g.generation = "
                        + which[1]
                        + " AND g.locked = 1 AND g.kind = '"
                        + kind.name()
                        + "')";
        db.execSQL(
                "UPDATE "
                        + kind.table
                        + " SET locked = 1"
                        + VISIBLE
                        + " AND (grp IN "
                        + locked
                        + " OR id IN (SELECT entry FROM iptv_members WHERE grp IN "
                        + locked
                        + "))",
                which);
    }

    private static void words(
            SQLiteDatabase db, IptvKind kind, LockWords words, Object[] which) {
        try (Cursor c =
                        db.rawQuery(
                                "SELECT id, search FROM " + kind.table + VISIBLE + " AND locked = 0",
                                new String[] {"" + which[0], "" + which[1]});
                var lock =
                        db.compileStatement(
                                "UPDATE " + kind.table + " SET locked = 1 WHERE id = ?")) {
            while (c.moveToNext())
                if (words.in(c.getString(1))) {
                    lock.bindLong(1, c.getLong(0));
                    lock.executeUpdateDelete();
                }
        }
    }
}
