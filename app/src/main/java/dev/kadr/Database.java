package dev.kadr;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import java.util.*;
import java.util.function.Supplier;

/**
 * Schema and statements. Every method blocks, so only {@link Storage} may call them. {@link Iptv}
 * shares the instance: SQLite allows one writer at a time, and only within one instance do writers
 * queue up in order instead of failing.
 */
final class Database extends SQLiteOpenHelper {
    static final int VERSION = 9;
    private final Supplier<Contents> initial;

    /**
     * @param initial becomes part of a new database in the transaction that creates it, so an
     *     interrupted import leaves no database behind and starts over next time
     */
    Database(Context context, Supplier<Contents> initial) {
        super(context, "kadr.db", null, VERSION);
        this.initial = initial;
        // Lets lists be read while an import is writing.
        setWriteAheadLoggingEnabled(true);
    }

    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    public void onCreate(SQLiteDatabase db) {
        onUpgrade(db, 0, VERSION);
        insert(db, initial.get());
    }

    public void onUpgrade(SQLiteDatabase db, int from, int to) {
        for (int version = from + 1; version <= to; version++) migrate(db, version);
    }

    /** Never change a released step: add a new one and raise {@link #VERSION}. */
    static void migrate(SQLiteDatabase db, int version) {
        switch (version) {
            case 1 -> {
                db.execSQL(
                        "CREATE TABLE videos (id INTEGER PRIMARY KEY, uri TEXT NOT NULL UNIQUE,"
                                + " title TEXT NOT NULL, position INTEGER NOT NULL,"
                                + " duration INTEGER NOT NULL, favorite INTEGER NOT NULL,"
                                + " seen INTEGER NOT NULL)");
                db.execSQL(
                        "CREATE TABLE marks (video INTEGER NOT NULL REFERENCES videos(id)"
                                + " ON DELETE CASCADE, time INTEGER NOT NULL,"
                                + " PRIMARY KEY (video, time)) WITHOUT ROWID");
                db.execSQL(
                        "CREATE TABLE playlists (id INTEGER PRIMARY KEY,"
                                + " name TEXT NOT NULL UNIQUE)");
                // The address is no foreign key: entries outlive a video missing from the library.
                db.execSQL(
                        "CREATE TABLE playlist_items (playlist INTEGER NOT NULL"
                                + " REFERENCES playlists(id) ON DELETE CASCADE,"
                                + " position INTEGER NOT NULL, uri TEXT NOT NULL,"
                                + " PRIMARY KEY (playlist, position), UNIQUE (playlist, uri))"
                                + " WITHOUT ROWID");
            }
            case 2 -> ChoicesTable.create(db);
            case 3 -> IptvSchema.create(db);
            case 4 -> MediaTables.create(db);
            case 5 -> SeriesTable.create(db);
            case 6 -> TvSchema.create(db);
            case 7 -> NetworkTables.create(db);
            case 8 -> {
                // Taken by the metadata tables, which are developed separately.
            }
            case 9 -> {
                RecordingSchema.create(db);
                ProfileSchema.create(db);
            }
            default -> throw new IllegalArgumentException("No migration to version " + version);
        }
    }

    private static void insert(SQLiteDatabase db, Contents contents) {
        upsert(db, contents.videos());
        for (Video video : contents.videos())
            for (long time : video.marks()) mark(db, video.uri(), time, true);
        contents.playlists().forEach((name, uris) -> save(db, name, uris));
    }

    Contents read() {
        SQLiteDatabase db = getWritableDatabase();
        Map<Long, List<Long>> marks = new HashMap<>();
        try (Cursor c = db.rawQuery("SELECT video, time FROM marks ORDER BY video, time", null)) {
            while (c.moveToNext())
                marks.computeIfAbsent(c.getLong(0), unused -> new ArrayList<>()).add(c.getLong(1));
        }
        List<Video> videos = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, uri, title, position, duration, favorite, seen FROM videos"
                                + " ORDER BY seen, id",
                        null)) {
            while (c.moveToNext())
                videos.add(
                        new Video(
                                c.getString(1),
                                c.getString(2),
                                c.getLong(3),
                                c.getLong(4),
                                c.getInt(5) != 0,
                                marks.getOrDefault(c.getLong(0), Collections.emptyList()),
                                c.getLong(6)));
        }
        Map<String, List<String>> playlists = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT name, uri FROM playlist_items JOIN playlists ON playlist = id"
                                + " ORDER BY playlist, position",
                        null)) {
            while (c.moveToNext())
                playlists
                        .computeIfAbsent(c.getString(0), unused -> new ArrayList<>())
                        .add(c.getString(1));
        }
        return new Contents(videos, playlists);
    }

    static void upsert(SQLiteDatabase db, Collection<Video> videos) {
        // SQLite before Android 11 has no UPSERT, and REPLACE would delete the bookmarks.
        try (SQLiteStatement update =
                        db.compileStatement(
                                "UPDATE videos SET title = ?, position = ?, duration = ?,"
                                        + " favorite = ?, seen = ? WHERE uri = ?");
                SQLiteStatement insert =
                        db.compileStatement(
                                "INSERT INTO videos (title, position, duration, favorite, seen,"
                                        + " uri) VALUES (?, ?, ?, ?, ?, ?)")) {
            for (Video video : videos)
                if (bind(update, video).executeUpdateDelete() == 0)
                    bind(insert, video).executeInsert();
        }
    }

    private static SQLiteStatement bind(SQLiteStatement statement, Video video) {
        statement.bindString(1, video.title());
        statement.bindLong(2, video.position());
        statement.bindLong(3, video.duration());
        statement.bindLong(4, video.favorite() ? 1 : 0);
        statement.bindLong(5, video.seen());
        statement.bindString(6, video.uri());
        return statement;
    }

    static void mark(SQLiteDatabase db, String uri, long time, boolean set) {
        db.execSQL(
                set
                        ? "INSERT OR IGNORE INTO marks (time, video)"
                                + " SELECT ?, id FROM videos WHERE uri = ?"
                        : "DELETE FROM marks WHERE time = ?"
                                + " AND video = (SELECT id FROM videos WHERE uri = ?)",
                new Object[] {time, uri});
    }

    static void delete(SQLiteDatabase db, String uri) {
        db.execSQL("DELETE FROM videos WHERE uri = ?", new Object[] {uri});
    }

    static void save(SQLiteDatabase db, String name, List<String> uris) {
        db.execSQL("DELETE FROM playlists WHERE name = ?", new Object[] {name});
        if (uris.isEmpty()) return;
        db.execSQL("INSERT INTO playlists (name) VALUES (?)", new Object[] {name});
        for (int i = 0; i < uris.size(); i++)
            db.execSQL(
                    "INSERT INTO playlist_items (playlist, position, uri)"
                            + " SELECT id, ?, ? FROM playlists WHERE name = ?",
                    new Object[] {i, uris.get(i), name});
    }
}
