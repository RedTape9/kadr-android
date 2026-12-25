package dev.kadr;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.IOException;

/** Keeps the list of private videos encrypted under a key in the Android Keystore. */
final class PrivateStore implements PrivateVideos.Store {
    private static final String LIST = "private-videos", EXISTS = "exists";
    private final SecretStore secrets;
    private final SharedPreferences marker;

    PrivateStore(Context context, SecretStore secrets) {
        this.secrets = secrets;
        marker = context.getSharedPreferences("private", Context.MODE_PRIVATE);
    }

    @Override
    public String read() throws IOException {
        // Tells an empty area from one whose key is gone.
        if (!marker.getBoolean(EXISTS, false)) return null;
        String text = secrets.get(LIST);
        if (text == null) throw new IOException("Unreadable list");
        return text;
    }

    @Override
    public void write(String text) {
        if (!marker.getBoolean(EXISTS, false)
                && !marker.edit().putBoolean(EXISTS, true).commit())
            throw new IllegalStateException("Marker was not written");
        secrets.put(LIST, text);
    }
}
