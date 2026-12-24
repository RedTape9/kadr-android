package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

/**
 * Tables for IPTV, version 2 of the {@link Database}.
 *
 * <p>Catalog rows belong to a generation of their source. An update writes the next generation in
 * small transactions, and only {@code iptv_sources.generation} decides which one is visible. The
 * same applies to the channels of a programme guide.
 *
 * <p>What the user changes is kept in {@code iptv_custom} under the stable key and copied to the
 * catalog rows, so that lists can be read in order from an index.
 */
final class IptvSchema {
    /** Columns shared by everything the user can rename, hide, sort and mark as favourite. */
    private static final String ENTRY =
            " (id INTEGER PRIMARY KEY, source INTEGER NOT NULL REFERENCES iptv_sources(id),"
                    + " generation INTEGER NOT NULL, key TEXT NOT NULL, title TEXT NOT NULL,"
                    + " clean TEXT NOT NULL,"
                    + " name TEXT NOT NULL, search TEXT NOT NULL, position INTEGER NOT NULL,"
                    + " sort REAL NOT NULL, hidden INTEGER NOT NULL DEFAULT 0,"
                    + " favorite INTEGER NOT NULL DEFAULT 0";

    private IptvSchema() {}

    static void create(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE iptv_sources (id INTEGER PRIMARY KEY, name TEXT NOT NULL,"
                        + " type TEXT NOT NULL, format TEXT NOT NULL, generation INTEGER NOT NULL"
                        + " DEFAULT 0, updated INTEGER NOT NULL DEFAULT 0, skipped INTEGER NOT NULL"
                        + " DEFAULT 0, status TEXT, expires INTEGER NOT NULL DEFAULT 0,"
                        + " connections INTEGER NOT NULL DEFAULT 0,"
                        + " used INTEGER NOT NULL DEFAULT 0,"
                        + " position INTEGER NOT NULL DEFAULT 0,"
                        + " enabled INTEGER NOT NULL DEFAULT 1,"
                        + " attempted INTEGER NOT NULL DEFAULT 0, failure TEXT,"
                        + " options TEXT NOT NULL DEFAULT '')");
        db.execSQL(
                "CREATE TABLE iptv_custom (source INTEGER NOT NULL REFERENCES iptv_sources(id)"
                        + " ON DELETE CASCADE, kind TEXT NOT NULL, key TEXT NOT NULL,"
                        + " favorite INTEGER NOT NULL DEFAULT 0, hidden INTEGER NOT NULL DEFAULT 0,"
                        + " name TEXT, search TEXT, number INTEGER, sort REAL,"
                        + " guide INTEGER REFERENCES guides(id) ON DELETE SET NULL, guide_key TEXT,"
                        + " shift INTEGER, main_source INTEGER, main_key TEXT,"
                        + " PRIMARY KEY (source, kind, key)) WITHOUT ROWID");
        db.execSQL(
                "CREATE INDEX iptv_custom_main ON iptv_custom (main_source, main_key)"
                        + " WHERE main_key IS NOT NULL");
        entries(db, "iptv_groups", ", kind TEXT NOT NULL");
        String member = ", grp INTEGER REFERENCES iptv_groups(id), logo TEXT NOT NULL";
        entries(
                db,
                "iptv_channels",
                member
                        + ", number INTEGER NOT NULL, own_number INTEGER NOT NULL,"
                        + " radio INTEGER NOT NULL, same TEXT NOT NULL, guide_key TEXT NOT NULL,"
                        + " guide_name TEXT NOT NULL, shift INTEGER NOT NULL,"
                        + " catchup TEXT, catchup_source TEXT, catchup_days INTEGER NOT NULL");
        entries(
                db,
                "iptv_movies",
                member
                        + ", year INTEGER NOT NULL, rating TEXT NOT NULL, plot TEXT NOT NULL,"
                        + " duration INTEGER NOT NULL, address TEXT NOT NULL, label TEXT NOT NULL,"
                        + " extras TEXT NOT NULL");
        entries(
                db,
                "iptv_series",
                member + ", year INTEGER NOT NULL, rating TEXT NOT NULL, plot TEXT NOT NULL");
        for (String table : new String[] {"iptv_channels", "iptv_movies", "iptv_series"}) {
            db.execSQL("CREATE INDEX " + table + "_group ON " + table + " (grp, hidden, sort)");
            db.execSQL(
                    "CREATE INDEX " + table + "_favorite ON " + table + " (sort) WHERE favorite = 1");
        }
        // Groups of an entry besides the main one, which most entries do not have.
        db.execSQL(
                "CREATE TABLE iptv_members (grp INTEGER NOT NULL REFERENCES iptv_groups(id)"
                        + " ON DELETE CASCADE, entry INTEGER NOT NULL,"
                        + " PRIMARY KEY (grp, entry)) WITHOUT ROWID");
        db.execSQL("CREATE INDEX iptv_members_entry ON iptv_members (entry)");
        db.execSQL("CREATE INDEX iptv_channels_same ON iptv_channels (same)");
        db.execSQL("CREATE INDEX iptv_channels_guide ON iptv_channels (guide_key)");
        db.execSQL("CREATE INDEX iptv_channels_name ON iptv_channels (guide_name)");
        db.execSQL(
                "CREATE TABLE iptv_streams (channel INTEGER NOT NULL REFERENCES iptv_channels(id)"
                        + " ON DELETE CASCADE, position INTEGER NOT NULL, address TEXT NOT NULL,"
                        + " label TEXT NOT NULL, extras TEXT NOT NULL,"
                        + " PRIMARY KEY (channel, position)) WITHOUT ROWID");
        db.execSQL(
                "CREATE TABLE iptv_episodes (series INTEGER NOT NULL REFERENCES iptv_series(id)"
                        + " ON DELETE CASCADE, season INTEGER NOT NULL, number INTEGER NOT NULL,"
                        + " key TEXT NOT NULL, title TEXT NOT NULL, plot TEXT NOT NULL,"
                        + " logo TEXT NOT NULL, duration INTEGER NOT NULL, address TEXT NOT NULL,"
                        + " label TEXT NOT NULL, extras TEXT NOT NULL,"
                        + " PRIMARY KEY (series, season, number, key)) WITHOUT ROWID");
        lists(db);
        guides(db);
    }

    private static void lists(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE iptv_lists (id INTEGER PRIMARY KEY, name TEXT NOT NULL,"
                        + " position INTEGER NOT NULL)");
        db.execSQL(
                "CREATE TABLE iptv_list_items (list INTEGER NOT NULL REFERENCES iptv_lists(id)"
                        + " ON DELETE CASCADE, source INTEGER NOT NULL REFERENCES iptv_sources(id)"
                        + " ON DELETE CASCADE, kind TEXT NOT NULL, key TEXT NOT NULL,"
                        + " position REAL NOT NULL, PRIMARY KEY (list, source, kind, key))"
                        + " WITHOUT ROWID");
        db.execSQL("CREATE INDEX iptv_list_items_source ON iptv_list_items (source)");
        db.execSQL(
                "CREATE TABLE iptv_recent (source INTEGER NOT NULL REFERENCES iptv_sources(id)"
                        + " ON DELETE CASCADE, kind TEXT NOT NULL, key TEXT NOT NULL,"
                        + " seen INTEGER NOT NULL, PRIMARY KEY (source, kind, key)) WITHOUT ROWID");
    }

    private static void entries(SQLiteDatabase db, String table, String columns) {
        db.execSQL("CREATE TABLE " + table + ENTRY + columns + ")");
        db.execSQL(
                "CREATE UNIQUE INDEX " + table + "_key ON " + table + " (source, generation, key)");
        // Contains the text to search, so searching does not touch the table itself.
        db.execSQL(
                "CREATE INDEX "
                        + table
                        + "_sort ON "
                        + table
                        + " (source, generation, hidden, sort, search)");
    }

    private static void guides(SQLiteDatabase db) {
        // A guide with a source only applies to its channels. Without address, which is then
        // kept as a secret, it was added by the user.
        db.execSQL(
                "CREATE TABLE guides (id INTEGER PRIMARY KEY, source INTEGER"
                        + " REFERENCES iptv_sources(id) ON DELETE CASCADE, name TEXT NOT NULL,"
                        + " address TEXT NOT NULL, priority INTEGER NOT NULL, shift INTEGER NOT NULL"
                        + " DEFAULT 0, generation INTEGER NOT NULL DEFAULT 0,"
                        + " updated INTEGER NOT NULL DEFAULT 0)");
        // Programmes are only stored for channels someone can watch; others are just offered.
        db.execSQL(
                "CREATE TABLE guide_channels (id INTEGER PRIMARY KEY, guide INTEGER NOT NULL"
                        + " REFERENCES guides(id), generation INTEGER NOT NULL, key TEXT NOT NULL,"
                        + " name TEXT NOT NULL, search TEXT NOT NULL, stored INTEGER NOT NULL"
                        + " DEFAULT 0,"
                        + " UNIQUE (guide, generation, key))");
        db.execSQL("CREATE INDEX guide_channels_key ON guide_channels (key)");
        db.execSQL(
                "CREATE TABLE guide_names (name TEXT NOT NULL, channel INTEGER NOT NULL"
                        + " REFERENCES guide_channels(id) ON DELETE CASCADE,"
                        + " PRIMARY KEY (name, channel)) WITHOUT ROWID");
        db.execSQL("CREATE INDEX guide_names_channel ON guide_names (channel)");
        db.execSQL(
                "CREATE TABLE programmes (channel INTEGER NOT NULL REFERENCES guide_channels(id)"
                        + " ON DELETE CASCADE, start INTEGER NOT NULL, stop INTEGER NOT NULL,"
                        + " title TEXT NOT NULL, search TEXT NOT NULL, subtitle TEXT NOT NULL, description TEXT NOT NULL,"
                        + " category TEXT NOT NULL, logo TEXT NOT NULL, episode TEXT NOT NULL,"
                        + " PRIMARY KEY (channel, start)) WITHOUT ROWID");
        db.execSQL("CREATE INDEX programmes_search ON programmes (start, search)");
    }
}
