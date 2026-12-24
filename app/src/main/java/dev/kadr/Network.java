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
    private final Relay relay = new Relay();
    private final Map<Long, Source> open = new ConcurrentHashMap<>();
    // Only used on the main thread.
    private final Map<String, String> titles = new HashMap<>();

    /**
     * @param requests may run several at once
     */
    Network(
            Database database,
            SecretStore secrets,
            Web web,
            ShareSource.Browser shares,
            Executor requests) {
        this.database = database;
        this.secrets = secrets;
        this.web = web;
        this.shares = shares;
        this.requests = requests;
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

    /** Saves the server if its topmost folder can be read. */
    Task save(ServerDraft draft, NetworkListener<Server> listener) {
        return start(
                listener,
                task -> {
                    String address = draft.kind().address(draft.address());
                    Source source = draft.kind().open(address, draft.login(), web, shares);
                    source.list(Source.ROOT, task);
                    task.check();
                    String name = draft.name().trim();
                    Server server =
                            new Server(
                                    draft.id() == 0 ? NetworkServers.newId() : draft.id(),
                                    draft.kind(),
                                    name.isEmpty() ? draft.kind().host(address) : name,
                                    address);
                    saved().save(server, draft.login());
                    open.remove(server.id());
                    return server;
                });
    }

    /** For changing a server. */
    Task login(Server server, NetworkListener<Login> listener) {
        return start(listener, task -> saved().login(server.id()));
    }

    Task remove(Server server, NetworkListener<Boolean> listener) {
        return start(
                listener,
                task -> {
                    saved().remove(server.id());
                    open.remove(server.id());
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

    Task list(long server, String folder, NetworkListener<List<Entry>> listener) {
        return start(listener, task -> source(server).list(folder, task));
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
    record Playable(String address, Access access) {}

    Task locate(SourceAddress video, NetworkListener<Playable> listener) {
        return start(
                listener,
                task -> {
                    Location location = source(video.server()).locate(video.id(), task);
                    List<String> subtitles = new ArrayList<>();
                    for (Location each : location.subtitles()) subtitles.add(reachable(each));
                    return new Playable(
                            reachable(location), new Access(location.login(), subtitles));
                });
    }

    private String reachable(Location location) throws SourceException {
        return location.address().isEmpty()
                ? relay.publish(location.content(), location.name())
                : location.address();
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
        // Leaves out the message, which may contain private addresses.
        Log.w("Kadr", "Network request failed: " + failure.getClass().getSimpleName());
        return new SourceException(Reason.STORAGE);
    }
}
