package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/** Choices per video. They disappear together with their video. */
final class ChoicesTable {
    private ChoicesTable() {}

    static void create(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE choices (video INTEGER PRIMARY KEY REFERENCES videos(id)"
                        + " ON DELETE CASCADE, audio INTEGER, subtitle INTEGER,"
                        + " audio_delay INTEGER NOT NULL, subtitle_delay INTEGER NOT NULL,"
                        + " scale TEXT, speed REAL)");
    }

    static Map<String, VideoChoices> read(SQLiteDatabase db) {
        Map<String, VideoChoices> result = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT uri, audio, subtitle, audio_delay, subtitle_delay, scale, speed"
                                + " FROM choices JOIN videos ON video = id",
                        null)) {
            while (c.moveToNext())
                result.put(
                        c.getString(0),
                        new VideoChoices(
                                c.isNull(1) ? null : c.getInt(1),
                                c.isNull(2) ? null : c.getInt(2),
                                c.getLong(3),
                                c.getLong(4),
                                scale(c.getString(5)),
                                c.isNull(6) ? null : Playback.speed(c.getFloat(6))));
        }
        return result;
    }

    private static Aspect scale(String name) {
        for (Aspect scale : Aspect.values()) if (scale.name().equals(name)) return scale;
        return null;
    }

    static void save(SQLiteDatabase db, String uri, VideoChoices choices) {
        db.execSQL(
                "DELETE FROM choices WHERE video = (SELECT id FROM videos WHERE uri = ?)",
                new Object[] {uri});
        if (choices.equals(VideoChoices.NONE)) return;
        db.execSQL(
                "INSERT INTO choices"
                        + " (audio, subtitle, audio_delay, subtitle_delay, scale, speed, video)"
                        + " SELECT ?, ?, ?, ?, ?, ?, id FROM videos WHERE uri = ?",
                new Object[] {
                    choices.audio(),
                    choices.subtitle(),
                    choices.audioDelay(),
                    choices.subtitleDelay(),
                    choices.scale() == null ? null : choices.scale().name(),
                    choices.speed(),
                    uri
                });
    }

    static void clear(SQLiteDatabase db) {
        db.execSQL("DELETE FROM choices");
    }
}
