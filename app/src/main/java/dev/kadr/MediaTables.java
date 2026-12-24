package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import java.util.*;

/** Folders, what is known about the files of videos, and the rules of dynamic playlists. */
final class MediaTables {
    /**
     * @param ignored videos removed from the library, each with its folder
     * @param rules of dynamic playlists by name
     */
    record Saved(
            Map<String, MediaFile> files,
            List<MediaFolder> folders,
            Map<String, String> ignored,
            Map<String, Filter> rules) {
        static final Saved NOTHING = new Saved(Map.of(), List.of(), Map.of(), Map.of());
    }

    private MediaTables() {}

    static void create(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE folders (id INTEGER PRIMARY KEY, uri TEXT NOT NULL UNIQUE,"
                        + " name TEXT NOT NULL, available INTEGER NOT NULL)");
        db.execSQL(
                "CREATE TABLE files (video INTEGER PRIMARY KEY REFERENCES videos(id)"
                        + " ON DELETE CASCADE,"
                        + " folder INTEGER REFERENCES folders(id) ON DELETE SET NULL,"
                        + " path TEXT NOT NULL, added INTEGER NOT NULL, width INTEGER NOT NULL,"
                        + " height INTEGER NOT NULL, missing INTEGER NOT NULL,"
                        + " watched INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX files_of_folder ON files (folder)");
        db.execSQL(
                "CREATE TABLE ignored (uri TEXT PRIMARY KEY, folder INTEGER NOT NULL"
                        + " REFERENCES folders(id) ON DELETE CASCADE) WITHOUT ROWID");
        db.execSQL("CREATE TABLE rules (name TEXT PRIMARY KEY, rule TEXT NOT NULL) WITHOUT ROWID");
        // Folders imported before they were recorded: their address is part of every video's.
        db.execSQL(
                "INSERT INTO folders (uri, name, available)"
                        + " SELECT DISTINCT substr(uri, 1, instr(uri, '/document/') - 1), '', 1"
                        + " FROM videos WHERE uri LIKE 'content://%/tree/%/document/%'");
        db.execSQL(
                "INSERT INTO files (video, folder, path, added, width, height, missing, watched)"
                        + " SELECT videos.id, folders.id, '', 0, 0, 0, 0, 0 FROM videos"
                        + " JOIN folders ON folders.uri"
                        + " = substr(videos.uri, 1, instr(videos.uri, '/document/') - 1)");
    }

    static Saved read(SQLiteDatabase db) {
        Map<String, MediaFile> files = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT videos.uri, added, folders.uri, path, width, height, missing,"
                                + " watched FROM files JOIN videos ON video = videos.id"
                                + " LEFT JOIN folders ON folder = folders.id",
                        null)) {
            while (c.moveToNext())
                files.put(
                        c.getString(0),
                        new MediaFile(
                                c.getLong(1),
                                c.isNull(2) ? "" : c.getString(2),
                                c.getString(3),
                                c.getInt(4),
                                c.getInt(5),
                                c.getInt(6) != 0,
                                c.getInt(7) != 0));
        }
        List<MediaFolder> folders = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT uri, name, available FROM folders ORDER BY id", null)) {
            while (c.moveToNext())
                folders.add(new MediaFolder(c.getString(0), c.getString(1), c.getInt(2) != 0));
        }
        Map<String, String> ignored = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT ignored.uri, folders.uri FROM ignored"
                                + " JOIN folders ON folder = folders.id",
                        null)) {
            while (c.moveToNext()) ignored.put(c.getString(0), c.getString(1));
        }
        return new Saved(files, folders, ignored, rules(db));
    }

    private static Map<String, Filter> rules(SQLiteDatabase db) {
        Map<String, Filter> rules = new HashMap<>();
        try (Cursor c = db.rawQuery("SELECT name, rule FROM rules", null)) {
            while (c.moveToNext()) {
                Filter rule = Filter.decode(c.getString(1));
                if (rule != null) rules.put(c.getString(0), rule);
            }
        }
        return rules;
    }

    static void saveRule(SQLiteDatabase db, String name, Filter rule) {
        if (rule == null) db.execSQL("DELETE FROM rules WHERE name = ?", new Object[] {name});
        else
            db.execSQL(
                    "INSERT OR REPLACE INTO rules (name, rule) VALUES (?, ?)",
                    new Object[] {name, rule.encode()});
    }

    static void saveFiles(SQLiteDatabase db, Map<String, MediaFile> files) {
        try (SQLiteStatement save =
                db.compileStatement(
                        "INSERT OR REPLACE INTO files"
                                + " (folder, path, added, width, height, missing, watched, video)"
                                + " SELECT (SELECT id FROM folders WHERE uri = ?),"
                                + " ?, ?, ?, ?, ?, ?, id FROM videos WHERE uri = ?")) {
            files.forEach(
                    (uri, file) -> {
                        save.bindString(1, file.folder());
                        save.bindString(2, file.path());
                        save.bindLong(3, file.added());
                        save.bindLong(4, file.width());
                        save.bindLong(5, file.height());
                        save.bindLong(6, file.missing() ? 1 : 0);
                        save.bindLong(7, file.watched() ? 1 : 0);
                        save.bindString(8, uri);
                        save.executeUpdateDelete();
                    });
        }
    }

    /** Must not replace the row, because that would detach its videos. */
    static void saveFolder(SQLiteDatabase db, MediaFolder folder) {
        Object[] values = {folder.name(), folder.available() ? 1 : 0, folder.uri()};
        db.execSQL(
                "INSERT OR IGNORE INTO folders (name, available, uri) VALUES (?, ?, ?)", values);
        db.execSQL("UPDATE folders SET name = ?, available = ? WHERE uri = ?", values);
    }

    static void deleteFolder(SQLiteDatabase db, String uri) {
        db.execSQL("DELETE FROM folders WHERE uri = ?", new Object[] {uri});
    }

    static void ignore(SQLiteDatabase db, String uri, String folder) {
        db.execSQL(
                "INSERT OR REPLACE INTO ignored (uri, folder)"
                        + " SELECT ?, id FROM folders WHERE uri = ?",
                new Object[] {uri, folder});
    }

    static void clearIgnored(SQLiteDatabase db, String folder) {
        db.execSQL(
                "DELETE FROM ignored WHERE folder = (SELECT id FROM folders WHERE uri = ?)",
                new Object[] {folder});
    }
}
