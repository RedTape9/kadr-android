package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/**
 * Profiles in backups. What the active one has watched and marked is part of the sources, in the
 * form that older versions know; here are the others and what is locked for each.
 */
final class ProfileArchive {
    /** Tables with one row for each entry, and what they tell about it. */
    private static final Map<String, List<String>> TABLES = new LinkedHashMap<>();

    static {
        TABLES.put("iptv_locks", List.of("locked"));
        TABLES.put("iptv_favorites", List.of());
        TABLES.put("iptv_recent", List.of("seen"));
        TABLES.put("iptv_watchlist", List.of("added"));
        TABLES.put(
                "iptv_progress", List.of("part", "position", "duration", "finished", "updated"));
    }

    private final SQLiteDatabase db;
    private final Profiles profiles;

    ProfileArchive(SQLiteDatabase db) {
        this.db = db;
        profiles = new Profiles(db);
    }

    List<Object> save() {
        List<Object> result = new ArrayList<>();
        for (Profile profile : profiles.list()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", profile.name());
            entry.put("active", profile.active());
            entry.put("age", profile.age());
            entry.put("words", profile.words());
            entry.put("listed", profile.listed());
            entry.put("settings", profile.settings());
            TABLES.forEach(
                    (table, columns) -> {
                        if (profile.active() && !table.equals("iptv_locks")) return;
                        entry.put(
                                name(table),
                                IptvArchive.rows(
                                        db,
                                        "SELECT source, kind, key"
                                                + (columns.isEmpty()
                                                        ? ""
                                                        : ", " + String.join(", ", columns))
                                                + " FROM "
                                                + table
                                                + " WHERE profile = ?",
                                        "" + profile.id()));
                    });
            result.add(entry);
        }
        return result;
    }

    private static String name(String table) {
        return table.substring("iptv_".length());
    }

    /**
     * Adds what is missing here. The profile that was active belongs to the active one, like its
     * part of the sources.
     *
     * @param sources ids here by those in the backup
     */
    void restore(List<?> saved, Map<Long, Long> sources) {
        for (Object each : saved) {
            Map<?, ?> entry = Json.map(each);
            Profile profile = profile(entry);
            // Rules that exist here were made for this device.
            if (!profile.restricted())
                profiles.change(
                        profile.with(
                                (int) Math.max(0, Math.min(21, Json.number(entry.get("age")))),
                                words(entry),
                                Json.flag(entry.get("listed")),
                                Json.flag(entry.get("settings"))));
            TABLES.forEach(
                    (table, columns) -> {
                        for (Object row : Json.list(entry.get(name(table))))
                            add(table, columns, profile.id(), Json.map(row), sources);
                    });
        }
    }

    private static String words(Map<?, ?> entry) {
        String words = IptvArchive.text(entry.get("words"));
        return words.substring(0, Math.min(words.length(), Profile.LONGEST_WORDS));
    }

    private Profile profile(Map<?, ?> entry) {
        if (Json.flag(entry.get("active"))) {
            Profile active = profiles.active();
            String name = IptvArchive.text(entry.get("name"));
            if (active.name().isEmpty() && !name.isEmpty()) profiles.rename(active.id(), name);
            return active;
        }
        String name = IptvArchive.text(entry.get("name"));
        for (Profile each : profiles.list())
            if (!each.active() && each.name().equals(name)) return each;
        long id = profiles.create(name);
        for (Profile each : profiles.list()) if (each.id() == id) return each;
        throw new IllegalStateException();
    }

    private void add(
            String table,
            List<String> columns,
            long profile,
            Map<?, ?> row,
            Map<Long, Long> sources) {
        Long source = sources.get(Json.number(row.get("source")));
        Object[] entry = source == null ? null : IptvArchive.entry(source, row);
        if (entry == null) return;
        List<Object> values = new ArrayList<>(List.of(profile));
        values.addAll(Arrays.asList(entry));
        for (String column : columns)
            values.add(
                    column.equals("part")
                            ? IptvArchive.text(row.get(column))
                            : (Object) Json.number(row.get(column)));
        db.execSQL(
                "INSERT OR IGNORE INTO "
                        + table
                        + " (profile, source, kind, key"
                        + (columns.isEmpty() ? "" : ", " + String.join(", ", columns))
                        + ") VALUES (?"
                        + ", ?".repeat(values.size() - 1)
                        + ")",
                values.toArray());
    }
}
