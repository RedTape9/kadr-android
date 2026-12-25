package dev.kadr;

import android.app.Application;
import android.content.Context;

import dev.kadr.iptv.Http;
import dev.kadr.sources.Web;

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
    Network network;
    Downloads downloads;
    ServerFinder.Factory finders = ServerFinder::new;
    VideoEngine.Factory engines = VlcEngine::new;
    // Keep arbitrarily large queues out of Binder transactions.
    List<String> queue = Collections.emptyList();
    LiveRequest live;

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
        network =
                new Network(
                        storage.database(),
                        new KeystoreSecrets(this),
                        new Web(),
                        new VlcShares(this),
                        Executors.newFixedThreadPool(4),
                        Executors.newSingleThreadExecutor());
        ProgressReports reports = new ProgressReports(storage, network::report);
        library = new Library(reports);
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
        downloads =
                new Downloads(
                        storage.database(),
                        new Origins(network, iptv),
                        library,
                        new DownloadFolder(this, settings),
                        Executors.newSingleThreadExecutor(),
                        Executors.newSingleThreadExecutor());
        storage.load(
                contents -> {
                    playlists.load(contents.playlists());
                    reports.known(contents.videos());
                    library.load(contents.videos());
                });
    }
}
