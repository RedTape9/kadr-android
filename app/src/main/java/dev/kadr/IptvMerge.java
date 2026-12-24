package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

/**
 * Hides channels that are only variants of another one: those the user has combined, and, where a
 * source is set up like that, those whose names only differ in the quality. {@link
 * IptvCatalog#streams} adds their streams to the channel that stays.
 */
final class IptvMerge {
    /** Value of the column "hidden". */
    static final int MERGED = 2;

    private IptvMerge() {}

    static void apply(SQLiteDatabase db, long source, long generation, boolean automatic) {
        Object[] which = {source, generation};
        db.execSQL(
                "UPDATE iptv_channels SET hidden = coalesce((SELECT hidden FROM iptv_custom u WHERE"
                        + " u.source = iptv_channels.source AND u.kind = 'CHANNEL' AND u.key ="
                        + " iptv_channels.key), 0) WHERE source = ? AND generation = ? AND hidden ="
                        + " 2",
                which);
        db.execSQL(
                "UPDATE iptv_channels SET hidden = 2 WHERE source = ? AND generation = ? AND key IN"
                        + " (SELECT u.key FROM iptv_custom u JOIN iptv_sources s ON s.id ="
                        + " u.main_source AND s.enabled = 1 WHERE u.source = iptv_channels.source"
                        + " AND u.kind = 'CHANNEL' AND EXISTS (SELECT 1 FROM iptv_channels m WHERE"
                        + " m.source = s.id AND m.generation = CASE s.id WHEN iptv_channels.source"
                        + " THEN iptv_channels.generation ELSE s.generation END AND m.key ="
                        + " u.main_key))",
                which);
        if (!automatic) return;
        // The favourite stays, otherwise the first one of the list.
        db.execSQL(
                "UPDATE iptv_channels SET hidden = 2 WHERE source = ? AND generation = ? AND hidden"
                        + " = 0 AND same <> '' AND EXISTS (SELECT 1 FROM iptv_channels o WHERE"
                        + " o.same = iptv_channels.same AND o.source = iptv_channels.source AND"
                        + " o.generation = iptv_channels.generation AND o.hidden = 0 AND o.radio ="
                        + " iptv_channels.radio AND (o.favorite > iptv_channels.favorite OR"
                        + " (o.favorite = iptv_channels.favorite AND (o.sort < iptv_channels.sort"
                        + " OR (o.sort = iptv_channels.sort AND o.id < iptv_channels.id)))))",
                which);
    }

    /** After anything has changed that could affect other sources, too. */
    static void apply(SQLiteDatabase db) {
        for (IptvSourceInfo source : IptvSources.list(db))
            Transactions.run(
                    db,
                    () ->
                            apply(
                                    db,
                                    source.id(),
                                    IptvImport.generation(db, source.id()),
                                    source.options().merge()));
    }
}
