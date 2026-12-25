package dev.kadr;

import dev.kadr.sources.*;

import java.util.*;

/** Saved servers with their logins. Every method blocks. */
final class ServersSync implements SyncPart {
    private static final String SERVER = "server";
    private final NetworkServers servers;
    private final Runnable changed;

    /**
     * @param changed called after servers were changed
     */
    ServersSync(NetworkServers servers, Runnable changed) {
        this.servers = servers;
        this.changed = changed;
    }

    @Override
    public Set<String> types() {
        return Set.of(SERVER);
    }

    @Override
    public Content collect() {
        List<SyncItem> items = new ArrayList<>();
        boolean complete = true;
        for (Server server : servers.list()) {
            Login login = servers.login(server.id());
            if (servers.unreadable(server.id())) {
                complete = false;
                continue;
            }
            items.add(
                    new SyncItem(
                            SERVER,
                            String.valueOf(server.id()),
                            Arrays.asList(
                                    server.kind().name(),
                                    server.name(),
                                    server.address(),
                                    login.user(),
                                    login.password())));
        }
        return new Content(items, complete);
    }

    /** Null if the app itself would not have written it. */
    private static Server server(SyncItem item) {
        List<?> data = Json.list(item.data());
        if (!item.type().equals(SERVER) || data.size() != 5) return null;
        Map<String, Object> entry = new HashMap<>();
        entry.put("id", item.id());
        entry.put("kind", data.get(0));
        entry.put("name", data.get(1));
        entry.put("address", data.get(2));
        List<Server> checked = NetworkArchive.servers(List.of(entry));
        return checked.isEmpty() ? null : checked.get(0);
    }

    private static Login login(SyncItem item) {
        List<?> data = Json.list(item.data());
        return new Login(Json.string(data.get(3)), Json.string(data.get(4)));
    }

    @Override
    public void apply(List<SyncItem> changes, List<SyncItem> removed) {
        for (SyncItem item : removed) servers.remove(Long.parseLong(item.id()));
        for (SyncItem item : changes) {
            Server server = server(item);
            if (server != null) servers.save(server, login(item));
        }
        changed.run();
    }

    /**
     * Before the first exchange: a server that was also added on another device takes over its
     * number, so that it does not appear twice.
     *
     * @param used numbers that videos of this device refer to
     * @return new numbers by old ones
     */
    Map<Long, Long> join(List<SyncItem> others, Set<Long> used) {
        Map<Long, Long> result = new HashMap<>();
        for (SyncItem item : others) {
            Server other = server(item);
            if (other == null || servers.find(other.id()) != null) continue;
            for (Server own : servers.list()) {
                boolean same =
                        own.kind() == other.kind()
                                && own.address().equals(other.address())
                                && servers.login(own.id()).user().equals(login(item).user());
                if (!same || used.contains(own.id()) || result.containsKey(own.id())) continue;
                servers.save(
                        new Server(other.id(), own.kind(), own.name(), own.address()),
                        servers.login(own.id()));
                servers.remove(own.id());
                result.put(own.id(), other.id());
                break;
            }
        }
        if (!result.isEmpty()) changed.run();
        return result;
    }
}
