package dev.kadr;

import android.app.Application;
import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.os.*;

import dev.kadr.iptv.Http;
import dev.kadr.sources.Web;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public final class Kadr extends Application {
    private LocalizedContext localized;
    Library library;
    Playlists playlists;
    Settings settings;
    Remembered remembered;
    SeriesMarks seriesMarks;
    MediaFiles files;
    SmartPlaylists smart;
    FolderSync sync;
    Thumbnails thumbnails;
    Iptv iptv;
    Logos logos;
    Network network;
    ProgressReports reports;
    Downloads downloads;
    DeviceSync devices;
    ServerFinder.Factory finders = ServerFinder::new;
    VideoEngine.Factory engines = VlcEngine::new;
    /** Shared by everything that needs protection. */
    Pin pin;

    Privacy privacy;
    AppLock lock;

    UpdateNotice updates;
    Crashes crashes;

    private final ExecutorService checks = Executors.newSingleThreadExecutor();

    /** The running player or null. */
    PlaybackService player;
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
        // Android insists on its own context as the base when it delivers a broadcast.
        super.attachBaseContext(base);
        localized = new LocalizedContext(base, () -> settings);
    }

    @Override
    public Resources getResources() {
        return localized == null ? super.getResources() : localized.getResources();
    }

    @Override
    public AssetManager getAssets() {
        return getResources().getAssets();
    }

    public void onCreate() {
        super.onCreate();
        crashes = new Crashes(this);
        crashes.watch();
        Strictness.apply(this);
        pin = new Pin(new PinStore(this), System::currentTimeMillis);
        Language.migrate(this, settings);
        updates = new UpdateNotice(this, UpdateNotice::fetch);
        registerActivityLifecycleCallbacks(front);
        lock = new AppLock(this);
        registerActivityLifecycleCallbacks(lock);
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
        network =
                new Network(
                        storage.database(),
                        new KeystoreSecrets(this),
                        new Web(),
                        new VlcShares(this),
                        Executors.newFixedThreadPool(4),
                        Executors.newSingleThreadExecutor());
        reports = new ProgressReports(storage, network::report);
        library = new Library(reports);
        privacy = new Privacy(this, new KeystoreSecrets(this));
        library.exclude(uri -> privacy.secret(uri));
        // First, so that nothing private is taken in.
        io.execute(() -> privacy.load());
        playlists = new Playlists(storage, uri -> library.get(uri) != null);
        remembered = new Remembered(storage);
        files = new MediaFiles(storage, System::currentTimeMillis);
        library.listen(files);
        smart = new SmartPlaylists(storage);
        sync = new FolderSync(this, scans, details);
        thumbnails = new Thumbnails(this);
        // Before the videos, so that it is complete once the library is ready.
        storage.loadChoices(remembered::load);
        seriesMarks = new SeriesMarks(storage);
        storage.loadMarks(seriesMarks::load);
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
        unregisterActivityLifecycleCallbacks(devices);
        devices =
                new DeviceSync(this, network, iptv, new KeystoreSecrets(this), Workers.single());
        registerActivityLifecycleCallbacks(devices);
        plan();
        storage.loadMedia(
                saved -> {
                    files.load(saved.files(), saved.folders(), saved.ignored());
                    smart.load(saved.rules());
                });
        storage.load(
                contents -> {
                    playlists.load(contents.playlists());
                    reports.known(contents.videos());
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
