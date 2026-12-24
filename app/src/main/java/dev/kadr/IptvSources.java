package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.*;

import java.util.*;
import java.util.function.Function;

/** The user's sources and how to reach them. Every method blocks. */
final class IptvSources {
    private final SQLiteDatabase db;
    private final SecretStore secrets;
    private final Http http;
    private final Function<String, Content> files;

    /**
     * @param files opens content:// addresses
     */
    IptvSources(SQLiteDatabase db, SecretStore secrets, Http http, Function<String, Content> files) {
        this.db = db;
        this.secrets = secrets;
        this.http = http;
        this.files = files;
    }

    List<IptvSourceInfo> list() {
        List<IptvSourceInfo> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, name, type, updated, skipped FROM iptv_sources"
                                + " WHERE generation >= 0 ORDER BY id",
                        null)) {
            while (c.moveToNext())
                result.add(
                        new IptvSourceInfo(
                                c.getLong(0),
                                c.getString(1),
                                IptvType.valueOf(c.getString(2)),
                                c.getLong(3),
                                c.getInt(4)));
        }
        return result;
    }

    long create(IptvDraft draft) {
        long[] id = new long[1];
        Transactions.run(
                db,
                () -> {
                    try (var insert =
                            db.compileStatement(
                                    "INSERT INTO iptv_sources (name, type, format)"
                                            + " VALUES (?, ?, '')")) {
                        insert.bindString(1, draft.name());
                        insert.bindString(2, draft.type().name());
                        id[0] = insert.executeInsert();
                    }
                    secrets.put(secret(id[0]), draft.access().write());
                });
        return id[0];
    }

    void rename(long id, String name) {
        db.execSQL("UPDATE iptv_sources SET name = ? WHERE id = ?", new Object[] {name, id});
    }

    /** Hides the source at once and then removes its content in blocks. */
    void remove(long id) {
        db.execSQL("UPDATE iptv_sources SET generation = -1 WHERE id = ?", new Object[] {id});
        secrets.remove(secret(id));
        IptvImport.clean(db, id);
        db.execSQL("DELETE FROM iptv_sources WHERE id = ?", new Object[] {id});
    }

    /** Null if it can no longer be decrypted, so that the user has to enter it again. */
    IptvAccess access(long id) {
        String saved = secrets.get(secret(id));
        return saved == null ? null : IptvAccess.read(saved);
    }

    void changeAccess(long id, IptvAccess access) {
        secrets.put(secret(id), access.write());
    }

    /**
     * @param text only for the first import of a pasted list, otherwise null
     */
    IptvSource open(long id, String text) throws IptvException {
        IptvAccess access = access(id);
        if (access == null) throw new IptvException(IptvException.Reason.UNAUTHORIZED);
        return switch (type(id)) {
            case M3U_ADDRESS ->
                    new M3uSource(
                            http.content(access.address(), access.headers(), M3uSource.LIMIT),
                            access.address());
            case M3U_FILE -> new M3uSource(files.apply(access.address()), "");
            case M3U_TEXT -> new M3uSource(Content.text(text == null ? "" : text), "");
        };
    }

    private IptvType type(long id) throws IptvException {
        for (IptvSourceInfo source : list()) if (source.id() == id) return source.type();
        throw new IptvException(IptvException.Reason.EMPTY);
    }

    private static String secret(long id) {
        return "iptv/" + id;
    }
}
