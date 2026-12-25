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
    KeyBindings bindings;
    Remembered remembered;
    SeriesMarks seriesMarks;
    MediaFiles files;
    SmartPlaylists smart;
    FolderSync sync;
    Thumbnails thumbnails;
    Iptv iptv;
    Logos logos;
    WorkPosters workPosters;
    /** Posters of films and series of TV sources. */
    Logos covers;
    ServiceKeys keys;
    Metadata metadata;
    CaptionDeck captions;
    SubtitleSearch subtitles;
    History history;
    TraktSync trakt;
    private final Runnable incognito =
            () -> library.quiet(settings.get(HistoryPreferences.INCOGNITO));
    WebService web = new HttpWeb();
    Network network;
    ProgressReports reports;
    Downloads downloads;
    DeviceSync devices;
    ServerFinder.Factory finders = ServerFinder::new;
    VideoEngine.Factory engines = VlcEngine::new;
    /** How many pictures this device can show at the same time. */
    ToIntFunction<Context> pictures = DeviceLimit::pictures;
    TvFinder.Factory televisions = TvFinder::new;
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
    List<IptvEntry> multi = List.of();
    GuideActivity.GuideView guide;
    Planner planner;
    HomeRow home;
    Reminders reminders;
    Recordings recordings;
    /** What the channel that is on is read from, or null. */
    volatile LiveBuffer buffer;
    private final FrontScreen front = new FrontScreen();
    private final Executor scans = Workers.single();
    private final Executor details = Workers.single();

    protected void attachBaseContext(Context base) {
        settings = new Settings(new PreferenceStore(base));
        bindings = new KeyBindings(settings, Keys.defaults());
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
        details.execute(() -> LiveBuffer.clean(this));
        home = new HomeRow(this, Workers.single());
        registerActivityLifecycleCallbacks(home);
        open(Executors.newSingleThreadExecutor());
    }

    private void openMetadata(Storage storage, SecretStore secrets) {
        keys = new ServiceKeys(secrets, details);
        MetaStore store = new MetaStore(storage);
        Recognized recognized = new Recognized(store);
        Companions companions = new Companions(store);
        library.listen(recognized);
        WorkSource source =
                new Tmdb(request -> web.send(request), () -> keys.get(ServiceKeys.TMDB));
        metadata = new Metadata(this, recognized, companions, source, Workers.single());
        workPosters = new WorkPosters(this);
        subtitles = new SubtitleSearch(this, Workers.single());
        captions = new CaptionDeck(store);
        history = new History(store, System::currentTimeMillis, this::title);
        library.listen(history);
        trakt = new TraktSync(this, Workers.single());
        library.listen(trakt);
        incognito.run();
        settings.unlisten(incognito);
        settings.listen(incognito);
        storage.read(MetaTables::history, List.of(), history::load);
        // Before the videos, so that everything is known once the library is ready.
        storage.read(
                MetaTables::captions,
                MetaTables.SavedCaptions.NOTHING,
                saved -> captions.load(saved.files(), saved.choices()));
        storage.read(MetaTables::sides, Map.of(), companions::load);
        storage.read(
                MetaTables::read,
                new Recognized.Saved(Map.of(), Map.of(), Map.of()),
                saved -> {
                    recognized.load(saved);
                    keys.load(
                            () -> {
                                metadata.loaded();
                                trakt.start();
                            });
                });
    }

    private String title(String uri) {
        Video video = library.get(uri);
        return video == null ? "" : video.title();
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
        library.listen(home);
        smart = new SmartPlaylists(storage);
        sync = new FolderSync(this, scans, details);
        thumbnails = new Thumbnails(this);
        // Before the videos, so that it is complete once the library is ready.
        storage.loadChoices(remembered::load);
        SecretStore secrets = new KeystoreSecrets(this);
        openMetadata(storage, secrets);
        seriesMarks = new SeriesMarks(storage);
        storage.loadMarks(seriesMarks::load);
        logos = new Logos(this, new Http(), null);
        covers = new Logos(this, new Http(), null, "covers", 200, () -> true);
        iptv =
                new Iptv(
                        this,
                        settings,
                        storage.database(),
                        secrets,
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
        iptv.parental.changed = this::reconsider;
        library.conceal(iptv.parental::hides);
        planner = new Planner(iptv, new Alarms(this));
        reminders = new Reminders(this, planner);
        recordings = new Recordings(this, planner);
        iptv.onGuide(
                () -> {
                    reminders.guideChanged();
                    recordings.guideChanged();
                });
    }

    /** Something is locked now, or no longer. */
    private void reconsider() {
        if (player != null && player.live != null) player.live.reconsider();
        if (front() instanceof LibraryActivity shown) shown.refresh();
        home.update();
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
        CaptionFiles.forget(this, uri);
        library.remove(uri);
    }
}
