package dev.kadr;

import android.app.Application;
import android.content.Context;

import dev.kadr.iptv.Http;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class Kadr extends Application {
    Library library;
    Playlists playlists;
    Settings settings;
    Remembered remembered;
    Iptv iptv;
    Logos logos;
    VideoEngine.Factory engines = VlcEngine::new;
    // Keep arbitrarily large queues out of Binder transactions.
    List<String> queue = Collections.emptyList();
    LiveRequest live;
    GuideActivity.GuideView guide;

    protected void attachBaseContext(Context base) {
        settings = new Settings(new PreferenceStore(base));
        super.attachBaseContext(new LocalizedContext(base, () -> settings));
    }

    public void onCreate() {
        super.onCreate();
        Language.migrate(this, settings);
        open(Executors.newSingleThreadExecutor());
    }

    void open(Executor io) {
        Storage storage = new Storage(this, io);
        library = new Library(storage);
        playlists = new Playlists(storage, uri -> library.get(uri) != null);
        remembered = new Remembered(storage);
        // Before the videos, so that it is complete once the library is ready.
        storage.loadChoices(remembered::load);
        logos = new Logos(this, new Http(), null);
        iptv =
                new Iptv(
                        this,
                        settings,
                        storage.database(),
                        new KeystoreSecrets(this),
                        new Http(),
                        Executors.newSingleThreadExecutor(),
                        Executors.newSingleThreadExecutor(),
                        Executors.newSingleThreadExecutor());
        storage.load(
                contents -> {
                    playlists.load(contents.playlists());
                    library.load(contents.videos());
                });
    }
}
