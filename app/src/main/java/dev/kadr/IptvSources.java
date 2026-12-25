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
    private final Map<Long, Portal> portals;

    /** A session at a portal; it only fits the access it was opened with. */
    record Portal(IptvAccess access, StalkerSession session) {}

    /**
     * @param files opens content:// addresses
     * @param portals open sessions by source
     */
    IptvSources(
            SQLiteDatabase db,
            SecretStore secrets,
            Http http,
            Function<String, Content> files,
            Map<Long, Portal> portals) {
        this.portals = portals;
        this.db = db;
        this.secrets = secrets;
        this.http = http;
        this.files = files;
    }

    List<IptvSourceInfo> list() {
        return list(db);
    }

    static List<IptvSourceInfo> list(SQLiteDatabase db) {
        List<IptvSourceInfo> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, name, type, updated, skipped, format, status, expires,"
                                + " connections, used, enabled, attempted, failure, options"
                                + " FROM iptv_sources WHERE generation >= 0"
                                + " ORDER BY position, id",
                        null)) {
            while (c.moveToNext())
                result.add(
                        new IptvSourceInfo(
                                c.getLong(0),
                                c.getString(1),
                                IptvType.valueOf(c.getString(2)),
                                c.getInt(10) != 0,
                                c.getLong(3),
                                c.getLong(11),
                                c.isNull(12)
                                        ? null
                                        : IptvException.Reason.valueOf(c.getString(12)),
                                c.getInt(4),
                                XtreamSource.Format.valueOf(c.getString(5)),
                                c.isNull(6)
                                        ? null
                                        : new Account(
                                                c.getString(6),
                                                c.getLong(7),
                                                c.getInt(8),
                                                c.getInt(9)),
                                IptvOptions.read(c.getString(13))));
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
                                    "INSERT INTO iptv_sources (name, type, format, position)"
                                            + " SELECT ?, ?, ?, coalesce(MAX(position), 0) + 1"
                                            + " FROM iptv_sources")) {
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

    void enable(long id, boolean enabled) {
        db.execSQL(
                "UPDATE iptv_sources SET enabled = ? WHERE id = ?",
                new Object[] {enabled ? 1 : 0, id});
    }

    void changeOptions(long id, IptvOptions options) {
        db.execSQL(
                "UPDATE iptv_sources SET options = ? WHERE id = ?",
                new Object[] {options.write(), id});
    }

    /** In the order in which their content is shown. */
    void reorder(List<Long> ids) {
        Transactions.run(
                db,
                () -> {
                    for (int i = 0; i < ids.size(); i++)
                        db.execSQL(
                                "UPDATE iptv_sources SET position = ? WHERE id = ?",
                                new Object[] {i, ids.get(i)});
                });
    }

    /**
     * @param failure null after a success
     */
    void attempted(long id, long now, IptvException.Reason failure) {
        db.execSQL(
                "UPDATE iptv_sources SET attempted = ?, failure = ? WHERE id = ?",
                new Object[] {now, failure == null ? null : failure.name(), id});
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
        for (GuideInfo guide : new IptvGuides(db).list())
            if (guide.source() == id) secrets.remove(guideSecret(guide.id()));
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

    void forgetAccess(long id) {
        secrets.remove(secret(id));
    }

    /** Null for a guide that a source has named, or if it cannot be decrypted. */
    IptvAccess guideAccess(long id) {
        String saved = secrets.get(guideSecret(id));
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
        Http http = http(source.options());
        return switch (source.type()) {
            case M3U_ADDRESS ->
                    new M3uSource(http, access.address(), access.headers());
            case M3U_FILE -> new M3uSource(files.apply(access.address()), "");
            case M3U_TEXT ->
                    new M3uSource(
                            text != null || access.address().isEmpty()
                                    ? Content.text(text == null ? "" : text)
                                    : files.apply(access.address()),
                            "");
            case XTREAM ->
                    new XtreamSource(
                            http,
                            new XtreamAccess(access.address(), access.user(), access.password()),
                            access.headers(),
                            source.format());
            case PORTAL -> new StalkerSource(portal(id, access, http));
            case ENIGMA2 ->
                    new Enigma2Source(
                            http,
                            access.address(),
                            access.user(),
                            access.password(),
                            access.headers());
            case TVHEADEND ->
                    new TvheadendSource(
                            http,
                            access.address(),
                            access.user(),
                            access.password(),
                            access.headers());
            case HDHOMERUN ->
                    new M3uSource(http, access.address() + "/lineup.json", access.headers());
            case FRITZBOX -> new FritzBoxSource(http, access.address(), access.headers());
        };
    }

    private StalkerSession portal(long id, IptvAccess access, Http http) throws IptvException {
        Portal known = portals.get(id);
        if (known == null || !known.access().equals(access)) {
            StalkerAccess login = StalkerAccess.of(access.address(), access.user());
            known = new Portal(access, new StalkerSession(http, login, access.headers()));
            portals.put(id, known);
        }
        return known.session();
    }

    private Http http(IptvOptions options) throws IptvException {
        return http.patience(options.timeout() * 1000).through(options.proxy());
    }

    /**
     * Adds a programme guide.
     *
     * @param source whose channels it is limited to, or 0 for all sources
     */
    long createGuide(String name, IptvAccess access, long source) {
        long[] id = new long[1];
        Transactions.run(
                db,
                () -> {
                    try (var insert =
                            db.compileStatement(
                                    "INSERT INTO guides (name, source, address, priority)"
                                            + " SELECT ?, nullif(?, 0), '', coalesce(MIN(priority),"
                                            + " 0) - 1 FROM guides")) {
                        insert.bindString(1, name);
                        insert.bindLong(2, source);
                        id[0] = insert.executeInsert();
                    }
                    secrets.put(guideSecret(id[0]), access.write());
                });
        return id[0];
    }

    /**
     * @param language preferred one for titles and descriptions
     */
    Guide openGuide(long id, String language) throws IptvException {
        IptvAccess access;
        Http http = this.http;
        try (Cursor c =
                db.rawQuery(
                        "SELECT source, address FROM guides WHERE id = ? AND generation >= 0",
                        new String[] {"" + id})) {
            if (!c.moveToFirst()) throw new IptvException(IptvException.Reason.EMPTY);
            if (!c.isNull(0)) http = http(find(c.getLong(0)).options());
            if (c.getString(1).isEmpty()) {
                String saved = secrets.get(guideSecret(id));
                if (saved == null) throw new IptvException(IptvException.Reason.UNAUTHORIZED);
                access = IptvAccess.read(saved);
            } else {
                IptvSource source = open(c.getLong(0), null);
                Guide own = source.guide(c.getString(1));
                if (own != null) return own;
                Stream address = source.resolve(new Stream(c.getString(1)));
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

    IptvSourceInfo find(long id) throws IptvException {
        for (IptvSourceInfo source : list()) if (source.id() == id) return source;
        throw new IptvException(IptvException.Reason.EMPTY);
    }

    private static String secret(long id) {
        return "iptv/" + id;
    }
}
