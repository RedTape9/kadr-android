package dev.kadr;

import android.os.Handler;
import android.os.Looper;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Keys and logins the user has entered for services on the web. They lie encrypted in the {@link
 * SecretStore}, which is slow, so they are read once in the background.
 */
final class ServiceKeys {
    static final String TMDB = "service tmdb",
            SUBTITLES = "service opensubtitles",
            SUBTITLES_USER = "service opensubtitles user",
            SUBTITLES_ACCESS = "service opensubtitles access",
            TRAKT = "service trakt",
            TRAKT_ACCESS = "service trakt access";
    private static final List<String> ALL =
            List.of(TMDB, SUBTITLES, SUBTITLES_USER, SUBTITLES_ACCESS, TRAKT, TRAKT_ACCESS);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, String> values = new ConcurrentHashMap<>();
    private final SecretStore store;
    private final Executor worker;

    ServiceKeys(SecretStore store, Executor worker) {
        this.store = store;
        this.worker = worker;
    }

    /**
     * @param done runs on the main thread
     */
    void load(Runnable done) {
        worker.execute(
                () -> {
                    for (String name : ALL) {
                        String value = store.get(name);
                        if (value != null) values.put(name, value);
                    }
                    main.post(done);
                });
    }

    /** Empty if there is none. Works on any thread. */
    String get(String name) {
        return values.getOrDefault(name, "");
    }

    boolean has(String name) {
        return !get(name).isEmpty();
    }

    /**
     * @param value empty to forget it
     * @param done learns on the main thread whether the value is kept safely
     */
    void save(String name, String value, Consumer<Boolean> done) {
        worker.execute(
                () -> {
                    boolean kept = true;
                    try {
                        if (value.isEmpty()) store.remove(name);
                        else store.put(name, value);
                        if (value.isEmpty()) values.remove(name);
                        else values.put(name, value);
                    } catch (IllegalStateException refused) {
                        kept = false;
                    }
                    boolean result = kept;
                    main.post(() -> done.accept(result));
                });
    }
}
