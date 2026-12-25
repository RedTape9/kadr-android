package dev.kadr;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

/** Apart from the settings, so that resetting those does not remove the PIN. */
final class PinStore implements Pin.Store {
    private final Context context;

    PinStore(Context context) {
        this.context = context;
    }

    private SharedPreferences file() {
        return context.getSharedPreferences("pin", Context.MODE_PRIVATE);
    }

    @Override
    public String read(String key) {
        return file().getString(key, null);
    }

    @SuppressLint("ApplySharedPref") // Closing the app must not undo a failed attempt.
    @Override
    public void write(String key, String value) {
        file().edit().putString(key, value).commit();
    }
}
