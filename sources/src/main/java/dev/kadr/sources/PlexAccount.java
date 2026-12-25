package dev.kadr.sources;

import dev.kadr.iptv.Json;
import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.util.*;

/**
 * Signs in at plex.tv without a password: the user confirms a short code in the browser. After
 * that, the account names its servers.
 */
public final class PlexAccount {
    /** Where the user enters the code. */
    public static final String LINK = "https://plex.tv/link";

    public static final String SERVICE = "https://plex.tv/api/v2";
    private static final int PATIENCE = 4000;

    public record Pin(String id, String code) {}

    /**
     * @param addresses to try, the best ones first
     */
    public record PlexServer(String name, String token, List<String> addresses) {
        @Override
        public String toString() {
            return "PlexServer";
        }
    }

    private final Web web;
    private final String service;
    private final String device;

    /**
     * @param service {@link #SERVICE}, except in tests
     * @param device identifies this installation and stays the same during the sign-in
     */
    public PlexAccount(Web web, String service, String device) {
        this.web = web;
        this.service = service;
        this.device = device;
    }

    static Map<String, String> headers(String device, String token) {
        Map<String, String> result = new HashMap<>();
        result.put("Accept", "application/json");
        result.put("X-Plex-Product", "Kadr");
        result.put("X-Plex-Client-Identifier", device);
        if (!token.isEmpty()) result.put("X-Plex-Token", token);
        return result;
    }

    private Object ask(String method, String path, String token, Task task) throws SourceException {
        String body = method.equals("POST") ? "" : null;
        try (Web.Reply reply =
                web.send(method, service + path, headers(device, token), body, task)) {
            return Json.read(Web.limited(reply.body(), Web.LISTING));
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) throws SourceException {
        if (value instanceof Map<?, ?> map) return (Map<String, Object>) map;
        throw new SourceException(Reason.WRONG_FORMAT);
    }

    public Pin start(Task task) throws SourceException {
        Map<String, Object> pin = object(ask("POST", "/pins", "", task));
        String id = Json.text(pin, "id"), code = Json.text(pin, "code");
        if (!id.matches("\\d+") || !code.matches("\\w{4,8}")) throw new SourceException(Reason.WRONG_FORMAT);
        return new Pin(id, code);
    }

    /**
     * Asks once whether the code was entered.
     *
     * @return the token of the account, or empty as long as the user has not done it
     * @throws SourceException with NOT_FOUND once the code has expired
     */
    public String token(Pin pin, Task task) throws SourceException {
        return Json.text(object(ask("GET", "/pins/" + pin.id, "", task)), "authToken");
    }

    public List<PlexServer> servers(String token, Task task) throws SourceException {
        List<PlexServer> result = new ArrayList<>();
        for (Object each : Json.entries(ask("GET", "/resources?includeHttps=1&includeRelay=0", token, task))) {
            Map<String, Object> resource = object(each);
            String own = Json.text(resource, "accessToken");
            if (!Json.text(resource, "provides").contains("server") || own.isEmpty()) continue;
            result.add(new PlexServer(Json.text(resource, "name"), own, addresses(resource)));
        }
        return result;
    }

    private static List<String> addresses(Map<String, Object> resource) throws SourceException {
        List<String> near = new ArrayList<>(), far = new ArrayList<>(), plain = new ArrayList<>();
        for (Object each : Json.entries(resource.get("connections"))) {
            Map<String, Object> connection = object(each);
            boolean local = Json.text(connection, "local").equals("true");
            String host = Json.text(connection, "address"), port = Json.text(connection, "port");
            (local ? near : far).add(Json.text(connection, "uri"));
            // Some routers do not look up names that lead to private addresses.
            if (local && host.matches("[0-9.]{7,15}") && port.matches("\\d{1,5}"))
                plain.add("http://" + host + ":" + port);
        }
        List<String> result = new ArrayList<>(near);
        result.addAll(plain);
        result.addAll(far);
        result.removeIf(address -> !address.matches("https?://[\\w.:\\[\\]-]+"));
        return result;
    }

    /** The first address that answers from here. */
    public String reachable(PlexServer server, Task task) throws SourceException {
        Web quick = new Web(PATIENCE, PATIENCE);
        for (String address : server.addresses)
            try {
                quick.send("GET", address + "/identity", headers(device, ""), null, task).close();
                return address;
            } catch (SourceException failure) {
                if (failure.reason() == Reason.CANCELLED) throw failure;
            }
        throw new SourceException(Reason.UNREACHABLE);
    }
}
