package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.io.InputStream;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.*;

/**
 * An account at a server with the Xtream Codes interface. Stored addresses such as xtream:live/5
 * contain neither server nor credentials, so both can change without another import.
 */
public final class XtreamSource implements IptvSource {
    /** How channels are transmitted. */
    public enum Format {
        /** Starts faster. */
        TS("ts"),
        /** Copes better with poor connections. */
        HLS("m3u8");

        private final String extension;

        Format(String extension) {
            this.extension = extension;
        }
    }

    private interface Entries {
        /**
         * @return whether the entry was usable
         */
        boolean accept(Map<String, Object> entry) throws IOException;
    }

    private static final String SCHEME = "xtream:";
    private static final String GUIDE = SCHEME + "guide";
    private static final long LIMIT = 512L << 20;
    private static final long DOCUMENT_LIMIT = 32L << 20;
    private static final int LONGEST_TEXT = 4000;
    private static final int LONGEST_LINE = 1000;
    private final Http http;
    private final XtreamAccess access;
    private final Map<String, String> headers;
    private final Format format;

    public XtreamSource(
            Http http, XtreamAccess access, Map<String, String> headers, Format format) {
        this.http = http;
        this.access = access;
        this.headers = headers;
        this.format = format;
    }

    public Set<Capability> capabilities() {
        return EnumSet.allOf(Capability.class);
    }

    public Account account(Task task) throws IOException {
        Object answer = document("", task);
        Map<String, Object> user = Json.object(answer, "user_info");
        String auth = Json.text(user, "auth");
        if (user.isEmpty() || auth.equals("0") || auth.equals("false"))
            throw new IptvException(Reason.UNAUTHORIZED);
        return new Account(
                Json.text(user, "status"),
                Json.number(user, "exp_date") * 1000,
                (int) Json.number(user, "max_connections"),
                (int) Json.number(user, "active_cons"));
    }

    @Override
    public ZoneId zone(Task task) throws IOException {
        String name = Json.text(Json.object(document("", task), "server_info"), "timezone");
        try {
            return ZoneId.of(name);
        } catch (DateTimeException unknown) {
            return ZoneId.systemDefault();
        }
    }

    public int load(CatalogSink sink, Task task) throws IOException {
        Set<String> known = new HashSet<>();
        int skipped = groups(Group.Kind.CHANNEL, "get_live_categories", sink, task);
        skipped += each("get_live_streams", entry -> channel(entry, known, sink), task);
        skipped += groups(Group.Kind.MOVIE, "get_vod_categories", sink, task);
        skipped += each("get_vod_streams", entry -> movie(entry, sink), task);
        skipped += groups(Group.Kind.SERIES, "get_series_categories", sink, task);
        skipped += each("get_series", entry -> series(entry, sink), task);
        sink.guide(GUIDE);
        return skipped;
    }

    private int groups(Group.Kind kind, String action, CatalogSink sink, Task task)
            throws IOException {
        return each(
                action,
                entry -> {
                    String id = Json.text(entry, "category_id");
                    if (id.isEmpty()) return false;
                    String name = name(entry, "category_name");
                    sink.group(new Group(kind, id, name.isEmpty() ? id : name));
                    return true;
                },
                task);
    }

    private static boolean channel(Map<String, Object> entry, Set<String> known, CatalogSink sink)
            throws IOException {
        String id = id(entry, "stream_id");
        String name = name(entry, "name");
        if (id.isEmpty() || name.isEmpty()) return false;
        if (!known.add(id)) return true;
        int days = (int) Json.number(entry, "tv_archive_duration");
        boolean archive = Json.number(entry, "tv_archive") > 0;
        sink.channel(
                new Channel(
                        id,
                        name,
                        groups(entry),
                        logo(entry, "stream_icon"),
                        (int) Math.max(0, Json.number(entry, "num")),
                        Json.text(entry, "stream_type").startsWith("radio"),
                        Names.limit(Json.text(entry, "epg_channel_id"), M3uSource.LONGEST_NAME),
                        name,
                        0,
                        archive ? new Catchup("xc", "", Math.max(1, days)) : null,
                        List.of(stream("live/" + id, name))));
        return true;
    }

    private static boolean movie(Map<String, Object> entry, CatalogSink sink) throws IOException {
        String id = id(entry, "stream_id");
        String name = name(entry, "name", "title");
        if (id.isEmpty() || name.isEmpty()) return false;
        sink.movie(
                new Movie(
                        id,
                        name,
                        groups(entry),
                        logo(entry, "stream_icon", "cover"),
                        year(entry),
                        Names.limit(Json.text(entry, "rating"), 20),
                        plot(entry),
                        Math.max(0, Json.number(entry, "duration_secs")) * 1000,
                        stream("movie/" + id + extension(entry), name),
                        time(entry, "added")));
        return true;
    }

    private static boolean series(Map<String, Object> entry, CatalogSink sink) throws IOException {
        String id = id(entry, "series_id");
        String name = name(entry, "name", "title");
        if (id.isEmpty() || name.isEmpty()) return false;
        sink.series(
                new Series(
                        id,
                        name,
                        groups(entry),
                        logo(entry, "cover", "stream_icon"),
                        year(entry),
                        Names.limit(Json.text(entry, "rating"), 20),
                        plot(entry),
                        time(entry, "last_modified", "added")));
        return true;
    }

    private static long time(Map<String, Object> entry, String... names) {
        return Math.max(0, Math.min(1L << 33, Json.number(entry, names))) * 1000;
    }

    @Override
    public Info info(Group.Kind kind, String key, Task task) throws IOException {
        boolean series = kind == Group.Kind.SERIES;
        String action =
                series ? "&action=get_series_info&series_id=" : "&action=get_vod_info&vod_id=";
        Object answer = document(action + AddressMask.encode(key), task);
        Map<String, Object> info = Json.object(answer, "info");
        return new Info(
                info.isEmpty() ? null : details(info), series ? episodes(answer) : List.of());
    }

    private static Details details(Map<String, Object> info) {
        String rating = Json.text(info, "rating");
        long half = Json.number(info, "rating_5based") * 2;
        String backdrop = "";
        for (Object each : Json.entries(info.get("backdrop_path")))
            if (backdrop.isEmpty() && each instanceof String address && web(address))
                backdrop = address;
        return new Details(
                plot(info),
                line(info, "cast", "actors"),
                line(info, "director"),
                line(info, "genre"),
                line(info, "country"),
                Names.limit(rating.isEmpty() && half > 0 ? "" + half : rating, 20),
                year(info),
                Math.max(0, Json.number(info, "duration_secs")) * 1000,
                Details.trailer(Json.text(info, "youtube_trailer", "trailer")),
                logo(info, "movie_image", "cover_big", "cover"),
                backdrop);
    }

    private static String line(Map<String, Object> info, String... names) {
        return Names.limit(Names.line(Json.text(info, names)), LONGEST_LINE);
    }

    @Override
    public List<Episode> episodes(String seriesKey, Task task) throws IOException {
        return info(Group.Kind.SERIES, seriesKey, task).episodes();
    }

    private static List<Episode> episodes(Object answer) {
        List<Episode> result = new ArrayList<>();
        Object seasons = answer instanceof Map<?, ?> map ? map.get("episodes") : null;
        // Seasons are an object by number or a list of lists; some servers do not group at all.
        for (Object season : Json.entries(seasons)) {
            if (season instanceof Map<?, ?> single && single.containsKey("id")) add(single, result);
            else
                for (Object episode : Json.entries(season))
                    if (episode instanceof Map<?, ?> entry) add(entry, result);
        }
        return result;
    }

    private static void add(Map<?, ?> episode, List<Episode> to) {
        Map<String, Object> entry = new HashMap<>();
        episode.forEach((name, value) -> entry.put((String) name, value));
        Map<String, Object> info = Json.object(entry, "info");
        String id = id(entry, "id");
        if (id.isEmpty()) return;
        String title = name(entry, "title");
        to.add(
                new Episode(
                        id,
                        (int) Json.number(entry, "season"),
                        (int) Json.number(entry, "episode_num"),
                        title,
                        plot(info),
                        logo(info, "movie_image", "cover_big"),
                        Math.max(0, Json.number(info, "duration_secs")) * 1000,
                        stream("series/" + id + extension(entry), title)));
    }

    @Override
    public Stream resolve(Stream stored) {
        String address = stored.address();
        if (address.equals(GUIDE)) return stored.withAddress(api("xmltv.php"));
        if (!address.startsWith(SCHEME)) return stored;
        int slash = address.indexOf('/');
        String kind = address.substring(SCHEME.length(), slash);
        return stored.withAddress(
                access.server()
                        + "/"
                        + kind
                        + "/"
                        + AddressMask.encode(access.user())
                        + "/"
                        + AddressMask.encode(access.password())
                        + address.substring(slash)
                        + (kind.equals("live") ? "." + format.extension : ""));
    }

    private String api(String file) {
        return access.server()
                + "/"
                + file
                + "?username="
                + AddressMask.encode(access.user())
                + "&password="
                + AddressMask.encode(access.password());
    }

    private Object document(String parameters, Task task) throws IOException {
        Content content =
                http.content(api("player_api.php") + parameters, headers, DOCUMENT_LIMIT);
        try (InputStream in = Unpacked.open(content, DOCUMENT_LIMIT, task)) {
            return Json.read(in);
        }
    }

    /**
     * @return number of damaged entries
     */
    private int each(String action, Entries entries, Task task) throws IOException {
        Content content = http.content(api("player_api.php") + "&action=" + action, headers, LIMIT);
        int[] damaged = new int[1];
        try (InputStream in = Unpacked.open(content, LIMIT, task)) {
            int skipped =
                    Json.each(
                            in,
                            entry -> {
                                if (!entries.accept(entry)) damaged[0]++;
                            });
            return skipped + damaged[0];
        } catch (IptvException failure) {
            // Servers without films or series do not know these requests at all.
            if (failure.status() == 404 && !action.startsWith("get_live")) return 0;
            throw failure;
        }
    }

    /** Becomes part of addresses, so only harmless characters are accepted. */
    private static String id(Map<String, Object> entry, String name) {
        String id = Json.text(entry, name);
        return id.matches("[A-Za-z0-9_-]{1,64}") ? id : "";
    }

    private static String extension(Map<String, Object> entry) {
        String extension = Json.text(entry, "container_extension");
        return "." + (extension.matches("[A-Za-z0-9]{1,8}") ? extension : "mp4");
    }

    private static Stream stream(String address, String name) {
        return new Stream(SCHEME + address, Names.quality(name), Map.of(), Map.of());
    }

    private static String name(Map<String, Object> entry, String... names) {
        return Names.limit(Names.line(Json.text(entry, names)), M3uSource.LONGEST_NAME);
    }

    private static List<String> groups(Map<String, Object> entry) {
        Set<String> keys = new LinkedHashSet<>();
        String id = Json.text(entry, "category_id");
        if (!id.isEmpty()) keys.add(id);
        for (Object other : Json.entries(entry.get("category_ids")))
            if (other instanceof String text && !text.trim().isEmpty()) keys.add(text.trim());
        return List.copyOf(keys);
    }

    private static String logo(Map<String, Object> entry, String... names) {
        String logo = Json.text(entry, names);
        return web(logo) ? logo : "";
    }

    private static boolean web(String address) {
        return address.length() <= 2048 && address.matches("(?i)https?://.+");
    }

    private static String plot(Map<String, Object> entry) {
        return Names.limit(Json.text(entry, "plot", "description", "overview"), LONGEST_TEXT);
    }

    private static int year(Map<String, Object> entry) {
        String date = Json.text(entry, "year", "releaseDate", "release_date", "releasedate");
        return date.matches("(19|20)\\d{2}.*") ? Integer.parseInt(date.substring(0, 4)) : 0;
    }
}
