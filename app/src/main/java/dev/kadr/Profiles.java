package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/** Stores who watches TV here and what is locked for them. Every method blocks. */
final class Profiles {
    /** Id of the active profile, for other statements. */
    static final String ACTIVE = "(SELECT id FROM iptv_profiles WHERE active = 1)";

    /** Id of the one that all devices of the user share; others and all locks stay on a device. */
    static final String SHARED = "(SELECT MIN(id) FROM iptv_profiles)";

    private static final String SELECT =
            "SELECT id, name, active, age, words, listed, settings, (SELECT COUNT(*) FROM"
                    + " iptv_locks k WHERE k.profile = iptv_profiles.id AND k.locked = 1)"
                    + " FROM iptv_profiles";
    private final SQLiteDatabase db;

    Profiles(SQLiteDatabase db) {
        this.db = db;
    }

    List<Profile> list() {
        return find(" ORDER BY id");
    }

    Profile active() {
        return find(" WHERE active = 1").get(0);
    }

    private List<Profile> find(String where) {
        List<Profile> result = new ArrayList<>();
        try (Cursor c = db.rawQuery(SELECT + where, null)) {
            while (c.moveToNext())
                result.add(
                        new Profile(
                                c.getLong(0),
                                c.getString(1),
                                c.getInt(2) != 0,
                                c.getInt(3),
                                c.getString(4),
                                c.getInt(5) != 0,
                                c.getInt(6) != 0,
                                c.getInt(7)));
        }
        return result;
    }

    /**
     * What else belongs to locked entries: names of recordings, and sources and files of
     * downloads and recordings.
     */
    Set<String> concealed() {
        Set<String> result = new HashSet<>();
        RecordingStore recordings = new RecordingStore(db);
        for (Recording each : recordings.list())
            if (recordings.locked(each)) {
                result.add(each.name());
                result.addAll(each.parts());
            }
        for (Download each : new DownloadQueue(db).list()) {
            IptvEntry.Name movie = Origins.movie(each.source());
            if (movie == null
                    || !ProfileLocks.locked(
                            db, IptvKind.MOVIE, movie.source(), movie.key(), each.title()))
                continue;
            result.add(each.source());
            if (!each.file().isEmpty()) result.add(each.file());
        }
        return result;
    }

    long create(String name) {
        try (var insert = db.compileStatement("INSERT INTO iptv_profiles (name) VALUES (?)")) {
            insert.bindString(1, name);
            return insert.executeInsert();
        }
    }

    void rename(long profile, String name) {
        db.execSQL(
                "UPDATE iptv_profiles SET name = ? WHERE id = ?", new Object[] {name, profile});
    }

    /** With everything that belongs to it. The active one stays. */
    void delete(long profile) {
        db.execSQL(
                "DELETE FROM iptv_profiles WHERE id = ? AND active = 0", new Object[] {profile});
    }

    /** Takes over the rules, but neither name nor whether it is active. */
    void change(Profile profile) {
        db.execSQL(
                "UPDATE iptv_profiles SET age = ?, words = ?, listed = ?, settings = ?"
                        + " WHERE id = ?",
                new Object[] {
                    profile.age(),
                    profile.words(),
                    profile.listed() ? 1 : 0,
                    profile.settings() ? 1 : 0,
                    profile.id()
                });
        if (profile.active()) ProfileLocks.apply(db);
    }

    /** Shows favourites and locks of another profile. */
    void activate(long profile) {
        Transactions.run(
                db,
                () -> {
                    db.execSQL(
                            "UPDATE iptv_profiles SET active = (id = ?1) WHERE EXISTS (SELECT 1"
                                    + " FROM iptv_profiles WHERE id = ?1)",
                            new Object[] {profile});
                    favorites(db);
                    for (IptvSourceInfo source : IptvSources.list(db)) {
                        long generation = IptvImport.generation(db, source.id());
                        for (IptvKind kind : IptvKind.values())
                            IptvCustom.apply(db, kind, source.id(), generation);
                    }
                    IptvMerge.apply(db);
                    ProfileLocks.apply(db);
                });
    }

    /** Copies the favourites of the active profile to where lists look for them. */
    static void favorites(SQLiteDatabase db) {
        String mine = " FROM iptv_favorites f WHERE f.profile = " + ACTIVE;
        db.execSQL("UPDATE iptv_custom SET favorite = 0 WHERE favorite = 1");
        db.execSQL(
                "INSERT OR IGNORE INTO iptv_custom (source, kind, key) SELECT f.source, f.kind,"
                        + " f.key"
                        + mine);
        db.execSQL(
                "UPDATE iptv_custom SET favorite = 1 WHERE EXISTS (SELECT 1"
                        + mine
                        + " AND f.source = iptv_custom.source AND f.kind = iptv_custom.kind AND"
                        + " f.key = iptv_custom.key)");
    }

    /** Remembers a favourite of the active profile. */
    static void favorite(SQLiteDatabase db, Object[] entry, boolean favorite) {
        favorite(db, ACTIVE, entry, favorite);
    }

    static void favorite(
            SQLiteDatabase db, String profile, Object[] entry, boolean favorite) {
        db.execSQL(
                favorite
                        ? "INSERT OR IGNORE INTO iptv_favorites (profile, source, kind, key)"
                                + " VALUES ("
                                + profile
                                + ", ?, ?, ?)"
                        : "DELETE FROM iptv_favorites WHERE profile = "
                                + profile
                                + " AND source = ? AND kind = ? AND key = ?",
                entry);
    }

    /** Locks or allows entries for the active profile. */
    void lock(List<IptvEntry> entries, boolean locked) {
        Transactions.run(
                db,
                () -> {
                    for (IptvEntry entry : entries)
                        db.execSQL(
                                "INSERT OR REPLACE INTO iptv_locks (profile, source, kind, key,"
                                        + " locked) VALUES ("
                                        + ACTIVE
                                        + ", ?, ?, ?, ?)",
                                new Object[] {
                                    entry.source(), entry.kind().name(), entry.key(), locked ? 1 : 0
                                });
                    ProfileLocks.apply(db);
                });
    }

    /** Follows channels that a provider has given another key. */
    static void rename(SQLiteDatabase db, long source, String from, String to) {
        for (String table : new String[] {"iptv_favorites", "iptv_locks"})
            db.execSQL(
                    "UPDATE OR IGNORE "
                            + table
                            + " SET key = ? WHERE source = ? AND kind = 'CHANNEL' AND key = ?",
                    new Object[] {to, source, from});
    }
}
