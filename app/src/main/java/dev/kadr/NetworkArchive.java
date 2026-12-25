package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

import dev.kadr.sources.*;

import java.util.*;
import java.util.function.Predicate;

/** Servers and downloads in the form that backups store. All methods block. */
final class NetworkArchive {
    private static final int MOST = 10_000;
    private static final long LARGEST_ID = 1L << 50;

    /**
     * @param logins by the id of the server, to be written encrypted only
     */
    record Content(List<Object> servers, Map<String, Object> logins, List<Object> downloads) {
        static final Content EMPTY = new Content(List.of(), Map.of(), List.of());

        @Override
        public String toString() {
            return "Content";
        }
    }

    private final SQLiteDatabase db;
    private final NetworkServers servers;

    NetworkArchive(SQLiteDatabase db, SecretStore secrets) {
        this.db = db;
        servers = new NetworkServers(db, secrets);
    }

    Content save() {
        List<Object> written = new ArrayList<>(), downloads = new ArrayList<>();
        Map<String, Object> logins = new LinkedHashMap<>();
        for (Server server : servers.list()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            // Text, because numbers of this size are not safe in every reader.
            entry.put("id", String.valueOf(server.id()));
            entry.put("kind", server.kind().name());
            entry.put("name", server.name());
            entry.put("address", server.address());
            written.add(entry);
            Login login = servers.login(server.id());
            if (!login.empty())
                logins.put(
                        String.valueOf(server.id()), Arrays.asList(login.user(), login.password()));
        }
        for (Download download : new DownloadQueue(db).list()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("source", download.source());
            entry.put("title", download.title());
            if (download.state() == Download.State.DONE) {
                entry.put("file", download.file());
                entry.put("size", download.size());
            }
            downloads.add(entry);
        }
        return new Content(written, logins, downloads);
    }

    /** Ignores what the app itself would not have written. */
    static List<Server> servers(Object data) {
        List<Server> result = new ArrayList<>();
        for (Object each : Json.list(data)) {
            if (result.size() == MOST) break;
            Map<?, ?> entry = Json.map(each);
            String id = Json.string(entry.get("id"));
            ServerKind kind = NetworkServers.kind(Json.string(entry.get("kind")));
            if (kind == null || !id.matches("[1-9]\\d{0,16}") || Long.parseLong(id) > LARGEST_ID)
                continue;
            try {
                String address = kind.address(Json.string(entry.get("address")));
                String name = Json.string(entry.get("name"));
                result.add(
                        new Server(
                                Long.parseLong(id),
                                kind,
                                name.isEmpty() ? kind.host(address) : name,
                                address));
            } catch (SourceException damaged) {
                // Its videos could not be reached anyway.
            }
        }
        return result;
    }

    /** Known servers keep their login if the backup has none or it stays locked. */
    void restoreServers(Object data, Object logins, boolean replace) {
        List<Server> restored = servers(data);
        Set<Long> kept = new HashSet<>();
        for (Server server : restored) kept.add(server.id());
        if (replace)
            for (Server server : servers.list())
                if (!kept.contains(server.id())) servers.remove(server.id());
        for (Server server : restored) {
            Server known = servers.find(server.id());
            if (known != null && !replace) continue;
            List<?> saved = Json.list(Json.map(logins).get(String.valueOf(server.id())));
            // Never sent to another place than before.
            boolean same = known != null && known.address().equals(server.address());
            Login login = same ? servers.login(server.id()) : Login.NONE;
            if (saved.size() == 2)
                login = new Login(Json.string(saved.get(0)), Json.string(saved.get(1)));
            servers.save(server, login);
        }
    }

    static int downloads(Object data) {
        int count = 0;
        for (Object each : Json.list(data)) if (usable(Json.map(each))) count++;
        return count;
    }

    private static boolean usable(Map<?, ?> entry) {
        String source = Json.string(entry.get("source"));
        boolean known = SourceAddress.parse(source) != null || source.startsWith("iptv://");
        return known && source.length() <= 8192;
    }

    /**
     * What was not complete waits until the user goes on with it.
     *
     * @param exists whether a file is still there and may be read
     */
    static void restoreDownloads(
            DownloadQueue queue, Object data, boolean replace, Predicate<String> exists) {
        if (replace) for (Download download : queue.list()) queue.remove(download.id());
        for (Object each : Json.list(data)) {
            Map<?, ?> entry = Json.map(each);
            if (!usable(entry)) continue;
            String file = Json.string(entry.get("file"));
            boolean complete = file.startsWith("content://") && exists.test(file);
            queue.restore(
                    Json.string(entry.get("source")),
                    Json.string(entry.get("title")),
                    complete ? file : "",
                    complete ? Math.max(0, Json.number(entry.get("size"))) : -1);
        }
    }
}
