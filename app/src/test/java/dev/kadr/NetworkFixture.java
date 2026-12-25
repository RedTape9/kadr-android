package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import java.util.*;
import java.util.function.Consumer;

/** {@link Network} without threads, with a local WebDAV server and readable secrets. */
final class NetworkFixture implements AutoCloseable {
    static final Login LOGIN = new Login("anna", "topsecret");
    final MemorySecrets secrets = new MemorySecrets();
    final FileServer server = new FileServer();
    final Database database;
    final Network network;

    /** What shares contain, by address. */
    final Map<String, List<ShareSource.Item>> shares = new HashMap<>();

    NetworkFixture(Context context) throws Exception {
        this(context, Runnable::run);
    }

    NetworkFixture(Context context, java.util.concurrent.Executor reports) throws Exception {
        database = new Database(context, () -> new Contents(List.of(), Map.of()));
        network =
                new Network(database, secrets, new Web(2000, 5000), this::browse, Runnable::run, reports);
        server.handler =
                request ->
                        request.method().equals("PROPFIND")
                                ? FileServer.Answer.text(207, folder(request.path()))
                                : null;
    }

    private List<ShareSource.Item> browse(String address, Login login, Task task)
            throws SourceException {
        List<ShareSource.Item> items = shares.get(address);
        if (items == null) throw new SourceException(SourceException.Reason.UNREACHABLE);
        return items;
    }

    private String folder(String path) {
        StringBuilder result = new StringBuilder("<multistatus xmlns=\"DAV:\">");
        Set<String> names = new TreeSet<>();
        for (String file : server.files.keySet())
            if (file.startsWith(path)) {
                String rest = file.substring(path.length());
                int slash = rest.indexOf('/');
                names.add(slash < 0 ? rest : rest.substring(0, slash + 1));
            }
        for (String name : names) {
            byte[] file = server.files.get(path + name);
            result.append("<response><href>").append(path).append(name).append("</href>");
            if (file == null) result.append("<collection/>");
            else result.append("<getcontentlength>").append(file.length).append("</getcontentlength>");
            result.append("</response>");
        }
        return result + "</multistatus>";
    }

    /** The result or the reason of the failure. */
    Object await(Consumer<NetworkListener<Object>> call) {
        List<Object> result = new ArrayList<>();
        call.accept(
                new NetworkListener<>() {
                    public void done(Object value) {
                        result.add(value);
                    }

                    public void failed(SourceException failure) {
                        result.add(failure.reason());
                    }
                });
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Callbacks", 1, result.size());
        return result.get(0);
    }

    @SuppressWarnings("unchecked")
    static <T> NetworkListener<T> to(NetworkListener<Object> listener) {
        return (NetworkListener<T>) listener;
    }

    ServerDraft draft(String name) {
        return new ServerDraft(ServerKind.WEBDAV, name, server.root + "/dav", LOGIN);
    }

    Server save(ServerDraft draft) {
        return (Server) await(result -> network.save(draft, to(result)));
    }

    @SuppressWarnings("unchecked")
    List<Server> servers() {
        return (List<Server>) await(result -> network.servers(to(result)));
    }

    public void close() {
        server.close();
        database.close();
    }
}
