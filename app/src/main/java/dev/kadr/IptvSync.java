package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.*;

import java.util.*;

/**
 * Sources that can be reached from every device, with everything the user has customized and how
 * far films were watched. Channels are loaded again by each device. Every method blocks.
 *
 * <p>Numbers of sources differ between devices, so a source is named after its access. Favourites
 * and progress are those of the first profile, no matter which one is active.
 */
final class IptvSync implements SyncPart {
    interface Listener {
        /** Its import must not go on. */
        void removing(long source);

        /**
         * @param sources that have to be loaded
         */
        void applied(List<Long> sources);
    }

    private static final String SOURCE = "source", CUSTOM = "channel", GROUP = "group",
            WATCH = "watch", SEEN = "seen";
    private static final int LONGEST = 8192, MOST = 100_000;
    private final SQLiteDatabase db;
    private final IptvSources sources;
    private final Listener listener;
    private final Map<Long, String> names = new HashMap<>();
    private final Map<String, Long> ids = new HashMap<>();

    IptvSync(SQLiteDatabase db, IptvSources sources, Listener listener) {
        this.db = db;
        this.sources = sources;
        this.listener = listener;
    }

    private static boolean shared(IptvType type) {
        return type != IptvType.M3U_FILE && type != IptvType.M3U_TEXT;
    }

    private static String name(IptvType type, IptvAccess access) {
        return SyncItem.hash(
                String.join("\n", type.name(), access.address(), access.user()));
    }

    @Override
    public Set<String> types() {
        return Set.of(SOURCE, CUSTOM, GROUP, WATCH, SEEN);
    }

    @Override
    public Content collect() {
        List<SyncItem> items = new ArrayList<>();
        names.clear();
        ids.clear();
        boolean complete = true;
        for (IptvSourceInfo source : sources.list()) {
            if (!shared(source.type())) continue;
            IptvAccess access = sources.access(source.id());
            if (access == null) {
                // Waits for its login to be entered again.
                complete = false;
                continue;
            }
            String name = name(source.type(), access);
            if (ids.putIfAbsent(name, source.id()) != null) continue; // the same one twice
            names.put(source.id(), name);
            items.add(new SyncItem(SOURCE, name, write(source, access)));
        }
        for (var source : names.entrySet()) {
            custom(source.getKey(), source.getValue(), items);
            watched(source.getKey(), source.getValue(), items);
        }
        groups(items);
        return new Content(items, complete);
    }

    private static Object write(IptvSourceInfo source, IptvAccess access) {
        Map<String, Object> data = new TreeMap<>();
        data.put("type", source.type().name());
        data.put("name", source.name());
        data.put("format", source.format().name());
        data.put("enabled", source.enabled());
        data.put("options", Json.read(source.options().write()));
        data.put("address", access.address());
        data.put("user", access.user());
        data.put("password", access.password());
        data.put("headers", new TreeMap<>(access.headers()));
        return data;
    }

    private static String id(String source, String kind, String key) {
        return source + "/" + kind + "/" + key;
    }

    private void custom(long source, String name, List<SyncItem> items) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT kind, key, EXISTS (SELECT 1 FROM iptv_favorites f WHERE f.profile = "
                                + Profiles.SHARED
                                + " AND f.source = c.source AND f.kind = c.kind AND f.key = c.key),"
                                + " hidden, name, number, sort, shift,"
                                + " main_source, main_key FROM iptv_custom c WHERE source = ?",
                        new String[] {"" + source})) {
            while (c.moveToNext()) {
                Map<String, Object> data = new TreeMap<>();
                if (c.getInt(2) != 0) data.put("favorite", true);
                if (c.getInt(3) != 0) data.put("hidden", true);
                if (!c.isNull(4)) data.put("name", c.getString(4));
                if (!c.isNull(5)) data.put("number", c.getLong(5));
                if (!c.isNull(6)) data.put("sort", c.getDouble(6));
                if (!c.isNull(7)) data.put("shift", c.getLong(7));
                String main = c.isNull(8) ? null : names.get(c.getLong(8));
                if (main != null && !c.isNull(9))
                    data.put("main", Arrays.asList(main, c.getString(9)));
                // An own guide belongs to this device, so a row can be empty here.
                if (data.isEmpty()) continue;
                data.put("entry", Arrays.asList(name, c.getString(0), c.getString(1)));
                items.add(new SyncItem(CUSTOM, id(name, c.getString(0), c.getString(1)), data));
            }
        }
    }

    private void watched(long source, String name, List<SyncItem> items) {
        String[] which = {"" + source};
        try (Cursor c =
                db.rawQuery("SELECT kind, key, added FROM iptv_watchlist WHERE source = ? AND profile = "
                                + Profiles.SHARED,
                        which)) {
            while (c.moveToNext())
                items.add(
                        new SyncItem(
                                WATCH,
                                id(name, c.getString(0), c.getString(1)),
                                Arrays.asList(name, c.getString(0), c.getString(1)),
                                c.getLong(2)));
        }
        try (Cursor c =
                db.rawQuery(
                        "SELECT kind, key, part, position, duration, finished, updated"
                                + " FROM iptv_progress WHERE source = ? AND profile = "
                                + Profiles.SHARED,
                        which)) {
            while (c.moveToNext())
                items.add(
                        new SyncItem(
                                SEEN,
                                id(name, c.getString(0), c.getString(1)) + "\n" + c.getString(2),
                                Arrays.asList(
                                        name,
                                        c.getString(0),
                                        c.getString(1),
                                        c.getString(2),
                                        c.getLong(3),
                                        c.getLong(4),
                                        c.getInt(5) != 0),
                                c.getLong(6)));
        }
    }

    private void groups(List<SyncItem> items) {
        Set<String> known = new HashSet<>();
        for (IptvList list : new IptvLists(db).list()) {
            if (!known.add(list.name())) continue;
            List<Object> entries = new ArrayList<>();
            try (Cursor c =
                    db.rawQuery(
                            "SELECT source, kind, key FROM iptv_list_items WHERE list = ?"
                                    + " ORDER BY position",
                            new String[] {"" + list.id()})) {
                while (c.moveToNext())
                    if (names.containsKey(c.getLong(0)))
                        entries.add(
                                Arrays.asList(
                                        names.get(c.getLong(0)), c.getString(1), c.getString(2)));
            }
            items.add(new SyncItem(GROUP, list.name(), entries));
        }
    }

    @Override
    public void apply(List<SyncItem> changed, List<SyncItem> removed) {
        List<Long> fresh = new ArrayList<>();
        for (SyncItem item : changed) if (item.type().equals(SOURCE)) source(item, fresh);
        Transactions.run(
                db,
                () -> {
                    for (SyncItem item : removed) remove(item);
                    for (SyncItem item : changed) change(item);
                    Profiles.favorites(db);
                });
        for (SyncItem item : removed) {
            Long source = item.type().equals(SOURCE) ? ids.remove(item.id()) : null;
            if (source == null) continue;
            names.remove(source);
            listener.removing(source);
            sources.remove(source);
        }
        for (long source : names.keySet())
            for (IptvKind kind : IptvKind.values())
                IptvCustom.apply(db, kind, source, IptvImport.generation(db, source));
        IptvMerge.apply(db);
        ProfileLocks.apply(db);
        listener.applied(fresh);
    }

    private void source(SyncItem item, List<Long> fresh) {
        Map<?, ?> data = Json.map(item.data());
        IptvType type = null;
        for (IptvType each : IptvType.values())
            if (shared(each) && each.name().equals(data.get("type"))) type = each;
        String address = Json.string(data.get("address"));
        if (type == null || address.length() > LONGEST || !address.matches("(?i)https?://[^\\s/].*"))
            return;
        Map<String, String> headers = new LinkedHashMap<>();
        Json.map(data.get("headers"))
                .forEach((name, value) -> headers.put(name.toString(), Json.string(value)));
        IptvAccess access =
                new IptvAccess(
                        address,
                        Json.string(data.get("user")),
                        Json.string(data.get("password")),
                        headers);
        if (!name(type, access).equals(item.id())) return;
        XtreamSource.Format format = XtreamSource.Format.TS;
        for (XtreamSource.Format each : XtreamSource.Format.values())
            if (each.name().equals(data.get("format"))) format = each;
        String name = text(data.get("name"));
        Long id = ids.get(item.id());
        if (id == null) {
            id = sources.create(new IptvDraft(type, name, access, null, format));
            ids.put(item.id(), id);
            names.put(id, item.id());
            fresh.add(id);
        } else {
            sources.rename(id, name);
            sources.changeFormat(id, format);
            if (!access.equals(sources.access(id))) {
                sources.changeAccess(id, access);
                fresh.add(id);
            }
        }
        sources.enable(id, Json.flag(data.get("enabled")));
        sources.changeOptions(id, IptvOptions.read(Json.write(data.get("options"))));
    }

    private static String text(Object value) {
        String text = Json.string(value);
        return text.length() > 2000 ? text.substring(0, 2000) : text;
    }

    /** Source, kind and key on this device, or null if there is no such source here. */
    private Object[] entry(List<?> name) {
        if (name.size() < 3) return null;
        Long source = ids.get(Json.string(name.get(0)));
        String key = Json.string(name.get(2));
        if (source == null || key.isEmpty() || key.length() > LONGEST) return null;
        for (IptvKind kind : IptvKind.values())
            if (kind.name().equals(name.get(1))) return new Object[] {source, kind.name(), key};
        return null;
    }

    private void change(SyncItem item) {
        List<?> data = Json.list(item.data());
        switch (item.type()) {
            case CUSTOM -> custom(Json.map(item.data()));
            case WATCH -> {
                Object[] entry = entry(data);
                if (entry != null)
                    db.execSQL(
                            "INSERT OR IGNORE INTO iptv_watchlist (profile, source, kind, key,"
                                    + " added) VALUES ("
                                    + Profiles.SHARED
                                    + ", ?, ?, ?, ?)",
                            with(entry, item.time()));
            }
            case SEEN -> {
                Object[] entry = entry(data);
                if (entry != null && data.size() == 7)
                    db.execSQL(
                            "INSERT OR REPLACE INTO iptv_progress (profile, source, kind, key,"
                                    + " part, position, duration, finished, updated) VALUES ("
                                    + Profiles.SHARED
                                    + ", ?, ?, ?, ?, ?, ?, ?, ?)",
                            with(
                                    entry,
                                    text(data.get(3)),
                                    Math.max(0, Json.number(data.get(4))),
                                    Math.max(0, Json.number(data.get(5))),
                                    Json.flag(data.get(6)) ? 1 : 0,
                                    item.time()));
            }
            case GROUP -> group(item.id(), data);
            default -> {}
        }
    }

    private static Object[] with(Object[] entry, Object... more) {
        Object[] result = Arrays.copyOf(entry, entry.length + more.length);
        System.arraycopy(more, 0, result, entry.length, more.length);
        return result;
    }

    private void custom(Map<?, ?> data) {
        Object[] entry = entry(Json.list(data.get("entry")));
        if (entry == null) return;
        String name = data.get("name") instanceof String own && !own.isEmpty() ? text(own) : null;
        Object[] main = null;
        List<?> other = Json.list(data.get("main"));
        if (other.size() == 2)
            main = entry(Arrays.asList(other.get(0), IptvKind.CHANNEL.name(), other.get(1)));
        db.execSQL("INSERT OR IGNORE INTO iptv_custom (source, kind, key) VALUES (?, ?, ?)", entry);
        Profiles.favorite(db, Profiles.SHARED, entry, Json.flag(data.get("favorite")));
        write(
                entry,
                Json.flag(data.get("hidden")) ? 1 : 0,
                name,
                name == null ? null : Names.search(name),
                number(data.get("number")),
                number(data.get("sort")),
                number(data.get("shift")),
                main == null ? null : main[0],
                main == null ? null : main[2]);
    }

    private static Object number(Object value) {
        return value instanceof Number ? value : null;
    }

    /** Leaves the guide of the entry alone. */
    private void write(Object[] entry, Object... values) {
        Object[] arguments = Arrays.copyOf(values, values.length + entry.length);
        System.arraycopy(entry, 0, arguments, values.length, entry.length);
        db.execSQL(
                "UPDATE iptv_custom SET hidden = ?, name = ?, search = ?, number = ?,"
                        + " sort = ?, shift = ?, main_source = ?, main_key = ?"
                        + " WHERE source = ? AND kind = ? AND key = ?",
                arguments);
    }

    private void remove(SyncItem item) {
        List<?> data = Json.list(item.data());
        switch (item.type()) {
            case CUSTOM -> {
                Object[] entry = entry(Json.list(Json.map(item.data()).get("entry")));
                if (entry == null) return;
                Profiles.favorite(db, Profiles.SHARED, entry, false);
                write(entry, 0, null, null, null, null, null, null, null);
            }
            case WATCH -> {
                Object[] entry = entry(data);
                if (entry != null)
                    db.execSQL(
                            "DELETE FROM iptv_watchlist WHERE profile = "
                                    + Profiles.SHARED
                                    + " AND source = ? AND kind = ? AND key = ?",
                            entry);
            }
            case SEEN -> {
                Object[] entry = entry(data);
                if (entry != null && data.size() == 7)
                    db.execSQL(
                            "DELETE FROM iptv_progress WHERE profile = "
                                    + Profiles.SHARED
                                    + " AND source = ? AND kind = ? AND key = ?"
                                    + " AND part = ?",
                            with(entry, text(data.get(3))));
            }
            case GROUP -> {
                IptvLists lists = new IptvLists(db);
                for (IptvList list : lists.list())
                    if (list.name().equals(item.id())) lists.delete(list.id());
            }
            default -> {}
        }
    }

    /** Entries of sources that only exist here stay behind the others. */
    private void group(String name, List<?> entries) {
        if (name.trim().isEmpty() || name.length() > 2000) return;
        IptvLists lists = new IptvLists(db);
        long id = 0;
        for (IptvList list : lists.list()) if (id == 0 && list.name().equals(name)) id = list.id();
        if (id == 0) id = lists.create(name);
        for (long source : names.keySet())
            db.execSQL(
                    "DELETE FROM iptv_list_items WHERE list = ? AND source = ?",
                    new Object[] {id, source});
        db.execSQL(
                "UPDATE iptv_list_items SET position = position + ? WHERE list = ?",
                new Object[] {MOST, id});
        double place = 1;
        for (Object each : entries) {
            Object[] entry = entry(Json.list(each));
            if (entry == null || place > MOST) continue;
            db.execSQL(
                    "INSERT OR IGNORE INTO iptv_list_items (source, kind, key, list, position)"
                            + " VALUES (?, ?, ?, ?, ?)",
                    with(entry, id, place++));
        }
    }
}
