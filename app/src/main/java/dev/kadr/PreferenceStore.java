package dev.kadr;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings are needed before the first screen is drawn, so they stay out of the database. */
final class PreferenceStore implements Settings.Store {
    private final SharedPreferences saved;

    PreferenceStore(Context context) {
        saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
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
}
