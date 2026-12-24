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
                        "SELECT id, name, type, updated, skipped, format, status, expires,"
                                + " connections, used FROM iptv_sources"
                                + " WHERE generation >= 0 ORDER BY id",
                        null)) {
            while (c.moveToNext())
                result.add(
                        new IptvSourceInfo(
                                c.getLong(0),
                                c.getString(1),
                                IptvType.valueOf(c.getString(2)),
                                c.getLong(3),
                                c.getInt(4),
                                XtreamSource.Format.valueOf(c.getString(5)),
                                c.isNull(6)
                                        ? null
                                        : new Account(
                                                c.getString(6),
                                                c.getLong(7),
                                                c.getInt(8),
                                                c.getInt(9))));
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
                                            + " VALUES (?, ?, ?)")) {
                        insert.bindString(1, draft.name());
                        insert.bindString(2, draft.type().name());
                        insert.bindString(3, draft.format().name());
                        id[0] = insert.executeInsert();
                    }
                    secrets.put(secret(id[0]), draft.access().write());
                });
        return id[0];
    }

    void rename(long id, String name) {
        db.execSQL("UPDATE iptv_sources SET name = ? WHERE id = ?", new Object[] {name, id});
    }

    /** Applies from the next playback on. */
    void changeFormat(long id, XtreamSource.Format format) {
        db.execSQL(
                "UPDATE iptv_sources SET format = ? WHERE id = ?",
                new Object[] {format.name(), id});
    }

    void save(long id, Account account) {
        db.execSQL(
                "UPDATE iptv_sources SET status = ?, expires = ?, connections = ?, used = ?"
                        + " WHERE id = ?",
                new Object[] {
                    account.status(), account.expires(), account.connections(), account.used(), id
                });
    }

    /** Hides the source at once and then removes its content in blocks. */
    void remove(long id) {
        db.execSQL("UPDATE iptv_sources SET generation = -1 WHERE id = ?", new Object[] {id});
        secrets.remove(secret(id));
        db.execSQL("UPDATE guides SET generation = -1 WHERE source = ?", new Object[] {id});
        cleanGuides();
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
        IptvSourceInfo source = find(id);
        return switch (source.type()) {
            case M3U_ADDRESS ->
                    new M3uSource(
                            http.content(access.address(), access.headers(), M3uSource.LIMIT),
                            access.address());
            case M3U_FILE -> new M3uSource(files.apply(access.address()), "");
            case M3U_TEXT -> new M3uSource(Content.text(text == null ? "" : text), "");
            case XTREAM ->
                    new XtreamSource(
                            http,
                            new XtreamAccess(access.address(), access.user(), access.password()),
                            access.headers(),
                            source.format());
        };
    }

    /** Adds a programme guide for the channels of all sources. */
    long createGuide(String name, IptvAccess access) {
        long[] id = new long[1];
        Transactions.run(
                db,
                () -> {
                    try (var insert =
                            db.compileStatement(
                                    "INSERT INTO guides (name, address, priority) SELECT ?, '',"
                                            + " coalesce(MIN(priority), 0) - 1 FROM guides")) {
                        insert.bindString(1, name);
                        id[0] = insert.executeInsert();
                    }
                    secrets.put(guideSecret(id[0]), access.write());
                });
        return id[0];
    }

    /**
     * @param language preferred one for titles and descriptions
     */
    XmltvGuide openGuide(long id, String language) throws IptvException {
        IptvAccess access;
        try (Cursor c =
                db.rawQuery(
                        "SELECT source, address FROM guides WHERE id = ? AND generation >= 0",
                        new String[] {"" + id})) {
            if (!c.moveToFirst()) throw new IptvException(IptvException.Reason.EMPTY);
            if (c.isNull(0)) {
                String saved = secrets.get(guideSecret(id));
                if (saved == null) throw new IptvException(IptvException.Reason.UNAUTHORIZED);
                access = IptvAccess.read(saved);
            } else {
                Stream address = open(c.getLong(0), null).resolve(new Stream(c.getString(1)));
                access =
                        new IptvAccess(address.address(), "", "", access(c.getLong(0)).headers());
            }
        }
        Content content =
                access.address().startsWith("content:")
                        ? files.apply(access.address())
                        : http.content(access.address(), access.headers(), XmltvGuide.LIMIT);
        return new XmltvGuide(content, language);
    }

    void removeGuide(long id) {
        db.execSQL("UPDATE guides SET generation = -1 WHERE id = ?", new Object[] {id});
        secrets.remove(guideSecret(id));
        cleanGuides();
    }

    /** Removes the content of guides that were given up. */
    void cleanGuides() {
        List<Long> gone = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT id FROM guides WHERE generation < 0", null)) {
            while (c.moveToNext()) gone.add(c.getLong(0));
        }
        for (long id : gone) {
            GuideImport.clean(db, id);
            db.execSQL("DELETE FROM guides WHERE id = ?", new Object[] {id});
        }
    }

    private static String guideSecret(long id) {
        return "guide/" + id;
    }

    private IptvSourceInfo find(long id) throws IptvException {
        for (IptvSourceInfo source : list()) if (source.id() == id) return source;
        throw new IptvException(IptvException.Reason.EMPTY);
    }

    private static String secret(long id) {
        return "iptv/" + id;
    }
}
