package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * A set-top box with Enigma2, reached through its web interface OpenWebif. Stored addresses only
 * contain the reference of the channel, so neither the login nor the address of the box.
 */
public final class Enigma2Source implements IptvSource {
    private static final String SCHEME = "enigma2:";
    private static final String GUIDE = SCHEME + "guide";
    private static final int PORT = 8001;
    private static final long LIMIT = 128L << 20;
    private static final int LONGEST_TEXT = 2000;
    private final Http http;
    private final String server;
    private final String login;
    private final String streams;
    private final Map<String, String> headers;

    /**
     * @param server such as http://192.168.1.5, without a slash at the end
     * @param user empty if the box does not ask for a login
     */
    public Enigma2Source(
            Http http, String server, String user, String password, Map<String, String> headers) {
        this.http = http;
        this.server = server;
        this.headers = headers;
        login = HomeAddress.login(server, user, password);
        // Channels come from a server of their own, always without encryption.
        String host = HomeAddress.host(server).replaceFirst("^https:", "http:");
        streams = HomeAddress.login(host, user, password) + ":" + PORT + "/";
    }

    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.LIVE, Capability.EPG);
    }

    private interface Entries {
        void accept(Map<String, Object> entry) throws IOException;
    }

    private void each(String request, String list, Entries entries, Task task) throws IOException {
        Content content = http.content(login + "/api/" + request, headers, LIMIT);
        try (InputStream in = Unpacked.open(content, LIMIT, task)) {
            Json.nested(
                    in,
                    List.of(list),
                    (name, value) -> entries.accept(Json.object(value)),
                    (name, value) -> {});
        }
    }

    public int load(CatalogSink sink, Task task) throws IOException {
        int[] counts = new int[2];
        Set<String> known = new HashSet<>();
        each(
                "getallservices",
                "services",
                bouquet -> {
                    String title = Names.limit(Json.text(bouquet, "servicename"), M3uSource.LONGEST_NAME);
                    String key = Names.search(title);
                    sink.group(new Group(Group.Kind.CHANNEL, key, title));
                    for (Object each : Json.entries(bouquet.get("subservices"))) {
                        EnigmaService service =
                                EnigmaService.parse(
                                        Json.text(Json.object(each), "servicereference"));
                        String name =
                                Names.limit(
                                        Names.line(Json.text(Json.object(each), "servicename")),
                                        M3uSource.LONGEST_NAME);
                        if (service != null && service.marker()) continue;
                        if (service == null || name.isEmpty()) counts[1]++;
                        else if (known.add(key + "\n" + service.reference() + service.address())) {
                            counts[0]++;
                            channel(service, name, key, counts[0], sink);
                        }
                    }
                },
                task);
        if (counts[0] == 0) throw new IptvException(Reason.EMPTY);
        sink.guide(GUIDE);
        return counts[1];
    }

    private void channel(
            EnigmaService service, String name, String group, int number, CatalogSink sink)
            throws IOException {
        String reference = service.reference();
        String address = ListAddress.complete(service.address(), "");
        String picon = reference.substring(0, reference.length() - 1).replace(':', '_');
        sink.channel(
                new Channel(
                        // The same channel may be part of several bouquets.
                        group + "/" + (address == null ? reference : Names.search(name)),
                        name,
                        List.of(group),
                        server + "/picon/" + picon + ".png",
                        number,
                        service.radio(),
                        "enigma2." + reference,
                        name,
                        0,
                        null,
                        List.of(
                                new Stream(
                                        address == null ? SCHEME + reference : address,
                                        Names.quality(name),
                                        Map.of(),
                                        Map.of()))));
    }

    @Override
    public Stream resolve(Stream stored) {
        String address = stored.address();
        if (!address.startsWith(SCHEME)) return stored;
        return stored.withAddress(streams + address.substring(SCHEME.length()));
    }

    @Override
    public Guide guide(String address) {
        return address.equals(GUIDE) ? this::guide : null;
    }

    private int guide(GuideSink sink, Task task) throws IOException {
        List<String> bouquets = new ArrayList<>();
        each(
                "getservices",
                "services",
                entry -> {
                    String reference = Json.text(entry, "servicereference");
                    if (!reference.isEmpty()) bouquets.add(reference);
                },
                task);
        int[] skipped = new int[1];
        for (String bouquet : bouquets)
            each(
                    "epgmulti?bRef=" + AddressMask.encode(bouquet),
                    "events",
                    entry -> {
                        if (!programme(entry, sink)) skipped[0]++;
                    },
                    task);
        return skipped[0];
    }

    private static boolean programme(Map<String, Object> entry, GuideSink sink)
            throws IOException {
        EnigmaService service = EnigmaService.parse(Json.text(entry, "sref"));
        long start = Json.number(entry, "begin_timestamp") * 1000;
        long length = Json.number(entry, "duration_sec") * 1000;
        String title = Names.limit(Json.text(entry, "title"), M3uSource.LONGEST_NAME);
        if (service == null || start <= 0 || title.isEmpty()) return false;
        sink.programme(
                new Programme(
                        "enigma2." + service.reference(),
                        start,
                        length > 0 ? start + length : 0,
                        title,
                        Names.limit(Json.text(entry, "shortdesc"), M3uSource.LONGEST_NAME),
                        Names.limit(Json.text(entry, "longdesc"), LONGEST_TEXT),
                        Names.limit(Json.text(entry, "genre"), M3uSource.LONGEST_NAME),
                        "",
                        ""));
        return true;
    }
}
