package dev.kadr;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;
import java.util.TreeMap;

/** Settings are needed before the first screen is drawn, so they stay out of the database. */
final class PreferenceStore implements Settings.Store {
    private final SharedPreferences saved;

    PreferenceStore(Context context) {
        this(context, "settings");
    }

    /** For what belongs neither to the settings nor in backups. */
    PreferenceStore(Context context, String name) {
        saved = context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    public String read(String key) {
        return saved.getString(key, null);
    }

    public void write(String key, String value) {
        saved.edit().putString(key, value).apply();
    }

    public void clear() {
        saved.edit().clear().apply();
    }

    /** Everything written so far. */
    Map<String, String> all() {
        Map<String, String> result = new TreeMap<>();
        saved.getAll()
                .forEach(
                        (key, value) -> {
                            if (value instanceof String text) result.put(key, text);
                        });
        return result;
    }
}
