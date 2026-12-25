package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/** A TVHeadend server. Stored addresses are relative to it and contain no login. */
public final class TvheadendSource implements IptvSource {
    private static final String SCHEME = "tvheadend:";
    private static final long LIMIT = 64L << 20;
    private static final int MOST = 100_000;
    private final Http http;
    private final String server;
    private final String login;
    private final Map<String, String> headers;

    /**
     * @param server such as http://192.168.1.5:9981, without a slash at the end
     * @param user empty if the server does not ask for a login
     */
    public TvheadendSource(
            Http http, String server, String user, String password, Map<String, String> headers) {
        this.http = http;
        this.server = server;
        this.headers = headers;
        login = HomeAddress.login(server, user, password);
    }

    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.LIVE, Capability.EPG);
    }

    private interface Entries {
        void accept(Map<String, Object> entry) throws IOException;
    }

    private void each(String kind, Entries entries, Task task) throws IOException {
        String address = login + "/api/" + kind + "/grid?start=0&limit=" + MOST;
        Content content = http.content(address, headers, LIMIT);
        try (InputStream in = Unpacked.open(content, LIMIT, task)) {
            boolean found =
                    Json.nested(
                            in,
                            List.of("entries"),
                            (name, value) -> entries.accept(Json.object(value)),
                            (name, value) -> {});
            if (!found) throw new IptvException(Reason.WRONG_FORMAT);
        }
    }

    private static String id(Map<String, Object> entry) {
        String id = Json.text(entry, "uuid");
        return id.matches("[0-9A-Za-z-]{1,64}") ? id : "";
    }

    private static boolean enabled(Map<String, Object> entry) {
        return !Json.text(entry, "enabled").equals("false");
    }

    public int load(CatalogSink sink, Task task) throws IOException {
        Set<String> tags = new HashSet<>();
        each(
                "channeltag",
                tag -> {
                    String name = Names.limit(Json.text(tag, "name"), M3uSource.LONGEST_NAME);
                    if (!enabled(tag) || name.isEmpty() || !tags.add(id(tag))) return;
                    sink.group(new Group(Group.Kind.CHANNEL, id(tag), name));
                },
                task);
        int[] skipped = new int[1];
        each(
                "channel",
                channel -> {
                    if (enabled(channel) && !channel(channel, tags, sink)) skipped[0]++;
                },
                task);
        sink.guide(SCHEME + "xmltv/channels");
        return skipped[0];
    }

    private boolean channel(Map<String, Object> entry, Set<String> tags, CatalogSink sink)
            throws IOException {
        String id = id(entry);
        String name = Names.limit(Names.line(Json.text(entry, "name")), M3uSource.LONGEST_NAME);
        if (id.isEmpty() || name.isEmpty()) return false;
        List<String> groups = new ArrayList<>();
        for (Object each : Json.entries(entry.get("tags")))
            if (each instanceof String tag && tags.contains(tag)) groups.add(tag);
        String icon = Json.text(entry, "icon_public_url", "icon");
        if (icon.matches("/?imagecache/\\d+")) icon = server + "/" + icon.replaceFirst("^/", "");
        sink.channel(
                new Channel(
                        id,
                        name,
                        groups,
                        icon.length() <= 2048 && icon.matches("(?i)https?://.+") ? icon : "",
                        (int) Math.max(0, Math.min(99_999, Json.number(entry, "number"))),
                        false,
                        id,
                        name,
                        0,
                        null,
                        List.of(
                                new Stream(
                                        SCHEME + "stream/channel/" + id,
                                        Names.quality(name),
                                        Map.of(),
                                        Map.of()))));
        return true;
    }

    @Override
    public Stream resolve(Stream stored) {
        String address = stored.address();
        return address.startsWith(SCHEME)
                ? stored.withAddress(login + "/" + address.substring(SCHEME.length()))
                : stored;
    }
}
