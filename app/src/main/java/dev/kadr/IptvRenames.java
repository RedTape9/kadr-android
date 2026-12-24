package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/**
 * Finds channels the user has customized and the provider has renamed since. They are recognized
 * by an identifier or address that belongs to exactly one channel before and after the update.
 */
final class IptvRenames {
    private final SQLiteDatabase db;
    private final String source;
    private final String next;

    IptvRenames(SQLiteDatabase db, long source, long next) {
        this.db = db;
        this.source = "" + source;
        this.next = "" + next;
    }

    /** New key by old key. */
    Map<String, String> find() {
        Map<String, String> result = new HashMap<>();
        Map<String, String> lost = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT o.key, o.guide_key, (SELECT address FROM iptv_streams WHERE channel"
                                + " = o.id AND position = 0) FROM iptv_custom u JOIN iptv_sources s"
                                + " ON s.id = u.source JOIN iptv_channels o ON o.source = u.source"
                                + " AND o.generation = s.generation AND o.key = u.key WHERE u.source"
                                + " = ?1 AND u.kind = 'CHANNEL' AND NOT EXISTS (SELECT 1 FROM"
                                + " iptv_channels n WHERE n.source = ?1 AND n.generation = ?2 AND"
                                + " n.key = u.key)",
                        new String[] {source, next})) {
            while (c.moveToNext()) {
                String key = c.getString(0);
                String found = c.getString(1).isEmpty() ? null : byGuide(c.getString(1));
                if (found != null) result.put(key, found);
                else if (c.getString(2) != null) lost.put(c.getString(2), key);
            }
        }
        if (!lost.isEmpty()) byAddress(lost, result);
        return result;
    }

    private String byGuide(String guide) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT key FROM iptv_channels WHERE guide_key = ? AND source = ? AND"
                                + " generation = ? LIMIT 2",
                        new String[] {guide, source, next})) {
            return c.getCount() == 1 && c.moveToFirst() ? c.getString(0) : null;
        }
    }

    /** Reads all addresses once: an index on them would cost more than these rare cases. */
    private void byAddress(Map<String, String> lost, Map<String, String> result) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT n.key, t.address FROM iptv_channels n JOIN iptv_streams t"
                                + " ON t.channel = n.id WHERE n.source = ? AND n.generation = ?",
                        new String[] {source, next})) {
            while (c.moveToNext()) {
                String key = lost.remove(c.getString(1));
                if (key != null) result.put(key, c.getString(0));
            }
        }
    }
}
