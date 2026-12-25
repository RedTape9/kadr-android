package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.Details;

import org.json.JSONException;
import org.json.JSONObject;

/** Keeps details that were loaded for single films and series. Every method blocks. */
final class IptvInfos {
    private final SQLiteDatabase db;

    IptvInfos(SQLiteDatabase db) {
        this.db = db;
    }

    /**
     * @param oldest time of loading that is still good enough
     * @return null if there are none
     */
    Details find(IptvEntry entry, long oldest) {
        try (Cursor c =
                db.rawQuery(
                        "SELECT content FROM iptv_details WHERE source = ? AND kind = ? AND"
                                + " key = ? AND loaded >= ?",
                        new String[] {
                            "" + entry.source(), entry.kind().name(), entry.key(), "" + oldest
                        })) {
            return c.moveToFirst() ? read(c.getString(0)) : null;
        }
    }

    void save(IptvEntry entry, Details details, long now) {
        db.execSQL(
                "INSERT OR REPLACE INTO iptv_details (source, kind, key, content, loaded)"
                        + " VALUES (?, ?, ?, ?, ?)",
                new Object[] {
                    entry.source(), entry.kind().name(), entry.key(), write(details), now
                });
    }

    private static String write(Details details) {
        try {
            return new JSONObject()
                    .put("plot", details.plot())
                    .put("cast", details.cast())
                    .put("director", details.director())
                    .put("genre", details.genre())
                    .put("country", details.country())
                    .put("rating", details.rating())
                    .put("year", details.year())
                    .put("duration", details.duration())
                    .put("trailer", details.trailer())
                    .put("poster", details.poster())
                    .put("backdrop", details.backdrop())
                    .toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static Details read(String text) {
        try {
            JSONObject json = new JSONObject(text);
            return new Details(
                    json.optString("plot"),
                    json.optString("cast"),
                    json.optString("director"),
                    json.optString("genre"),
                    json.optString("country"),
                    json.optString("rating"),
                    json.optInt("year"),
                    json.optLong("duration"),
                    json.optString("trailer"),
                    json.optString("poster"),
                    json.optString("backdrop"));
        } catch (JSONException damaged) {
            return null;
        }
    }
}
