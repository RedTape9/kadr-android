package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.IptvException;
import dev.kadr.iptv.Names;
import dev.kadr.iptv.XtreamSource;

import java.util.*;
import java.util.function.Predicate;

/**
 * Sources, guides, own groups and everything customized, in the form backups have. Channels are not
 * included, because they are loaded again. Every method blocks.
 */
final class IptvArchive {
    /**
     * @param open may be written without protection
     * @param secrets addresses and logins; null without any
     */
    record Content(Map<String, Object> open, Map<String, Object> secrets) {}

    /** Optional numbers among an entry's customization. */
    private static final List<String> NUMBERS = List.of("number", "sort", "shift");

    private final SQLiteDatabase db;
    private final IptvSources sources;
    private final Predicate<String> readable;

    /**
     * @param readable whether a file address may be opened if a backup names it
     */
    IptvArchive(SQLiteDatabase db, IptvSources sources, Predicate<String> readable) {
        this.db = db;
        this.sources = sources;
        this.readable = readable;
    }

    // A pasted list is kept nowhere, so its source could never be filled again.
    private static boolean lasting(IptvType type) {
        return type != IptvType.M3U_TEXT;
    }

    Content save() {
        List<Object> saved = new ArrayList<>(), guides = new ArrayList<>(), lists = new ArrayList<>();
        Map<String, Object> logins = new LinkedHashMap<>(), guideLogins = new LinkedHashMap<>();
        for (IptvSourceInfo source : sources.list()) {
            if (!lasting(source.type())) continue;
            saved.add(save(source));
            IptvAccess access = sources.access(source.id());
            if (access != null) logins.put("" + source.id(), write(access, source.options()));
        }
        for (GuideInfo guide : new IptvGuides(db).list()) {
            IptvAccess access = sources.guideAccess(guide.id());
            if (access == null) continue; // comes with its source
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", guide.id());
            entry.put("source", guide.source());
            entry.put("name", guide.name());
            guides.add(entry);
            guideLogins.put("" + guide.id(), write(access, null));
        }
        ProfileArchive profiles = new ProfileArchive(db);
        for (IptvList list : new IptvLists(db).list()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", list.name());
            entry.put(
                    "items",
                    rows(
                            "SELECT source, kind, key FROM iptv_list_items WHERE list = ?"
                                    + " ORDER BY position",
                            list.id()));
            lists.add(entry);
        }
        Map<String, Object> open = new LinkedHashMap<>(), secrets = new LinkedHashMap<>();
        open.put("sources", saved);
        open.put("guides", guides);
        open.put("lists", lists);
        open.put("profiles", profiles.save());
        open.put("multi", multi());
        secrets.put("sources", logins);
        secrets.put("guides", guideLogins);
        return new Content(open, logins.isEmpty() && guideLogins.isEmpty() ? null : secrets);
    }

    private Object save(IptvSourceInfo source) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", source.id());
        entry.put("type", source.type().name());
        entry.put("name", source.name());
        entry.put("format", source.format().name());
        entry.put("enabled", source.enabled());
        // Addresses in the home network and logins of a proxy belong to the secrets.
        entry.put("options", source.options().through("", "").write());
        entry.put(
                "custom",
                rows(
                        "SELECT kind, key, favorite, hidden, name, number, sort, shift, guide,"
                                + " guide_key, main_source, main_key FROM iptv_custom"
                                + " WHERE source = ?",
                        source.id()));
        entry.put(
                "watched",
                rows("SELECT kind, key, seen FROM iptv_recent WHERE profile = " + Profiles.ACTIVE + " AND source = ?", source.id()));
        entry.put(
                "progress",
                rows(
                        "SELECT kind, key, part, position, duration, finished, updated"
                                + " FROM iptv_progress WHERE profile = "
                                + Profiles.ACTIVE
                                + " AND source = ?",
                        source.id()));
        entry.put(
                "watchlist",
                rows("SELECT kind, key, added FROM iptv_watchlist WHERE profile = " + Profiles.ACTIVE + " AND source = ?", source.id()));
        return entry;
    }

    private List<Object> rows(String query, long id) {
        return rows(db, query, "" + id);
    }

    /** Leaves out empty columns. */
    static List<Object> rows(SQLiteDatabase db, String query, String... arguments) {
        List<Object> result = new ArrayList<>();
        try (Cursor c = db.rawQuery(query, arguments)) {
            while (c.moveToNext()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 0; i < c.getColumnCount(); i++)
                    switch (c.getType(i)) {
                        case Cursor.FIELD_TYPE_NULL -> {}
                        case Cursor.FIELD_TYPE_INTEGER -> row.put(c.getColumnName(i), c.getLong(i));
                        case Cursor.FIELD_TYPE_FLOAT -> row.put(c.getColumnName(i), c.getDouble(i));
                        default -> row.put(c.getColumnName(i), c.getString(i));
                    }
                result.add(row);
            }
        }
        return result;
    }

    private static Map<String, Object> write(IptvAccess access, IptvOptions options) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("address", access.address());
        entry.put("user", access.user());
        entry.put("password", access.password());
        entry.put("headers", access.headers());
        if (options != null) {
            entry.put("proxy", options.proxy());
            entry.put("udpxy", options.udpxy());
        }
        return entry;
    }

    /** Null if it is missing or leads somewhere it must not. */
    private IptvAccess access(Object value, boolean file) {
        Map<?, ?> entry = Json.map(value);
        String address = Json.string(entry.get("address"));
        boolean allowed =
                file ? readable.test(address) : address.matches("(?i)https?://[^\\s/].*");
        if (!allowed || address.length() > 8192) return null;
        Map<String, String> headers = new LinkedHashMap<>();
        Json.map(entry.get("headers"))
                .forEach((name, text) -> headers.put(name.toString(), Json.string(text)));
        return new IptvAccess(
                address,
                Json.string(entry.get("user")),
                Json.string(entry.get("password")),
                headers);
    }

    private static IptvType type(Object value) {
        for (IptvType type : IptvType.values())
            if (type.name().equals(value) && lasting(type)) return type;
        return null;
    }

    static String text(Object value) {
        String text = Json.string(value);
        return text.length() > 2000 ? text.substring(0, 2000) : text;
    }

    static int count(Object open) {
        int count = 0;
        for (Object entry : Json.list(Json.map(open).get("sources")))
            if (type(Json.map(entry).get("type")) != null) count++;
        return count;
    }

    /**
     * @return sources that have to be loaded
     */
    List<Long> restore(Object open, Object secrets, boolean replace) {
        if (replace) clear();
        List<Long> fresh = new ArrayList<>();
        Transactions.run(db, () -> fresh.addAll(add(Json.map(open), Json.map(secrets))));
        for (IptvSourceInfo source : sources.list())
            for (IptvKind kind : IptvKind.values())
                IptvCustom.apply(db, kind, source.id(), IptvImport.generation(db, source.id()));
        IptvMerge.apply(db);
        ProfileLocks.apply(db);
        return fresh;
    }

    private List<Object> multi() {
        List<Object> result = new ArrayList<>();
        for (MultiSet set : new MultiSet.Store(db, new IptvCatalog(db)).list()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", set.name());
            entry.put("large", set.large());
            entry.put(
                    "items",
                    rows(
                            "SELECT source, 'CHANNEL' AS kind, key FROM multi_items WHERE multi = ?"
                                    + " ORDER BY position",
                            set.id()));
            result.add(entry);
        }
        return result;
    }

    private void multi(Map<?, ?> saved, Map<Long, Long> ids) {
        String name = text(saved.get("name"));
        if (name.isEmpty()) return;
        db.execSQL(
                "INSERT OR IGNORE INTO multi_sets (name, large) VALUES (?, ?)",
                new Object[] {name, Json.flag(saved.get("large")) ? 1 : 0});
        int position = 0;
        for (Object each : Json.list(saved.get("items"))) {
            Long source = ids.get(Json.number(Json.map(each).get("source")));
            Object[] entry = source == null ? null : entry(source, Json.map(each));
            if (entry != null && position < MultiLimit.MOST)
                db.execSQL(
                        "INSERT OR IGNORE INTO multi_items (multi, position, source, key)"
                                + " SELECT id, ?, ?, ? FROM multi_sets WHERE name = ?",
                        new Object[] {position++, entry[0], entry[2], name});
        }
    }

    private void clear() {
        db.execSQL("DELETE FROM multi_sets");
        IptvLists lists = new IptvLists(db);
        for (IptvList list : lists.list()) lists.delete(list.id());
        for (IptvSourceInfo source : sources.list()) sources.remove(source.id());
        for (GuideInfo guide : new IptvGuides(db).list()) sources.removeGuide(guide.id());
    }

    private List<Long> add(Map<?, ?> open, Map<?, ?> secrets) {
        List<IptvSourceInfo> present = sources.list();
        Map<Long, Long> ids = new HashMap<>(), guides = new HashMap<>();
        List<Long> fresh = new ArrayList<>();
        for (Object each : Json.list(open.get("sources"))) {
            Map<?, ?> entry = Json.map(each);
            IptvType type = type(entry.get("type"));
            if (type == null) continue;
            long id = Json.number(entry.get("id"));
            Object login = Json.map(secrets.get("sources")).get("" + id);
            IptvAccess access = access(login, type == IptvType.M3U_FILE);
            Long known = match(present, type, text(entry.get("name")), access);
            ids.put(id, known != null ? known : create(type, entry, access, Json.map(login)));
            if (known == null && access != null) fresh.add(ids.get(id));
        }
        for (Object each : Json.list(open.get("guides"))) {
            Map<?, ?> entry = Json.map(each);
            long id = Json.number(entry.get("id"));
            long source = Json.number(entry.get("source"));
            if (source == 0 || ids.containsKey(source))
                guide(
                        guides,
                        id,
                        source == 0 ? 0 : ids.get(source),
                        text(entry.get("name")),
                        Json.map(secrets.get("guides")).get("" + id));
        }
        for (Object each : Json.list(open.get("sources"))) {
            Long source = ids.get(Json.number(Json.map(each).get("id")));
            if (source == null) continue;
            for (Object row : Json.list(Json.map(each).get("custom")))
                customize(source, Json.map(row), ids, guides);
            for (Object row : Json.list(Json.map(each).get("watched"))) watched(source, Json.map(row));
            for (Object row : Json.list(Json.map(each).get("progress")))
                progress(source, Json.map(row));
            for (Object row : Json.list(Json.map(each).get("watchlist")))
                watchlist(source, Json.map(row));
        }
        for (Object each : Json.list(open.get("lists"))) list(Json.map(each), ids);
        for (Object each : Json.list(open.get("multi"))) multi(Json.map(each), ids);
        new ProfileArchive(db).restore(Json.list(open.get("profiles")), ids);
        return fresh;
    }

    /** The same source if it is already there. Without login only the name can tell. */
    private Long match(
            List<IptvSourceInfo> present, IptvType type, String name, IptvAccess access) {
        for (IptvSourceInfo source : present) {
            if (source.type() != type) continue;
            IptvAccess own = access == null ? null : sources.access(source.id());
            boolean same =
                    own == null
                            ? source.name().equals(name)
                            : own.address().equals(access.address())
                                    && own.user().equals(access.user());
            if (same) return source.id();
        }
        return null;
    }

    private long create(IptvType type, Map<?, ?> entry, IptvAccess access, Map<?, ?> login) {
        XtreamSource.Format format = XtreamSource.Format.TS;
        for (XtreamSource.Format each : XtreamSource.Format.values())
            if (each.name().equals(entry.get("format"))) format = each;
        IptvDraft draft =
                new IptvDraft(
                        type,
                        text(entry.get("name")),
                        access == null ? new IptvAccess("") : access,
                        null,
                        format);
        long id = sources.create(draft);
        sources.enable(id, Json.flag(entry.get("enabled")));
        sources.changeOptions(
                id,
                IptvOptions.read(text(entry.get("options")))
                        .through(text(login.get("udpxy")), text(login.get("proxy"))));
        if (access == null) {
            // Shown until the login is entered again.
            sources.forgetAccess(id);
            sources.attempted(
                    id, System.currentTimeMillis(), IptvException.Reason.UNAUTHORIZED);
        }
        return id;
    }

    private void guide(Map<Long, Long> guides, long id, long source, String name, Object login) {
        for (GuideInfo guide : new IptvGuides(db).list())
            if (guide.source() == source && guide.name().equals(name)) {
                guides.put(id, guide.id());
                return;
            }
        IptvAccess access = access(login, Json.string(Json.map(login).get("address")).startsWith("content:"));
        if (access != null) guides.put(id, sources.createGuide(name, access, source));
    }

    static Object[] entry(long source, Map<?, ?> row) {
        for (IptvKind kind : IptvKind.values())
            if (kind.name().equals(row.get("kind")) && !Json.string(row.get("key")).isEmpty())
                return new Object[] {source, kind.name(), text(row.get("key"))};
        return null;
    }

    /** What was customized here meanwhile stays, except that favourites are added. */
    private void customize(
            long source, Map<?, ?> row, Map<Long, Long> ids, Map<Long, Long> guides) {
        Object[] entry = entry(source, row);
        if (entry == null) return;
        String which = " WHERE source = ? AND kind = ? AND key = ?";
        long before = rows("iptv_custom", which, entry);
        db.execSQL("INSERT OR IGNORE INTO iptv_custom (source, kind, key) VALUES (?, ?, ?)", entry);
        if (Json.number(row.get("favorite")) != 0) {
            set("favorite", 1, which, entry);
            Profiles.favorite(db, entry, true);
        }
        if (before > 0) return;
        if (Json.number(row.get("hidden")) != 0) set("hidden", 1, which, entry);
        for (String column : NUMBERS)
            if (row.get(column) instanceof Number number) set(column, number, which, entry);
        if (row.get("name") instanceof String name) {
            set("name", text(name), which, entry);
            set("search", Names.search(text(name)), which, entry);
        }
        Long guide = guides.get(Json.number(row.get("guide")));
        if (guide != null) {
            set("guide", guide, which, entry);
            set("guide_key", text(row.get("guide_key")), which, entry);
        }
        Long main = ids.get(Json.number(row.get("main_source")));
        if (main != null && row.get("main_key") instanceof String key) {
            set("main_source", main, which, entry);
            set("main_key", text(key), which, entry);
        }
    }

    private long rows(String table, String which, Object[] entry) {
        String[] arguments = new String[entry.length];
        for (int i = 0; i < entry.length; i++) arguments[i] = entry[i].toString();
        return android.database.DatabaseUtils.longForQuery(
                db, "SELECT count(*) FROM " + table + which, arguments);
    }

    private void set(String column, Object value, String which, Object[] entry) {
        db.execSQL(
                "UPDATE iptv_custom SET " + column + " = ?" + which,
                new Object[] {value, entry[0], entry[1], entry[2]});
    }

    private void watched(long source, Map<?, ?> row) {
        Object[] entry = entry(source, row);
        if (entry != null)
            db.execSQL(
                    "INSERT OR IGNORE INTO iptv_recent (profile, source, kind, key, seen)"
                            + " VALUES ("
                            + Profiles.ACTIVE
                            + ", ?, ?, ?, ?)",
                    new Object[] {entry[0], entry[1], entry[2], Json.number(row.get("seen"))});
    }

    /** What was watched here meanwhile stays. */
    private void progress(long source, Map<?, ?> row) {
        Object[] entry = entry(source, row);
        if (entry != null)
            db.execSQL(
                    "INSERT OR IGNORE INTO iptv_progress (profile, source, kind, key, part,"
                            + " position, duration, finished, updated) VALUES ("
                            + Profiles.ACTIVE
                            + ", ?, ?, ?, ?, ?, ?, ?, ?)",
                    new Object[] {
                        entry[0],
                        entry[1],
                        entry[2],
                        text(row.get("part")),
                        Json.number(row.get("position")),
                        Json.number(row.get("duration")),
                        Json.number(row.get("finished")) != 0 ? 1 : 0,
                        Json.number(row.get("updated"))
                    });
    }

    private void watchlist(long source, Map<?, ?> row) {
        Object[] entry = entry(source, row);
        if (entry != null)
            db.execSQL(
                    "INSERT OR IGNORE INTO iptv_watchlist (profile, source, kind, key, added)"
                            + " VALUES ("
                            + Profiles.ACTIVE
                            + ", ?, ?, ?, ?)",
                    new Object[] {entry[0], entry[1], entry[2], Json.number(row.get("added"))});
    }

    private void list(Map<?, ?> saved, Map<Long, Long> ids) {
        String name = text(saved.get("name"));
        if (name.isEmpty()) return;
        IptvLists lists = new IptvLists(db);
        long id = 0;
        for (IptvList list : lists.list()) if (list.name().equals(name)) id = list.id();
        if (id == 0) id = lists.create(name);
        for (Object each : Json.list(saved.get("items"))) {
            Map<?, ?> row = Json.map(each);
            Long source = ids.get(Json.number(row.get("source")));
            Object[] entry = source == null ? null : entry(source, row);
            if (entry != null)
                db.execSQL(
                        "INSERT OR IGNORE INTO iptv_list_items (list, source, kind, key, position)"
                                + " SELECT ?1, ?2, ?3, ?4, coalesce(MAX(position), 0) + 1"
                                + " FROM iptv_list_items WHERE list = ?1",
                        new Object[] {id, entry[0], entry[1], entry[2]});
        }
    }
}
