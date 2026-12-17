package dev.kadr;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.*;

import java.util.*;

final class VideoStore implements Library.Store {
    private final SharedPreferences preferences;

    VideoStore(Context context) {
        preferences = context.getSharedPreferences("library", Context.MODE_PRIVATE);
    }

    public List<Video> read() {
        List<Video> result = new ArrayList<>();
        try {
            JSONArray rows = new JSONArray(preferences.getString("videos", "[]"));
            for (int i = 0; i < rows.length(); i++) {
                JSONArray row = rows.getJSONArray(i);
                List<Long> marks = new ArrayList<>();
                JSONArray saved = row.getJSONArray(5);
                for (int j = 0; j < saved.length(); j++) marks.add(saved.getLong(j));
                result.add(
                        new Video(
                                row.getString(0),
                                row.getString(1),
                                row.getLong(2),
                                row.getLong(3),
                                row.getBoolean(4),
                                marks));
            }
        } catch (JSONException invalid) {
            android.util.Log.w("Kadr", "Invalid library entry", invalid);
        }
        return result;
    }

    public void save(List<Video> videos) {
        JSONArray rows = new JSONArray();
        for (Video v : videos) {
            rows.put(
                    new JSONArray()
                            .put(v.uri())
                            .put(v.title())
                            .put(v.position())
                            .put(v.duration())
                            .put(v.favorite())
                            .put(new JSONArray(v.marks())));
        }
        preferences.edit().putString("videos", rows.toString()).apply();
    }
}
