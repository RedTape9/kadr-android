package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.Names;

import java.util.*;

/** Words the user waits for in the titles of programmes. Every method blocks. */
final class Keywords {
    record Keyword(long id, String text) {}

    private static final int MOST = 200;
    private final SQLiteDatabase db;
    private final IptvGuides guides;

    Keywords(SQLiteDatabase db, IptvGuides guides) {
        this.db = db;
        this.guides = guides;
    }

    List<Keyword> list() {
        List<Keyword> result = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT id, text FROM keywords ORDER BY search", null)) {
            while (c.moveToNext()) result.add(new Keyword(c.getLong(0), c.getString(1)));
        }
        return result;
    }

    /** What is in the guide already is not news. */
    void add(String text, long now) {
        String search = Names.search(text);
        if (search.isEmpty()) return;
        db.execSQL(
                "INSERT OR IGNORE INTO keywords (text, search) VALUES (?, ?)",
                new Object[] {text.trim(), search});
        for (Keyword keyword : list())
            if (Names.search(keyword.text()).equals(search)) news(keyword, now);
    }

    void remove(long id) {
        db.execSQL("DELETE FROM keywords WHERE id = ?", new Object[] {id});
    }

    /** Running and coming programmes, the next one first. */
    List<IptvGuides.Hit> hits(Keyword keyword, long now) {
        return guides.search(keyword.text(), now, MOST);
    }

    /** Programmes that have appeared since the last call. Keywords without any are left out. */
    Map<Keyword, List<IptvGuides.Hit>> news(long now) {
        db.execSQL("DELETE FROM keyword_hits WHERE start < ?", new Object[] {now - 24 * 3_600_000L});
        Map<Keyword, List<IptvGuides.Hit>> result = new LinkedHashMap<>();
        for (Keyword keyword : list()) {
            List<IptvGuides.Hit> found = news(keyword, now);
            if (!found.isEmpty()) result.put(keyword, found);
        }
        return result;
    }

    private List<IptvGuides.Hit> news(Keyword keyword, long now) {
        List<IptvGuides.Hit> result = new ArrayList<>();
        Transactions.run(
                db,
                () -> {
                    try (var insert =
                            db.compileStatement(
                                    "INSERT OR IGNORE INTO keyword_hits VALUES (?, ?, ?, ?)")) {
                        for (IptvGuides.Hit hit : hits(keyword, now)) {
                            insert.bindLong(1, keyword.id());
                            insert.bindLong(2, hit.channel().source());
                            insert.bindString(3, hit.channel().key());
                            insert.bindLong(4, hit.programme().start());
                            if (insert.executeInsert() >= 0) result.add(hit);
                        }
                    }
                });
        return result;
    }
}
