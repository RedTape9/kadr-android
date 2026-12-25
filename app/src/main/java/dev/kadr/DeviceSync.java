package dev.kadr;

import android.app.*;
import android.os.*;
import android.util.Log;

import dev.kadr.sources.*;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Exchanges the content of the app with the user's other devices, see docs/abgleich.md. */
final class DeviceSync implements Application.ActivityLifecycleCallbacks {
    static final Setting<Boolean> AUTO = Setting.toggle("sync.auto", true);

    interface Listener {
        /**
         * Called on the main thread.
         *
         * @param problem text that explains the failure, or 0
         */
        void done(int problem);
    }

    private static final String PHRASE = "sync.phrase";
    private static final String SERVER = "server", FILE = "file", LABEL = "label", LAST = "last";
    private static final long PAUSE = 15 * 60_000;
    private final Kadr app;
    private final Network network;
    private final Iptv iptv;
    private final SecretStore secrets;
    private final PreferenceStore state;
    private final JournalFile journals;
    private final Executor worker;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int visible, problem;
    private boolean running;

    DeviceSync(Kadr app, Network network, Iptv iptv, SecretStore secrets, Executor worker) {
        this.app = app;
        this.network = network;
        this.iptv = iptv;
        this.secrets = secrets;
        this.worker = worker;
        state = new PreferenceStore(app, "sync");
        journals = new JournalFile(app.getFilesDir(), secrets);
    }

    /** Null until it is set up. */
    SyncPlace place() {
        String label = state.read(LABEL);
        if (label == null) return null;
        return new SyncPlace(number(SERVER), Objects.toString(state.read(FILE), ""), label);
    }

    private long number(String key) {
        String saved = state.read(key);
        return saved == null ? 0 : Long.parseLong(saved);
    }

    /** Time of the last success, or 0. */
    long last() {
        return number(LAST);
    }

    /** Explains the last failure, or 0. */
    int problem() {
        return problem;
    }

    boolean running() {
        return running;
    }

    /** Keeps place and password only if the first exchange succeeds. */
    void setUp(SyncPlace place, String password, Listener listener) {
        start(
                () -> {
                    SyncPlace old = place();
                    // The old one is still needed if this fails.
                    SyncJournal journal = JournalFile.fresh();
                    SyncPlace used = exchange(place, password, journal);
                    if (journal.fresh()) journals.delete();
                    else journals.write(journal);
                    if (old != null && !old.equals(used)) unfinished(old).clear();
                    secrets.put(PHRASE, password);
                    state.write(SERVER, Long.toString(used.server()));
                    state.write(FILE, used.file());
                    state.write(LABEL, used.label());
                },
                listener);
    }

    void run(Listener listener) {
        SyncPlace place = place();
        if (place == null) return;
        start(
                () -> {
                    String password = secrets.get(PHRASE);
                    // The keystore was reset; only entering it again helps.
                    if (password == null) throw new SourceException(SourceException.Reason.UNAUTHORIZED);
                    SyncJournal journal = journals.read();
                    try {
                        exchange(place, password, journal);
                    } finally {
                        if (!journal.fresh()) journals.write(journal);
                    }
                },
                listener);
    }

    /** The content stays here as well as there. */
    void stop() {
        SyncPlace place = place();
        state.clear();
        problem = 0;
        worker.execute(
                () -> {
                    secrets.remove(PHRASE);
                    journals.delete();
                    if (place != null) unfinished(place).clear();
                });
    }

    private interface Work {
        void run() throws IOException, BackupException;
    }

    private void start(Work work, Listener listener) {
        running = true;
        worker.execute(
                () -> {
                    int result = 0;
                    try {
                        work.run();
                        state.write(LAST, Long.toString(System.currentTimeMillis()));
                    } catch (IOException | BackupException | RuntimeException failure) {
                        // Without the message, which may contain an address.
                        Log.w("Kadr", "Sync failed: " + failure.getClass().getSimpleName());
                        result = explain(failure);
                    }
                    int outcome = result;
                    main.post(
                            () -> {
                                running = false;
                                problem = outcome;
                                listener.done(outcome);
                            });
                });
    }

    private static int explain(Exception failure) {
        if (failure instanceof BackupException unreadable)
            return switch (unreadable.reason) {
                case PASSWORD -> R.string.backup_lock_wrong;
                case NEWER -> R.string.sync_newer;
                case DAMAGED -> R.string.sync_damaged;
            };
        if (failure instanceof SourceException known) return NetworkTexts.failure(known);
        return failure instanceof IOException
                ? R.string.files_unreadable
                : R.string.network_error_storage;
    }

    private Syncer syncer() throws IOException {
        CountDownLatch ready = new CountDownLatch(1);
        MainThread.call(
                () -> {
                    app.library.whenReady(ready::countDown);
                    return true;
                });
        try {
            if (!ready.await(1, TimeUnit.MINUTES)) throw new IOException("Library is not ready");
        } catch (InterruptedException stopped) {
            throw new IOException("Stopped");
        }
        LibrarySync videos = new LibrarySync(app.library, app.files, app::forget);
        return new Syncer(
                List.of(
                        network.sync(),
                        iptv.sync(),
                        new MainThread(quiet(videos)),
                        new MainThread(new PlaylistSync(app.playlists, app.smart)),
                        new MainThread(
                                new SettingSync(
                                        app.settings,
                                        List.of(Preferences.SORT, IptvPreferences.ORDER)))),
                System::currentTimeMillis);
    }

    /** Servers have to hear about watching only from the device that did it. */
    private SyncPart quiet(LibrarySync videos) {
        return new SyncPart() {
            public Set<String> types() {
                return videos.types();
            }

            public Content collect() {
                return videos.collect();
            }

            public void apply(List<SyncItem> changed, List<SyncItem> removed) {
                app.reports.quietly(() -> videos.apply(changed, removed));
                if (app.front() instanceof LibraryActivity screen) screen.refresh();
            }
        };
    }

    /** Returns the place, whose server may have got another number. */
    private SyncPlace exchange(SyncPlace place, String password, SyncJournal journal)
            throws IOException, BackupException {
        SyncPlace used = journal.fresh() ? join(place, password) : place;
        syncer().run(journal, open(used), password.toCharArray());
        return used;
    }

    private UnfinishedUpload unfinished(SyncPlace place) {
        return new UnfinishedUpload(app.getFilesDir(), place);
    }

    private Syncer.Store open(SyncPlace place) throws IOException {
        return new MendingStore(place.open(app, network), unfinished(place));
    }

    private SyncPlace join(SyncPlace place, String password) throws IOException, BackupException {
        Syncer.Copy copy = open(place).read();
        if (copy == null) return place;
        List<SyncItem> others = Syncer.peek(copy, password.toCharArray());
        Set<Long> used =
                MainThread.call(
                        () -> {
                            Set<Long> servers = new HashSet<>();
                            for (Video video : app.library.list("", false)) {
                                SourceAddress address = SourceAddress.parse(video.uri());
                                if (address != null) servers.add(address.server());
                            }
                            return servers;
                        });
        long server =
                network.sync()
                        .join(others, used)
                        .getOrDefault(place.server(), place.server());
        return new SyncPlace(server, place.file(), place.label());
    }

    /** Remembers when something was changed, so that the later change counts on all devices. */
    private void note() {
        worker.execute(
                () -> {
                    try {
                        SyncJournal journal = journals.read();
                        if (journal.fresh()) return;
                        syncer().note(journal);
                        journals.write(journal);
                    } catch (IOException | RuntimeException failure) {
                        Log.w("Kadr", "Sync note failed: " + failure.getClass().getSimpleName());
                    }
                });
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (visible++ > 0 || place() == null || running || !app.settings.get(AUTO)) return;
        long passed = System.currentTimeMillis() - last();
        if (passed < 0 || passed > PAUSE) run(problem -> {});
    }

    @Override
    public void onActivityStopped(Activity activity) {
        if (--visible > 0 || activity.isChangingConfigurations() || place() == null) return;
        note();
        if (!running && app.settings.get(AUTO)) run(problem -> {});
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle state) {}

    @Override
    public void onActivityResumed(Activity activity) {}

    @Override
    public void onActivityPaused(Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle state) {}

    @Override
    public void onActivityDestroyed(Activity activity) {}
}
