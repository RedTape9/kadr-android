package dev.kadr;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.*;

import java.util.*;

/**
 * Library and playlists as version 0.1.0 kept them in SharedPreferences. They are only ever read,
 * so they remain available as a fallback.
 */
final class LegacyData {
    private final Context context;

    LegacyData(Context context) {
        this.context = context;
    }

    private SharedPreferences preferences(String name) {
        return context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    boolean imported() {
        return preferences("legacy").getBoolean("imported", false);
    }

    void markImported() {
        if (!imported()) preferences("legacy").edit().putBoolean("imported", true).apply();
    }

    Contents read() {
        return new Contents(videos(), playlists());
    }

    private List<Video> videos() {
        Map<String, Video> result = new LinkedHashMap<>();
        JSONArray rows = array(preferences("library").getAll().get("videos"));
        for (int i = 0; i < rows.length(); i++) {
            JSONArray row = rows.optJSONArray(i);
            if (row == null
                    || !(row.opt(0) instanceof String uri)
                    || !(row.opt(1) instanceof String title)) {
                Log.w("Kadr", "Skipped damaged legacy video " + i);
                continue;
            }
            result.put(
                    uri,
                    new Video(
                            uri,
                            title,
                            row.optLong(2),
                            row.optLong(3),
                            row.optBoolean(4),
                            marks(row.optJSONArray(5)),
                            i + 1));
        }
        return new ArrayList<>(result.values());
    }

    private static List<Long> marks(JSONArray saved) {
        TreeSet<Long> result = new TreeSet<>();
        for (int i = 0; saved != null && i < saved.length(); i++)
            if (saved.opt(i) instanceof Number time) result.add(time.longValue());
        return new ArrayList<>(result);
    }

    private Map<String, List<String>> playlists() {
        Map<String, List<String>> result = new HashMap<>();
        preferences("playlists")
                .getAll()
                .forEach(
                        (name, raw) -> {
                            JSONArray entries = array(raw);
                            Set<String> uris = new LinkedHashSet<>();
                            for (int i = 0; i < entries.length(); i++)
                                if (entries.opt(i) instanceof String uri) uris.add(uri);
                            if (!uris.isEmpty()) result.put(name, new ArrayList<>(uris));
                        });
        return result;
    }

    private static JSONArray array(Object raw) {
        if (raw == null) return new JSONArray();
        try {
            return new JSONArray(raw.toString());
        } catch (JSONException damaged) {
            // The exception quotes its input, which may contain private addresses.
            Log.w("Kadr", "Skipped damaged legacy data");
            return new JSONArray();
        }
    }
}
