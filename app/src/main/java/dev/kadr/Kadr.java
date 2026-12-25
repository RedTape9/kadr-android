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
    MediaFiles files;
    SmartPlaylists smart;
    FolderSync sync;
    Thumbnails thumbnails;
    Iptv iptv;
    Logos logos;
    VideoEngine.Factory engines = VlcEngine::new;
    // Keep arbitrarily large queues out of Binder transactions.
    List<String> queue = Collections.emptyList();
    LiveRequest live;
    GuideActivity.GuideView guide;
    Planner planner;
    Reminders reminders;
    private final FrontScreen front = new FrontScreen();
    private final Executor scans = Workers.single();
    private final Executor details = Workers.single();

    protected void attachBaseContext(Context base) {
        settings = new Settings(new PreferenceStore(base));
        super.attachBaseContext(new LocalizedContext(base, () -> settings));
    }

    public void onCreate() {
        super.onCreate();
        Language.migrate(this, settings);
        registerActivityLifecycleCallbacks(front);
        open(Executors.newSingleThreadExecutor());
    }

    void open(Executor io) {
        Storage storage = new Storage(this, io);
        library = new Library(storage);
        playlists = new Playlists(storage, uri -> library.get(uri) != null);
        remembered = new Remembered(storage);
        files = new MediaFiles(storage, System::currentTimeMillis);
        library.listen(files);
        smart = new SmartPlaylists(storage);
        sync = new FolderSync(this, scans, details);
        thumbnails = new Thumbnails(this);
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
        plan();
        storage.loadMedia(
                saved -> {
                    files.load(saved.files(), saved.folders(), saved.ignored());
                    smart.load(saved.rules());
                });
        storage.load(
                contents -> {
                    playlists.load(contents.playlists());
                    library.load(contents.videos());
                });
    }

    /** Also after {@link #iptv} was replaced. */
    void plan() {
        planner = new Planner(iptv, new Alarms(this));
        reminders = new Reminders(this, planner);
        iptv.onGuide(reminders::guideChanged);
    }

    /** What the user is looking at, or null while the app is in the background. */
    Screen front() {
        return front.current;
    }

    /** Removes a video together with everything that was kept about it. */
    void forget(String uri) {
        playlists.forget(uri);
        remembered.forget(uri);
        thumbnails.forget(uri);
        library.remove(uri);
    }
}
