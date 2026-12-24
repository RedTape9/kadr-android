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
import java.io.InputStream;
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
 * iptv.streams(entry, streams -> play(streams.get(0)));
 * </pre>
 */
final class Iptv {
    private interface Work<T> {
        T run(Task task) throws Exception;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final Database database;
    private final SecretStore secrets;
    private final Http http;
    private final Executor updates;
    private final Executor queries;
    private final Map<Long, Task> running = new ConcurrentHashMap<>();

    /**
     * @param updates runs one long update at a time
     * @param queries runs short reads and changes in order
     */
    Iptv(
            Context context,
            Database database,
            SecretStore secrets,
            Http http,
            Executor updates,
            Executor queries) {
        this.context = context.getApplicationContext();
        this.database = database;
        this.secrets = secrets;
        this.http = http;
        this.updates = updates;
        this.queries = queries;
    }

    private SQLiteDatabase db() {
        return database.getWritableDatabase();
    }

    private IptvSources sources() {
        return new IptvSources(db(), secrets, http, this::file);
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
                        return result;
                    } finally {
                        if (!complete) sources().remove(id);
                    }
                });
    }

    /** Loads a source again. The old state stays visible until the new one is complete. */
    Task update(long source, IptvListener<IptvResult> listener) {
        return start(listener, task -> load(source, null, task));
    }

    private IptvResult load(long id, String text, Task task) throws Exception {
        running.put(id, task);
        try (IptvImport next = new IptvImport(db(), id)) {
            int skipped = sources().open(id, text).load(next, task);
            if (next.empty()) throw new IptvException(Reason.EMPTY);
            task.check();
            next.commit(skipped, System.currentTimeMillis());
            sources().cleanGuides();
            return new IptvResult(
                    id,
                    next.count(IptvKind.CHANNEL),
                    next.count(IptvKind.MOVIE),
                    next.count(IptvKind.SERIES),
                    skipped);
        } finally {
            running.remove(id, task);
        }
    }

    void rename(long source, String name, Runnable done) {
        query(
                () -> {
                    sources().rename(source, name);
                    return true;
                },
                false,
                unused -> done.run());
    }

    /** Removes a source with everything that belongs to it, also what the user has customized. */
    void remove(long source, Runnable done) {
        Task task = running.get(source);
        if (task != null) task.cancel();
        updates.execute(
                () -> {
                    attempt("remove", () -> sources().remove(source));
                    main.post(done);
                });
    }

    /**
     * Reads from the catalog.
     *
     * @param fallback result if the database cannot be read
     */
    <T> void read(Function<IptvCatalog, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(new IptvCatalog(db())), fallback, result);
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
     */
    void streams(IptvEntry entry, Consumer<List<Stream>> result) {
        query(
                () -> {
                    IptvSource source = sources().open(entry.source(), null);
                    List<Stream> streams = new ArrayList<>();
                    for (Stream stream : new IptvCatalog(db()).streams(entry))
                        streams.add(source.resolve(stream));
                    return streams;
                },
                List.of(),
                result);
    }

    /**
     * Reads what is on, for example {@code guides -> guides.programmes(channels, now, now + 1)},
     * or changes the order and time shift of guides.
     */
    <T> void guides(Function<IptvGuides, T> query, T fallback, Consumer<T> result) {
        query(() -> query.apply(new IptvGuides(db())), fallback, result);
    }

    /**
     * Adds a programme guide in XMLTV format for all channels and loads it. If that fails, it is
     * not kept. Guides that a source names are added by itself.
     *
     * @param access a web address, or a content:// address of a file
     */
    Task addGuide(String name, IptvAccess access, IptvListener<GuideResult> listener) {
        return start(
                listener,
                task -> {
                    long id = sources().createGuide(name, access);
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
            return next.commit(skipped);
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
        Task task =
                new Task((bytes, total) -> main.post(() -> listener.progress(bytes, total)));
        updates.execute(
                () -> {
                    try {
                        task.check();
                        T result = work.run(task);
                        main.post(() -> listener.done(result));
                    } catch (Exception failure) {
                        IptvException reason = reason(failure);
                        main.post(() -> listener.failed(reason));
                    }
                });
        return task;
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
