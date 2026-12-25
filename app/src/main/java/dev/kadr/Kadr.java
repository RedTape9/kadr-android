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
    Posters posters;
    ServiceKeys keys;
    Metadata metadata;
    CaptionDeck captions;
    SubtitleSearch subtitles;
    History history;
    TraktSync trakt;
    private final Runnable incognito =
            () -> library.quiet(settings.get(HistoryPreferences.INCOGNITO));
    Web web = new HttpWeb();
    VideoEngine.Factory engines = VlcEngine::new;
    // Keep arbitrarily large queues out of Binder transactions.
    List<String> queue = Collections.emptyList();
    LiveRequest live;
    private final Executor scans = Workers.single();
    private final Executor details = Workers.single();

    protected void attachBaseContext(Context base) {
        settings = new Settings(new PreferenceStore(base));
        super.attachBaseContext(new LocalizedContext(base, () -> settings));
    }

    public void onCreate() {
        super.onCreate();
        Language.migrate(this, settings);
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
        posters = new Posters(this);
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
        SecretStore secrets = new KeystoreSecrets(this);
        openMetadata(storage, secrets);
        logos = new Logos(this, new Http(), null);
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

    /** Removes a video together with everything that was kept about it. */
    void forget(String uri) {
        playlists.forget(uri);
        remembered.forget(uri);
        thumbnails.forget(uri);
        CaptionFiles.forget(this, uri);
        library.remove(uri);
    }
}
