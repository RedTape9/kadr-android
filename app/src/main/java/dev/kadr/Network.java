package dev.kadr;

import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;
import dev.kadr.sources.SourceException.Reason;

import java.util.*;
import java.util.concurrent.*;

/** Servers, network shares and what is on them. Results arrive on the main thread. */
final class Network {
    private static final int MOST_VIDEOS = 5000;
    private static final int MOST_FOLDERS = 1000;

    interface Work<T> {
        T run(Task task) throws Exception;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Database database;
    private final SecretStore secrets;
    private final Web web;
    private final ShareSource.Browser shares;
    private final Executor requests;
    private final Executor reports;
    private final Relay relay = new Relay();
    String plex = PlexAccount.SERVICE;
    private final Map<Long, Source> open = new ConcurrentHashMap<>();
    // Only used on the main thread.
    private final Map<String, String> titles = new HashMap<>();

    /**
     * @param requests may run several at once
     * @param reports runs in order
     */
    Network(
            Database database,
            SecretStore secrets,
            Web web,
            ShareSource.Browser shares,
            Executor requests,
            Executor reports) {
        this.database = database;
        this.secrets = secrets;
        this.web = web;
        this.shares = shares;
        this.requests = requests;
        this.reports = reports;
    }

    private SQLiteDatabase db() {
        return database.getWritableDatabase();
    }

    private NetworkServers saved() {
        return new NetworkServers(db(), secrets);
    }

    Task servers(NetworkListener<List<Server>> listener) {
        return start(listener, task -> saved().list());
    }

    PlexAccount plexAccount(String device) {
        return new PlexAccount(web, plex, device);
    }

    /** Saves the server if its topmost folder can be read. */
    Task save(ServerDraft draft, NetworkListener<Server> listener) {
        return start(
                listener,
                task -> {
                    String address = draft.kind().address(draft.address());
                    Login login = draft.kind().signIn(address, draft.login(), web, task);
                    Source source = draft.kind().open(address, login, web, shares);
                    source.list(Source.ROOT, task);
                    task.check();
                    String name = draft.name().trim();
                    Server server =
                            new Server(
                                    draft.id() == 0 ? NetworkServers.newId() : draft.id(),
                                    draft.kind(),
                                    name.isEmpty() ? draft.kind().host(address) : name,
                                    address);
                    saved().save(server, login);
                    open.remove(server.id());
                    return server;
                });
    }

    private static void signOut(Source source) {
        try {
            source.signOut(new Task());
        } catch (SourceException unreachable) {
            // Its token stays valid until the user removes it there.
        }
    }

    /** For changing a server. */
    Task login(Server server, NetworkListener<Login> listener) {
        return start(listener, task -> saved().login(server.id()));
    }

    Task remove(Server server, NetworkListener<Boolean> listener) {
        return start(
                listener,
                task -> {
                    Source source = source(server.id());
                    saved().remove(server.id());
                    new ProgressOutbox(db()).forget(server.id());
                    open.remove(server.id());
                    // The server may be gone for good, so nobody waits for its answer.
                    reports.execute(() -> signOut(source));
                    return true;
                });
    }

    /** Blocks. */
    Source source(long id) throws SourceException {
        Source known = open.get(id);
        if (known != null) return known;
        NetworkServers servers = saved();
        Server server = servers.find(id);
        if (server == null) throw new SourceException(Reason.NOT_FOUND);
        Source source = server.kind().open(server.address(), servers.login(id), web, shares);
        open.put(id, source);
        return source;
    }

    record Folder(List<Entry> entries, Set<Source.Capability> capabilities) {}

    Task list(long server, String folder, NetworkListener<Folder> listener) {
        return start(
                listener,
                task -> {
                    Source source = source(server);
                    return new Folder(source.list(folder, task), source.capabilities());
                });
    }

    /** Looks for videos in a folder and those below; the result maps addresses to titles. */
    Task scan(long server, String folder, NetworkListener<Map<String, String>> listener) {
        return start(
                listener,
                task -> {
                    Map<String, String> found = new LinkedHashMap<>();
                    Set<String> visited = new HashSet<>();
                    Deque<String> waiting = new ArrayDeque<>(List.of(folder));
                    while (!waiting.isEmpty()
                            && found.size() < MOST_VIDEOS
                            && visited.size() < MOST_FOLDERS) {
                        String next = waiting.remove();
                        if (!visited.add(next)) continue;
                        for (Entry entry : source(server).list(next, task))
                            if (entry.folder()) waiting.add(entry.id());
                            else if (entry.kind() == Entry.Kind.VIDEO)
                                found.put(address(server, entry), entry.title());
                    }
                    return found;
                });
    }

    static String address(long server, Entry entry) {
        return new SourceAddress(server, entry.id()).toString();
    }

    /** What the engine has to open for a video now. */
    /**
     * @param progress of the server, or null if this device knows better
     */
    record Playable(String address, Access access, Entry.Progress progress) {}

    Task locate(SourceAddress video, NetworkListener<Playable> listener) {
        return start(
                listener,
                task -> {
                    Location location = source(video.server()).locate(video.id(), task);
                    List<String> subtitles = new ArrayList<>();
                    for (Location each : location.subtitles()) subtitles.add(reachable(each));
                    boolean outdated = new ProgressOutbox(db()).contains(video);
                    return new Playable(
                            reachable(location),
                            new Access(location.login(), subtitles),
                            outdated ? null : location.progress());
                });
    }

    /** The bytes of a video, or null if only the engine can reach it. Blocks. */
    Content content(SourceAddress video, Task task) throws SourceException {
        return source(video.server()).locate(video.id(), task).content();
    }

    private String reachable(Location location) throws SourceException {
        return location.address().isEmpty()
                ? relay.publish(location.content(), location.name())
                : location.address();
    }

    /** Tells the server at once, or as soon as it can be reached again. */
    void report(SourceAddress video, ProgressReports.Report report) {
        reports.execute(
                () -> {
                    try {
                        new ProgressOutbox(db()).put(video, report);
                        sendReports();
                    } catch (RuntimeException failure) {
                        report("report", failure);
                    }
                });
    }

    private void sendReports() {
        ProgressOutbox outbox = new ProgressOutbox(db());
        Set<Long> silent = new HashSet<>();
        for (ProgressOutbox.Waiting waiting : outbox.list()) {
            SourceAddress video = waiting.address();
            if (silent.contains(video.server())) continue;
            ProgressReports.Report report = waiting.report();
            try {
                source(video.server())
                        .report(
                                video.id(),
                                new Entry.Progress(report.position(), report.finished()),
                                report.duration(),
                                new Task());
                outbox.sent(waiting);
            } catch (SourceException failure) {
                if (failure.reason() == Reason.NOT_FOUND) outbox.sent(waiting);
                else silent.add(video.server());
            }
        }
    }

    /** For a backup. */
    Task archive(NetworkListener<NetworkArchive.Content> listener) {
        return start(listener, task -> new NetworkArchive(db(), secrets).save());
    }

    /** Takes over servers from a backup. */
    void restoreServers(Object data, Object logins, boolean replace) {
        reports.execute(
                () -> {
                    try {
                        new NetworkArchive(db(), secrets).restoreServers(data, logins, replace);
                        open.clear();
                    } catch (RuntimeException failure) {
                        report("restore", failure);
                    }
                });
    }

    /** For the exchange with other devices. Its methods block. */
    ServersSync sync() {
        return new ServersSync(saved(), open::clear);
    }

    /** Where the devices of the user exchange their data. Blocks. */
    WebDavFile file(long server, String name) throws SourceException {
        Server target = saved().find(server);
        if (target == null) throw new SourceException(Reason.NOT_FOUND);
        return new WebDavFile(web, target.address(), saved().login(server), name);
    }

    /** Names videos that may be played next without being in the library yet. */
    void remember(Map<String, String> titles) {
        this.titles.clear();
        this.titles.putAll(titles);
    }

    String title(String address) {
        return titles.getOrDefault(address, "");
    }

    <T> Task start(NetworkListener<T> listener, Work<T> work) {
        Task task = new Task();
        requests.execute(
                () -> {
                    try {
                        task.check();
                        T result = work.run(task);
                        main.post(() -> listener.done(result));
                    } catch (Exception failure) {
                        SourceException reason = reason(failure, task);
                        main.post(() -> listener.failed(reason));
                    }
                });
        return task;
    }

    private static SourceException reason(Exception failure, Task task) {
        if (failure instanceof java.io.IOException) return SourceException.of(failure, task);
        report("request", failure);
        return new SourceException(Reason.STORAGE);
    }

    /** Leaves out the message, which may contain private addresses. */
    private static void report(String action, Exception failure) {
        Log.w("Kadr", "Network " + action + " failed: " + failure.getClass().getSimpleName());
    }
}
