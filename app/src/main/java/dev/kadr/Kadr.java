package dev.kadr;

import android.app.Application;

import dev.kadr.iptv.Http;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class Kadr extends Application {
    Library library;
    Playlists playlists;
    Iptv iptv;
    VideoEngine.Factory engines = VlcEngine::new;
    // Keep arbitrarily large queues out of Binder transactions.
    List<String> queue = Collections.emptyList();

    public void onCreate() {
        super.onCreate();
        open(Executors.newSingleThreadExecutor());
    }

    void open(Executor io) {
        Storage storage = new Storage(this, io);
        library = new Library(storage);
        playlists = new Playlists(storage, uri -> library.get(uri) != null);
        iptv =
                new Iptv(
                        this,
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
