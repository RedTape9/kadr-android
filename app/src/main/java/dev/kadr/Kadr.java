package dev.kadr;

import android.app.Application;
import android.content.Context;
import android.os.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public final class Kadr extends Application {
    Library library;
    Playlists playlists;
    Settings settings;
    Remembered remembered;
    SeriesMarks seriesMarks;
    VideoEngine.Factory engines = VlcEngine::new;
    /** Shared by everything that needs protection. */
    Pin pin;

    private final ExecutorService checks = Executors.newSingleThreadExecutor();

    /** The running player or null. */
    PlaybackService player;
    // Keep arbitrarily large queues out of Binder transactions.
    List<String> queue = Collections.emptyList();

    protected void attachBaseContext(Context base) {
        settings = new Settings(new PreferenceStore(base));
        super.attachBaseContext(new LocalizedContext(base, () -> settings));
    }

    public void onCreate() {
        super.onCreate();
        pin = new Pin(new PinStore(this), System::currentTimeMillis);
        Language.migrate(this, settings);
        registerActivityLifecycleCallbacks(new MiniPlayerHost(this));
        open(Executors.newSingleThreadExecutor());
    }

    /** Does slow work with the PIN off the main thread. */
    void check(LongSupplier work, LongConsumer done) {
        Handler main = new Handler(Looper.getMainLooper());
        checks.execute(
                () -> {
                    long result = work.getAsLong();
                    main.post(() -> done.accept(result));
                });
    }

    void open(Executor io) {
        Storage storage = new Storage(this, io);
        library = new Library(storage);
        playlists = new Playlists(storage, uri -> library.get(uri) != null);
        remembered = new Remembered(storage);
        // Before the videos, so that it is complete once the library is ready.
        storage.loadChoices(remembered::load);
        seriesMarks = new SeriesMarks(storage);
        storage.loadMarks(seriesMarks::load);
        storage.load(
                contents -> {
                    playlists.load(contents.playlists());
                    library.load(contents.videos());
                });
    }
}
