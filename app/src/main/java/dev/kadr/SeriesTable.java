package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/** Marks per series, see {@link SeriesRules#key}. */
final class SeriesTable {
    private SeriesTable() {}

    static void create(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS series_marks (series TEXT PRIMARY KEY,"
                        + " intro_start INTEGER NOT NULL, intro_end INTEGER NOT NULL,"
                        + " credits INTEGER NOT NULL)");
    }

    static Map<String, SeriesMarks.Marks> read(SQLiteDatabase db) {
        Map<String, SeriesMarks.Marks> result = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT series, intro_start, intro_end, credits FROM series_marks", null)) {
            while (c.moveToNext())
                result.put(
                        c.getString(0),
                        new SeriesMarks.Marks(c.getLong(1), c.getLong(2), c.getLong(3)));
        }
        return result;
    }

    static void save(SQLiteDatabase db, String series, SeriesMarks.Marks marks) {
        db.execSQL("DELETE FROM series_marks WHERE series = ?", new Object[] {series});
        if (marks.equals(SeriesMarks.NONE)) return;
        db.execSQL(
                "INSERT INTO series_marks VALUES (?, ?, ?, ?)",
                new Object[] {series, marks.introStart(), marks.introEnd(), marks.credits()});
    }
}
