package dev.kadr;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import dev.kadr.iptv.*;
import dev.kadr.iptv.IptvException.Reason;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Everything screens need for IPTV. Methods return at once, work in the background and answer on
 * the main thread. Long updates run one after the other on a thread of their own, so lists stay
 * readable meanwhile.
 *
 * <p>Typical use:
 *
 * <pre>
 * iptv.add(IptvDraft.address("TV", new IptvAccess("https://…")), listener);
 * iptv.read(catalog -> catalog.page(IptvFilter.of(IptvKind.CHANNEL), 0, 50), List.of(), this::show);
 * iptv.change(custom -> custom.favorite(entry, true), this::refresh);
 * iptv.streams(entry, 0, streams -> play(streams.get(0)));
 * </pre>
 */
final class Iptv {
    private interface Work<T> {
        T run(Task task) throws Exception;
    }

    /** A little less than a day, so that a daily job never misses it by minutes. */
    private static final long GUIDE_AGE = 20 * 3_600_000L;

    private static final long DETAILS_AGE = 7 * 24 * 3_600_000L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final Database database;
    final Settings settings;
    // Settings belong to the main thread, updates do not.
    private volatile NameRules rules;
    private volatile Runnable guideChanged = () -> {};
    /** What the active profile may see. */
    final Parental parental = new Parental(this);
    private final SecretStore secrets;
    private final Http http;
    private final Executor updates;
    private final Executor requests;
    private final Executor queries;
    private final Map<Long, Task> running = new ConcurrentHashMap<>();
    private final Map<Long, IptvSources.Portal> portals = new ConcurrentHashMap<>();
    private final Map<Long, ZoneId> zones = new ConcurrentHashMap<>();
    private final Map<Long, Progress> progress = new ConcurrentHashMap<>();

    /**
     * @param total -1 if unknown
     */
    record Progress(long bytes, long total) {}

    /**
     * @param updates runs one long update at a time
     * @param requests runs short requests to servers
     * @param queries runs short reads and changes in order
     */
    Iptv(
            Context context,
            Settings settings,
            Database database,
            SecretStore secrets,
            Http http,
            Executor updates,
            Executor requests,
            Executor queries) {
        this.context = context.getApplicationContext();
        this.database = database;
        this.settings = settings;
        rules = IptvPreferences.rules(settings);
        settings.listen(this::settingsChanged);
        this.secrets = secrets;
        this.http = http;
        this.updates = updates;
        this.requests = requests;
        this.queries = queries;
        parental.load(() -> {});
    }

    private SQLiteDatabase db() {
        return database.getWritableDatabase();
    }

    private IptvSources sources() {
        return new IptvSources(db(), secrets, http, this::file, portals);
    }

    private Content file(String address) {
        return task -> {
            Uri uri = Uri.parse(address);
            if (!"content".equals(uri.getScheme())) throw new IptvException(Reason.INVALID_ADDRESS);
            InputStream in = context.getContentResolver().openInputStream(uri);
            if (in == null) throw new FileNotFoundException();
            return in;
        };
    }

    void sources(Consumer<List<IptvSourceInfo>> result) {
        query(() -> sources().list(), List.of(), result);
    }

    /** Adds a source and imports it. If that fails or is cancelled, the source is not kept. */
    Task add(IptvDraft draft, IptvListener<IptvResult> listener) {
        return start(
                listener,
                task -> {
                    long id = sources().create(draft);
                    boolean complete = false;
                    try {
                        IptvResult result = load(id, draft.text(), task);
                        complete = true;
                        UpdateJob.plan(context, sources().list());
                        return result;
                    } finally {
                        if (!complete) sources().remove(id);
                    }
                });
    }

    /** Loads a source again. The old state stays visible until the new one is complete. */
    Task update(long source, IptvListener<IptvResult> listener) {
        Task[] started = new Task[1];
        progress.put(source, new Progress(0, -1));
        started[0] =
                start(
                        new IptvListener<>() {
                            @Override
                            public void progress(long bytes, long total) {
                                progress.replace(source, new Progress(bytes, total));
                                listener.progress(bytes, total);
                            }

                            public void done(IptvResult result) {
                                listener.done(result);
                            }

                            public void failed(IptvException failure) {
                                // It may have been cancelled before it started.
                                progress.remove(source);
                                running.remove(source, started[0]);
                                listener.failed(failure);
                            }
                        },
                        task -> load(source, null, task));
        running.putIfAbsent(source, started[0]);
        if (!progress.containsKey(source)) running.remove(source, started[0]);
        return started[0];
    }

    /** Updates that are running or waiting, by source. */
    Map<Long, Progress> updating() {
        return Map.copyOf(progress);
    }

    void cancel(long source) {
        Task task = running.get(source);
        if (task != null) task.cancel();
    }

    /**
     * Updates all sources and guides whose time has come.
     *
     * @param metered whether the connection may cost money
     */
    Task updateDue(boolean metered, Runnable done) {
        IptvListener<Boolean> listener =
                new IptvListener<>() {
                    public void done(Boolean result) {
                        done.run();
                    }

                    public void failed(IptvException failure) {
                        done.run();
                    }
                };
        return start(
                listener,
                task -> {
                    long now = System.currentTimeMillis();
                    Set<Long> waiting = new HashSet<>();
                    for (IptvSourceInfo source : sources().list()) {
                        boolean allowed = !metered || !source.options().wifiOnly();
                        if (!allowed) waiting.add(source.id());
                        if (allowed && source.due(now)) quietly(task, () -> load(source.id(), null, task));
                    }
                    IptvGuides guides = new IptvGuides(db());
                    Set<Long> due = new LinkedHashSet<>(guides.incomplete());
                    due.addAll(guides.outdated(now - GUIDE_AGE));
                    for (GuideInfo guide : guides.list())
                        if (due.contains(guide.id()) && !waiting.contains(guide.source()))
                            quietly(task, () -> loadGuide(guide.id(), task));
                    return true;
                });
    }

    /** One source that fails must not keep the others from being updated. */
    private void quietly(Task task, java.util.concurrent.Callable<?> work) throws IptvException {
        try {
            work.call();
        } catch (Exception failure) {
            task.check();
            reason(failure);
        }
    }

    private IptvResult load(long id, String text, Task task) throws Exception {
        running.put(id, task);
        IptvException.Reason failure = null;
        try {
            return replace(id, text, task);
        } catch (Exception cause) {
            failure = reason(cause).reason();
            throw cause;
        } finally {
            running.remove(id, task);
            progress.remove(id);
            if (failure != Reason.CANCELLED)
                sources().attempted(id, System.currentTimeMillis(), failure);
        }
    }

    private IptvResult replace(long id, String text, Task task) throws Exception {
        try (IptvImport next = new IptvImport(db(), id, rules)) {
            IptvSource source = sources().open(id, text);
            Account account = source.account(task);
            if (account != null) {
                // Even if it has expired, so that this can be shown.
                sources().save(id, account);
                account.check();
            }
            int skipped = source.load(next, task);
            if (next.empty()) throw new IptvException(Reason.EMPTY);
            task.check();
            next.commit(
                    skipped, System.currentTimeMillis(), sources().find(id).options().merge());
            IptvMerge.apply(db());
            sources().cleanGuides();
            return new IptvResult(
                    id,
                    next.count(IptvKind.CHANNEL),
                    next.count(IptvKind.MOVIE),
                    next.count(IptvKind.SERIES),
                    skipped);
        }
    }

    /**
     * Tries out an account without keeping anything. An expired account is reported as done, see
     * {@link Account#check}.
     */
    Task check(IptvDraft draft, IptvListener<Account> listener) {
        IptvAccess access = draft.access();
        return start(
                requests,
                listener,
                task ->
                        new XtreamSource(
                                        http,
                                        new XtreamAccess(
                                                access.address(), access.user(), access.password()),
                                        access.headers(),
                                        draft.format())
                                .account(task));
    }

    void rename(long source, String name, Runnable done) {
        edit(sources -> sources.rename(source, name), done);
    }

    void changeFormat(long source, XtreamSource.Format format, Runnable done) {
        edit(sources -> sources.changeFormat(source, format), done);
    }

    void enable(long source, boolean enabled, Runnable done) {
        edit(sources -> sources.enable(source, enabled), done);
    }

    void changeOptions(long source, IptvOptions options, Runnable done) {
        edit(sources -> sources.changeOptions(source, options), done);
    }

    void reorder(List<Long> sources, Runnable done) {
        edit(store -> store.reorder(sources), done);
    }

    /** For example after the password has changed. Takes effect with the next update. */
    void changeAccess(long source, IptvAccess access, Runnable done) {
        edit(sources -> sources.changeAccess(source, access), done);
    }

    private void edit(Consumer<IptvSources> change, Runnable done) {
        query(
                () -> {
                    change.accept(sources());
                    IptvMerge.apply(db());
                    UpdateJob.plan(context, sources().list());
                    return true;
                },
                false,
                unused -> done.run());
    }

    /** To fill a form for editing, or null if it cannot be decrypted any more. */
    void access(long source, Consumer<IptvAccess> result) {
        query(() -> sources().access(source), null, result);
    }

    private IptvArchive archive() {
        return new IptvArchive(db(), sources(), address -> Shared.foreign(context, address));
    }

    /** For a backup; null if the database cannot be read. */
    void archive(Consumer<IptvArchive.Content> result) {
        query(() -> archive().save(), null, result);
    }

    /** Takes over sources from a backup and loads them. */
    void restore(Object open, Object secrets, boolean replace) {
        if (replace) running.values().forEach(Task::cancel);
        updates.execute(
                () ->
                        attempt(
                                "restore",
                                () -> {
                                    List<Long> fresh = archive().restore(open, secrets, replace);
                                    UpdateJob.plan(context, sources().list());
                                    main.post(() -> load(fresh));
                                }));
    }

    /** For the exchange with other devices. Its methods block. */
    IptvSync sync() {
        return new IptvSync(
                db(),
                sources(),
                new IptvSync.Listener() {
                    public void removing(long source) {
                        Task task = running.get(source);
                        if (task != null) task.cancel();
                    }

                    public void applied(List<Long> fresh) {
                        UpdateJob.plan(context, sources().list());
                        main.post(() -> load(fresh));
                    }
                });
    }

    private void load(List<Long> sources) {
        for (long source : sources) update(source, new SourcesActivity.Silent<>());
        completeGuides(new SourcesActivity.Silent<>());
    }

    /** Seasons of a series, asking the provider if they are not known yet. */
    Task seasons(IptvEntry series, IptvListener<List<Season>> listener) {
        return start(
                requests,
                listener,
                task -> {
                    IptvCatalog catalog = new IptvCatalog(db());
                    List<Season> known = catalog.seasons(series);
                    if (!known.isEmpty()) return known;
                    IptvSource source = sources().open(series.source(), null);
                    catalog.save(series, source.episodes(series.key(), task));
                    return catalog.seasons(series);
                });
    }

    /**
     * A film or series with its details. What the provider only tells on request is asked for once
     * and kept for some days.
     */
    Task title(IptvEntry entry, IptvListener<Title> listener) {
        return start(
                requests,
                listener,
                task -> {
                    IptvCatalog catalog = new IptvCatalog(db());
                    IptvInfos infos = new IptvInfos(db());
                    IptvDetails basics = catalog.details(entry);
                    if (basics == null) throw new IptvException(Reason.EMPTY);
                    boolean series = entry.kind() == IptvKind.SERIES;
                    long now = System.currentTimeMillis();
                    Details details = infos.find(entry, now - DETAILS_AGE);
                    List<Season> seasons = series ? catalog.seasons(entry) : List.of();
                    IptvException failure = null;
                    if (details == null || series && seasons.isEmpty())
                        try {
                            IptvSource source = sources().open(entry.source(), null);
                            Group.Kind kind = Group.Kind.valueOf(entry.kind().name());
                            Info info = source.info(kind, entry.key(), task);
                            if (info.details() != null) infos.save(entry, info.details(), now);
                            if (!info.episodes().isEmpty()) catalog.save(entry, info.episodes());
                        } catch (IptvException unavailable) {
                            task.check();
                            failure = unavailable;
                        }
                    // Old details are better than none.
                    details = infos.find(entry, 0);
                    if (series) seasons = catalog.seasons(entry);
                    if (series && seasons.isEmpty() && failure != null) throw failure;
                    return Title.of(entry, basics, details, seasons, failure);
                });
    }

    <T> void watchlist(Function<Watchlist, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(new Watchlist(db())), fallback, result);
    }

    /** Removes a source with everything that belongs to it, also what the user has customized. */
    void remove(long source, Runnable done) {
        Task task = running.get(source);
        if (task != null) task.cancel();
        updates.execute(
                () -> {
                    attempt("remove", () -> sources().remove(source));
                    attempt("plan", () -> UpdateJob.plan(context, sources().list()));
                    main.post(done);
                });
    }

    /**
     * Reads from the catalog.
     *
     * @param fallback result if the database cannot be read
     */
    <T> void read(Function<IptvCatalog, T> query, T fallback, Consumer<T> result) {
        query(
                () -> query.apply(new IptvCatalog(db(), parental.concealing())), fallback, result);
    }

    /** Changes names, order, favourites and the like. */
    void change(Consumer<IptvCustom> change, Runnable done) {
        query(
                () -> {
                    change.accept(new IptvCustom(db()));
                    return true;
                },
                false,
                unused -> done.run());
    }

    /**
     * Playable variants of a channel or movie, the preferred one first; empty if it is gone. The
     * addresses contain credentials, so do not store or log them.
     *
     * @param limit most lines of the picture, or 0
     */
    void streams(IptvEntry entry, int limit, Consumer<List<IptvPlayable>> result) {
        query(() -> variants(entry, limit), List.of(), result);
    }

    private List<IptvPlayable> variants(IptvEntry entry, int limit) throws IptvException {
        Map<Long, IptvSource> open = new HashMap<>();
        List<IptvPlayable> variants = new ArrayList<>();
        for (IptvCatalog.Stored stored : new IptvCatalog(db()).streams(entry)) {
            IptvSourceInfo info = sources().find(stored.source());
            if (!open.containsKey(info.id())) open.put(info.id(), sources().open(info.id(), null));
            variants.add(playable(open.get(info.id()), info, stored.stream()));
        }
        return variants.size() < 2
                ? variants
                : Qualities.order(variants, each -> each.stream().label(), limit);
    }

    /** Blocks. Finds the best variant of a movie by what stays the same, or null. */
    IptvPlayable movie(long source, String key) throws Exception {
        IptvEntry entry = new IptvCatalog(db()).find(IptvKind.MOVIE, source, key);
        List<IptvPlayable> variants = entry == null ? List.of() : variants(entry, 0);
        return variants.isEmpty() ? null : variants.get(0);
    }

    /** The same for one episode of a series. */
    void stream(IptvEntry series, Episode episode, Consumer<List<IptvPlayable>> result) {
        query(
                () -> {
                    IptvSourceInfo info = sources().find(series.source());
                    IptvSource source = sources().open(info.id(), null);
                    return List.of(playable(source, info, episode.stream()));
                },
                List.of(),
                result);
    }

    /**
     * Ways to play past programmes of a channel, the preferred one first. Asks the server for its
     * clock if the addresses depend on it.
     */
    Task replays(IptvEntry channel, int limit, IptvListener<List<Replay>> listener) {
        return start(
                requests,
                listener,
                task -> {
                    IptvCatalog catalog = new IptvCatalog(db());
                    Catchup stored = catalog.catchup(channel);
                    if (stored == null) return List.of();
                    IptvSourceInfo info = sources().find(channel.source());
                    IptvSource source = sources().open(info.id(), null);
                    String template = source.resolve(new Stream(stored.source())).address();
                    Catchup catchup = new Catchup(stored.mode(), template, stored.days());
                    ZoneId zone =
                            stored.mode().equals("xc")
                                    ? zone(info.id(), source, task)
                                    : ZoneId.systemDefault();
                    List<Replay> result = new ArrayList<>();
                    for (IptvCatalog.Stored each : catalog.streams(channel))
                        // Other sources have archives of their own, or none.
                        if (each.source() == info.id())
                            result.add(
                                    new Replay(
                                            playable(source, info, each.stream()), catchup, zone));
                    return result.size() < 2
                            ? result
                            : Qualities.order(
                                    result, each -> each.live().stream().label(), limit);
                });
    }

    private ZoneId zone(long id, IptvSource source, Task task) throws IptvException {
        ZoneId known = zones.get(id);
        if (known != null) return known;
        try {
            ZoneId found = source.zone(task);
            zones.put(id, found);
            return found;
        } catch (IOException unavailable) {
            task.check();
            // Most viewers live in the time zone of their provider.
            return ZoneId.systemDefault();
        }
    }

    /** Reads or changes how far films, episodes and past programmes have been watched. */
    <T> void progress(Function<IptvProgress, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(new IptvProgress(db())), fallback, result);
    }

    /** Asks the server for an address that is only valid now. */
    Task fresh(IptvPlayable playable, IptvListener<IptvPlayable> listener) {
        return start(
                requests,
                listener,
                task ->
                        playable.at(
                                sources().open(playable.source(), null)
                                        .open(playable.stream(), task)));
    }

    /** Tells the server that something from it is still being watched. */
    void keepAlive(long source) {
        requests.execute(
                () -> {
                    try {
                        sources().open(source, null).keepAlive(new Task());
                    } catch (Exception failure) {
                        report("keep alive", failure);
                    }
                });
    }

    /** Reads or changes appointments; {@link Planner} takes care of the alarm. */
    <T> void schedule(Function<Schedule, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(new Schedule(db(), parental.concealing())), fallback, result);
    }

    <T> void recordings(Function<RecordingStore, T> query, T fallback, Consumer<T> result) {
        query(
                () -> query.apply(new RecordingStore(db(), parental.concealing())),
                fallback,
                result);
    }

    /** For the thread of a recording: blocks, and may be called from any thread. */
    RecordingStore recordings() {
        return new RecordingStore(db());
    }

    /**
     * How to reach a channel right now. Blocks.
     *
     * @param attempt chooses another variant after each failure
     */
    IptvPlayable reach(long source, String key, int attempt, int limit, Task task)
            throws IptvException {
        IptvEntry channel = new IptvCatalog(db()).find(IptvKind.CHANNEL, source, key);
        List<IptvPlayable> variants = channel == null ? List.of() : variants(channel, limit);
        if (variants.isEmpty()) throw new IptvException(Reason.EMPTY);
        IptvPlayable chosen = variants.get(attempt % variants.size());
        return chosen.temporary() ? renew(chosen, task) : chosen;
    }

    /** The same address as {@link #fresh}. Blocks. */
    IptvPlayable renew(IptvPlayable playable, Task task) throws IptvException {
        try {
            return playable.at(
                    sources().open(playable.source(), null).open(playable.stream(), task));
        } catch (IptvException known) {
            throw known;
        } catch (IOException lost) {
            throw new IptvException(Reason.UNREACHABLE);
        }
    }

    /** The access to servers a source is set up with. */
    Http http(IptvPlayable playable) throws IptvException {
        return http.through(playable.options().proxy());
    }

    /** Whether the active profile must not see an entry, whatever was known about it before. */
    void locked(IptvEntry entry, Consumer<Boolean> result) {
        query(
                () ->
                        parental.concealing()
                                && ProfileLocks.locked(
                                        db(),
                                        entry.kind(),
                                        entry.source(),
                                        entry.key(),
                                        entry.name()),
                true,
                result);
    }

    <T> void profiles(Function<Profiles, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(new Profiles(db())), fallback, result);
    }

    <T> void multiSets(Function<MultiSet.Store, T> query, T fallback, Consumer<T> result) {
        query(
                () ->
                        query.apply(
                                new MultiSet.Store(
                                        db(), new IptvCatalog(db(), parental.concealing()))),
                fallback,
                result);
    }

    private IptvGuides visibleGuides() {
        return new IptvGuides(db(), parental.concealing(), parental.age());
    }

    /** Lets appointments follow their programmes after a guide has changed. */
    void adjustSchedule(long now, Runnable done) {
        query(
                () -> {
                    new Schedule(db())
                            .adjust(new IptvCatalog(db()), new IptvGuides(db()), now);
                    return true;
                },
                false,
                unused -> done.run());
    }

    <T> void keywords(Function<Keywords, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(new Keywords(db(), visibleGuides())), fallback, result);
    }

    /** Called on the main thread after a guide was loaded. */
    void onGuide(Runnable action) {
        guideChanged = action;
    }

    /** The headers of the source also apply to its streams, unless the list names others. */
    private IptvPlayable playable(IptvSource source, IptvSourceInfo info, Stream stored) {
        IptvAccess access = sources().access(info.id());
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (access != null) headers.putAll(access.headers());
        headers.putAll(stored.headers());
        Stream resolved = source.resolve(stored);
        return new IptvPlayable(
                new Stream(resolved.address(), stored.label(), headers, stored.options()),
                info.options(),
                info.connections(),
                info.id(),
                source.temporary(stored));
    }

    /** Changes the user's own groups and what was watched lately. */
    <T> void lists(Function<IptvLists, T> change, T fallback, Consumer<T> result) {
        query(() -> change.apply(new IptvLists(db())), fallback, result);
    }

    /** Other rules apply to all names at once; own names stay. */
    private void settingsChanged() {
        NameRules changed = IptvPreferences.rules(settings);
        if (changed.equals(rules)) return;
        rules = changed;
        updates.execute(() -> attempt("clean", () -> new IptvCustom(db()).clean(changed)));
    }

    /**
     * Reads what is on, for example {@code guides -> guides.programmes(channels, now, now + 1)},
     * or changes the order and time shift of guides.
     */
    <T> void guides(Function<IptvGuides, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(visibleGuides()), fallback, result);
    }

    /**
     * Adds a programme guide in XMLTV format for all channels and loads it. If that fails, it is
     * not kept. Guides that a source names are added by itself.
     *
     * @param access a web address, or a content:// address of a file
     */
    Task addGuide(String name, IptvAccess access, IptvListener<GuideResult> listener) {
        return addGuide(name, access, 0, listener);
    }

    /**
     * @param source whose channels the guide is limited to, or 0 for all
     */
    Task addGuide(
            String name, IptvAccess access, long source, IptvListener<GuideResult> listener) {
        return start(
                listener,
                task -> {
                    long id = sources().createGuide(name, access, source);
                    boolean complete = false;
                    try {
                        GuideResult result = loadGuide(id, task);
                        complete = true;
                        return result;
                    } finally {
                        if (!complete) sources().removeGuide(id);
                    }
                });
    }

    /** Loads a programme guide again. The old one stays visible until the new one is complete. */
    Task updateGuide(long guide, IptvListener<GuideResult> listener) {
        return start(listener, task -> loadGuide(guide, task));
    }

    /**
     * Loads all guides that lack programmes for some channel. Call it after adding or updating a
     * source and after assigning a guide channel by hand. Reports the first failure after trying
     * all guides.
     */
    Task completeGuides(IptvListener<List<GuideResult>> listener) {
        return start(
                listener,
                task -> {
                    List<GuideResult> results = new ArrayList<>();
                    Exception first = null;
                    for (long guide : new IptvGuides(db()).incomplete()) {
                        try {
                            results.add(loadGuide(guide, task));
                        } catch (Exception failure) {
                            task.check();
                            if (first == null) first = failure;
                        }
                    }
                    if (first != null) throw first;
                    return results;
                });
    }

    private GuideResult loadGuide(long id, Task task) throws Exception {
        String language = Locale.getDefault().getLanguage();
        try (GuideImport next = new GuideImport(db(), id, System.currentTimeMillis())) {
            int skipped = sources().openGuide(id, language).load(next, task);
            task.check();
            GuideResult result = next.commit(skipped);
            main.post(guideChanged);
            return result;
        }
    }

    void removeGuide(long guide, Runnable done) {
        updates.execute(
                () -> {
                    attempt("remove guide", () -> sources().removeGuide(guide));
                    main.post(done);
                });
    }

    private <T> Task start(IptvListener<T> listener, Work<T> work) {
        return start(updates, listener, work);
    }

    private <T> Task start(Executor executor, IptvListener<T> listener, Work<T> work) {
        Task task =
                new Task((bytes, total) -> main.post(() -> listener.progress(bytes, total)));
        executor.execute(() -> run(listener, task, work));
        return task;
    }

    private <T> void run(IptvListener<T> listener, Task task, Work<T> work) {
        try {
            task.check();
            T result = work.run(task);
            main.post(() -> listener.done(result));
        } catch (Exception failure) {
            IptvException reason = reason(failure);
            main.post(() -> listener.failed(reason));
        }
    }

    private static IptvException reason(Exception failure) {
        if (failure instanceof IptvException known) return known;
        report("update", failure);
        return new IptvException(Reason.STORAGE);
    }

    private <T> void query(
            java.util.concurrent.Callable<T> query, T fallback, Consumer<T> result) {
        queries.execute(
                () -> {
                    T found = fallback;
                    try {
                        found = query.call();
                    } catch (Exception failure) {
                        report("query", failure);
                    }
                    T delivered = found;
                    main.post(() -> result.accept(delivered));
                });
    }

    private static void attempt(String action, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException failure) {
            report(action, failure);
        }
    }

    /** Leaves out the message, which may contain private addresses. */
    private static void report(String action, Exception failure) {
        Log.w("Kadr", "IPTV " + action + " failed: " + failure.getClass().getSimpleName());
    }
}
