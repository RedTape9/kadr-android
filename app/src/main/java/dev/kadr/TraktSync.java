package dev.kadr;

import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Exchanges what was watched with Trakt, only after signing in. Whatever cannot be sent right away
 * is made up for by the next comparison. Used on the main thread, works in the background.
 */
final class TraktSync implements Library.Listener {
    interface SignIn {
        /** The user has to type the code at the address. */
        void code(Trakt.Code code);

        /**
         * @param failure null if it worked
         */
        void done(ServiceException.Reason failure);
    }

    /** Progress is only worth a message once playback has stopped for a while. */
    private static final long QUIET = 25_000;

    private static final long DAY = 24 * 3_600_000L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Kadr app;
    private final Executor worker;
    private final Map<String, Runnable> waiting = new HashMap<>();
    private int attempt;
    private boolean running;
    private long synced;
    private ServiceException.Reason problem;

    /**
     * @param worker runs one task at a time
     */
    TraktSync(Kadr app, Executor worker) {
        this.app = app;
        this.worker = worker;
    }

    static String client(String id, String key) {
        Map<String, Object> client = new LinkedHashMap<>();
        client.put("id", id);
        client.put("key", key);
        return Json.write(client);
    }

    private Trakt service() {
        Map<?, ?> client = saved(ServiceKeys.TRAKT);
        return new Trakt(
                app.web,
                new Trakt.Client(Json.string(client.get("id")), Json.string(client.get("key"))));
    }

    private Map<?, ?> saved(String name) {
        String text = app.keys.get(name);
        return text.isEmpty() ? Map.of() : Json.map(Json.read(text));
    }

    boolean connected() {
        return app.keys.has(ServiceKeys.TRAKT_ACCESS);
    }

    /** When everything was compared last, or 0. */
    long synced() {
        return synced;
    }

    ServiceException.Reason problem() {
        return problem;
    }

    private void keep(Trakt.Access access, Consumer<Boolean> done) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("token", access.token());
        text.put("refresh", access.refresh());
        text.put("expires", access.expires());
        app.keys.save(ServiceKeys.TRAKT_ACCESS, Json.write(text), done);
    }

    /** Renews it in time. Blocks. */
    private Trakt.Access access(Trakt service) throws IOException {
        Map<?, ?> saved = saved(ServiceKeys.TRAKT_ACCESS);
        Trakt.Access access =
                new Trakt.Access(
                        Json.string(saved.get("token")),
                        Json.string(saved.get("refresh")),
                        Json.number(saved.get("expires")));
        if (access.token().isEmpty()) throw new ServiceException(ServiceException.Reason.LOGIN);
        long now = System.currentTimeMillis();
        if (access.expires() - now > DAY) return access;
        Trakt.Access fresh = service.refresh(access, now);
        main.post(() -> keep(fresh, kept -> {}));
        return fresh;
    }

    private static ServiceException.Reason reason(Exception failure) {
        return failure instanceof ServiceException known
                ? known.reason
                : ServiceException.Reason.SERVER;
    }

    /** Asks for a code and waits until the user has typed it. */
    void signIn(SignIn listener) {
        int current = ++attempt;
        worker.execute(
                () -> {
                    try {
                        Trakt.Code code = service().code();
                        main.post(
                                () -> {
                                    if (current != attempt) return;
                                    listener.code(code);
                                    long end = System.currentTimeMillis() + code.seconds() * 1000L;
                                    poll(code, code.interval(), end, current, listener);
                                });
                    } catch (IOException | RuntimeException failure) {
                        main.post(() -> listener.done(reason(failure)));
                    }
                });
    }

    void cancelSignIn() {
        attempt++;
    }

    private void poll(
            Trakt.Code code, int seconds, long end, int current, SignIn listener) {
        main.postDelayed(
                () -> {
                    if (current != attempt) return;
                    if (System.currentTimeMillis() > end) {
                        listener.done(ServiceException.Reason.LOGIN);
                        return;
                    }
                    worker.execute(() -> ask(code, seconds, end, current, listener));
                },
                seconds * 1000L);
    }

    private void ask(Trakt.Code code, int seconds, long end, int current, SignIn listener) {
        try {
            Trakt.Access access = service().poll(code, System.currentTimeMillis());
            main.post(
                    () -> {
                        if (current != attempt) return;
                        if (access == null) poll(code, seconds, end, current, listener);
                        else connect(access, listener);
                    });
        } catch (IOException | RuntimeException failure) {
            ServiceException.Reason reason = reason(failure);
            boolean again =
                    reason == ServiceException.Reason.LIMIT
                            || !(failure instanceof ServiceException);
            main.post(
                    () -> {
                        if (current != attempt) return;
                        if (again) poll(code, seconds + 5, end, current, listener);
                        else listener.done(reason);
                    });
        }
    }

    private void connect(Trakt.Access access, SignIn listener) {
        keep(
                access,
                kept -> {
                    if (kept) app.settings.set(HistoryPreferences.TRAKT, true);
                    listener.done(kept ? null : ServiceException.Reason.KEY);
                    if (kept) sync(failure -> {});
                });
    }

    /** Ends the access here and, if it can be reached, at the service. */
    void signOut(Runnable done) {
        attempt++;
        waiting.values().forEach(main::removeCallbacks);
        waiting.clear();
        synced = 0;
        problem = null;
        app.settings.set(HistoryPreferences.TRAKT, false);
        worker.execute(
                () -> {
                    try {
                        Trakt service = service();
                        service.revoke(access(service));
                    } catch (IOException | RuntimeException offline) {
                        /* It can still be ended on the web page. */
                    }
                    main.post(
                            () ->
                                    app.keys.save(
                                            ServiceKeys.TRAKT_ACCESS, "", kept -> done.run()));
                });
    }

    private boolean active() {
        return connected()
                && app.settings.get(HistoryPreferences.TRAKT)
                && !app.settings.get(HistoryPreferences.INCOGNITO);
    }

    /** What a video is, one item per episode in it; none if that is not certain enough. */
    private List<Trakt.Item> items(Video video) {
        Titles.Part part =
                app.metadata.titles().group(List.of(video)).get(0).parts().get(0);
        MediaName name = part.name();
        MediaWork work = app.metadata.work(video.uri());
        if (work == null && name.kind() == MediaName.Kind.PRIVATE) return List.of();
        boolean series = part.episode() != null;
        int last = series && name.episode() == part.number() ? name.last() : part.number();
        List<Trakt.Item> result = new ArrayList<>();
        for (int number = series ? part.number() : 0; number <= (series ? last : 0); number++) {
            Trakt.Item item =
                    new Trakt.Item(
                            series ? MediaWork.Kind.SERIES : MediaWork.Kind.MOVIE,
                            work != null ? work.title() : name.title(),
                            work != null && work.year() > 0 ? work.year() : name.year(),
                            work == null ? 0 : work.tmdb(),
                            work == null ? "" : work.imdb(),
                            series ? part.season() : 0,
                            number);
            if (!item.names().isEmpty()) result.add(item);
        }
        return result;
    }

    @Override
    public void progressed(String uri, long time, long length, boolean finished) {
        if (!active() || length <= 0 || time <= 0) return;
        Video video = app.library.get(uri);
        Runnable before = waiting.remove(uri);
        if (before != null) main.removeCallbacks(before);
        List<Trakt.Item> items = items(video);
        if (items.isEmpty()) return;
        if (finished) {
            long now = System.currentTimeMillis();
            List<Trakt.Watched> watched = new ArrayList<>();
            for (Trakt.Item item : items) watched.add(new Trakt.Watched(item, now));
            send((service, access) -> service.addWatched(access, watched));
            return;
        }
        double percent = 100.0 * time / length;
        if (percent < 1 || items.size() > 1) return;
        Runnable message =
                () -> {
                    waiting.remove(uri);
                    if (active())
                        send((service, access) -> service.pause(access, items.get(0), percent));
                };
        waiting.put(uri, message);
        main.postDelayed(message, QUIET);
    }

    private interface Message {
        void send(Trakt service, Trakt.Access access) throws IOException;
    }

    private void send(Message message) {
        worker.execute(
                () -> {
                    try {
                        Trakt service = service();
                        message.send(service, access(service));
                    } catch (IOException | RuntimeException failure) {
                        ServiceException.Reason reason = reason(failure);
                        // The next comparison makes up for it.
                        main.post(() -> problem = reason);
                    }
                });
    }

    /** Compares everything if the user is signed in. */
    void start() {
        if (active()) sync(failure -> {});
    }

    void sync(Consumer<ServiceException.Reason> done) {
        if (!connected() || running) {
            done.accept(connected() ? null : ServiceException.Reason.LOGIN);
            return;
        }
        running = true;
        app.library.whenReady(
                () -> {
                    List<Reconciliation.Local> here = here();
                    worker.execute(
                            () -> {
                                Reconciliation.Changes changes = null;
                                ServiceException.Reason failure = null;
                                try {
                                    changes = exchange(here);
                                } catch (IOException | RuntimeException problem) {
                                    failure = reason(problem);
                                }
                                Reconciliation.Changes result = changes;
                                ServiceException.Reason reason = failure;
                                main.post(
                                        () -> {
                                            finish(result, reason);
                                            done.accept(reason);
                                        });
                            });
                });
    }

    private Reconciliation.Changes exchange(List<Reconciliation.Local> here) throws IOException {
        Trakt service = service();
        Trakt.Access access = access(service);
        Reconciliation.Changes changes =
                Reconciliation.compare(here, service.watched(access), service.paused(access));
        if (!changes.upload().isEmpty()) service.addWatched(access, changes.upload());
        return changes;
    }

    private void finish(Reconciliation.Changes changes, ServiceException.Reason failure) {
        running = false;
        problem = failure;
        if (changes == null) return;
        synced = System.currentTimeMillis();
        // Nothing may appear while the user wants no traces.
        if (app.settings.get(HistoryPreferences.INCOGNITO)) return;
        for (String uri : changes.finished())
            if (app.library.get(uri) != null) app.files.finished(uri);
        changes.positions()
                .forEach(
                        (uri, percent) -> {
                            Video video = app.library.get(uri);
                            if (video != null && video.duration() > 0)
                                app.reports.quietly(
                                        () ->
                                                app.library.resume(
                                                        uri,
                                                        Math.round(video.duration() * percent / 100)));
                        });
    }

    private List<Reconciliation.Local> here() {
        List<Reconciliation.Local> result = new ArrayList<>();
        for (Video video : app.library.list("", false)) {
            History.Entry last = app.history.last(video.uri());
            boolean watched = app.files.get(video.uri()).watched();
            long time = last == null ? 0 : last.ended();
            for (Trakt.Item item : items(video))
                result.add(
                        new Reconciliation.Local(
                                video.uri(),
                                item,
                                !watched ? 0 : time > 0 ? time : System.currentTimeMillis(),
                                video.duration() > 0
                                        ? 100.0 * video.position() / video.duration()
                                        : 0,
                                time));
        }
        return result;
    }

    @Override
    public void added(Collection<String> uris) {}

    @Override
    public void finished(String uri) {}

    @Override
    public void removed(String uri) {
        Runnable message = waiting.remove(uri);
        if (message != null) main.removeCallbacks(message);
    }
}
