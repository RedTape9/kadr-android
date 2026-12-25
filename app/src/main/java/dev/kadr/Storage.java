package dev.kadr;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import android.util.Log;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.*;

/** Keeps database access off the main thread and in call order. */
final class Storage
        implements Library.Store,
                Playlists.Store,
                Remembered.Store,
                MediaFiles.Store,
                SmartPlaylists.Store,
                SeriesMarks.Store {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Executor io;
    private final LegacyData legacy;
    private final Database database;
    // Only used on the io thread. Data that could not be read must not be overwritten.
    private boolean writable;

    /**
     * @param io runs one task at a time, in order
     */
    Storage(Context context, Executor io) {
        this.io = io;
        legacy = new LegacyData(context);
        database = new Database(context, legacy::read);
    }

    Database database() {
        return database;
    }

    /** Reads everything in the background and delivers it on the main thread. */
    void load(Consumer<Contents> loaded) {
        io.execute(
                () -> {
                    Contents contents = read();
                    main.post(() -> loaded.accept(contents));
                });
    }

    /** Delivers the choices per video; without a readable database there are none. */
    void loadChoices(Consumer<Map<String, VideoChoices>> loaded) {
        load(ChoicesTable::read, loaded);
    }

    /** Delivers the marks per series; without a readable database there are none. */
    void loadMarks(Consumer<Map<String, SeriesMarks.Marks>> loaded) {
        load(SeriesTable::read, loaded);
    }

    private <T> void load(
            Function<SQLiteDatabase, Map<String, T>> reader, Consumer<Map<String, T>> loaded) {
        io.execute(
                () -> {
                    Map<String, T> saved = Map.of();
                    try {
                        saved = reader.apply(database.getWritableDatabase());
                    } catch (RuntimeException failure) {
                        report("read", failure);
                    }
                    Map<String, T> result = saved;
                    main.post(() -> loaded.accept(result));
                });
    }

    /** Delivers what is known about files and folders; nothing without a readable database. */
    void loadMedia(Consumer<MediaTables.Saved> loaded) {
        io.execute(
                () -> {
                    MediaTables.Saved saved = MediaTables.Saved.NOTHING;
                    try {
                        saved = MediaTables.read(database.getWritableDatabase());
                    } catch (RuntimeException failure) {
                        report("read", failure);
                    }
                    MediaTables.Saved result = saved;
                    main.post(() -> loaded.accept(result));
                });
    }

    /** Delivers something else, or the replacement without a readable database. */
    <T> void read(Function<SQLiteDatabase, T> reader, T replacement, Consumer<T> loaded) {
        io.execute(
                () -> {
                    T found = replacement;
                    try {
                        found = reader.apply(database.getWritableDatabase());
                    } catch (RuntimeException failure) {
                        report("read", failure);
                    }
                    T result = found;
                    main.post(() -> loaded.accept(result));
                });
    }

    private Contents read() {
        try {
            Contents contents = database.read();
            writable = true;
            legacy.markImported();
            return contents;
        } catch (RuntimeException failure) {
            report("read", failure);
            return legacy.imported() ? new Contents(List.of(), Map.of()) : legacy.read();
        }
    }

    /** Changes the database in a transaction. */
    void write(Consumer<SQLiteDatabase> change) {
        io.execute(
                () -> {
                    if (!writable) return;
                    try {
                        SQLiteDatabase db = database.getWritableDatabase();
                        db.beginTransaction();
                        try {
                            change.accept(db);
                            db.setTransactionSuccessful();
                        } finally {
                            db.endTransaction();
                        }
                    } catch (RuntimeException failure) {
                        report("write", failure);
                    }
                });
    }

    /** Leaves out the message, which may contain private addresses. */
    private static void report(String action, RuntimeException failure) {
        Log.w("Kadr", "Database " + action + " failed: " + failure.getClass().getSimpleName());
    }

    public void upsert(Collection<Video> videos) {
        write(db -> Database.upsert(db, videos));
    }

    public void mark(String uri, long time, boolean set) {
        write(db -> Database.mark(db, uri, time, set));
    }

    public void delete(String uri) {
        write(db -> Database.delete(db, uri));
    }

    public void save(String name, List<String> uris) {
        write(db -> Database.save(db, name, uris));
    }

    public void remember(String uri, VideoChoices choices) {
        write(db -> ChoicesTable.save(db, uri, choices));
    }

    public void forgetChoices() {
        write(ChoicesTable::clear);
    }

    public void marks(String series, SeriesMarks.Marks marks) {
        write(db -> SeriesTable.save(db, series, marks));
    }

    public void saveFiles(Map<String, MediaFile> files) {
        Map<String, MediaFile> copy = new HashMap<>(files);
        write(db -> MediaTables.saveFiles(db, copy));
    }

    public void saveFolder(MediaFolder folder) {
        write(db -> MediaTables.saveFolder(db, folder));
    }

    public void deleteFolder(String uri) {
        write(db -> MediaTables.deleteFolder(db, uri));
    }

    public void ignore(String uri, String folder) {
        write(db -> MediaTables.ignore(db, uri, folder));
    }

    public void clearIgnored(String folder) {
        write(db -> MediaTables.clearIgnored(db, folder));
    }

    public void saveRule(String name, Filter rule) {
        write(db -> MediaTables.saveRule(db, name, rule));
    }
}
