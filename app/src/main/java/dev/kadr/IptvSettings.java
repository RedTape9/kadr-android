package dev.kadr;

import android.content.Context;
import android.content.SharedPreferences;

import dev.kadr.iptv.NameRules;

import java.util.*;

/** Settings that apply to all sources. May be used from any thread. */
final class IptvSettings {
    private final SharedPreferences saved;

    IptvSettings(Context context) {
        saved = context.getSharedPreferences("iptv", Context.MODE_PRIVATE);
    }

    NameRules rules() {
        String words = saved.getString("words", "");
        return new NameRules(
                saved.getBoolean("prefix", false),
                saved.getBoolean("quality", false),
                saved.getBoolean("brackets", false),
                words.isEmpty() ? List.of() : List.of(words.split("\n")));
    }

    void rules(NameRules rules) {
        saved.edit()
                .putBoolean("prefix", rules.prefix())
                .putBoolean("quality", rules.quality())
                .putBoolean("brackets", rules.brackets())
                .putString("words", String.join("\n", rules.words()))
                .apply();
    }

    /** Buffer for playback in milliseconds, or 0 to leave it to the engine. */
    int buffer() {
        return saved.getInt("buffer", 0);
    }

    void buffer(int milliseconds) {
        saved.edit().putInt("buffer", milliseconds).apply();
    }

    /**
     * @param metered whether the connection may cost money
     * @return most lines of the picture, or 0 for any
     */
    int limit(boolean metered) {
        return saved.getInt(metered ? "limit-metered" : "limit", 0);
    }

    void limit(boolean metered, int lines) {
        saved.edit().putInt(metered ? "limit-metered" : "limit", lines).apply();
    }

    /** Whether live TV starts with the channel seen last. */
    boolean resume() {
        return saved.getBoolean("resume", false);
    }

    void resume(boolean value) {
        saved.edit().putBoolean("resume", value).apply();
    }
}
