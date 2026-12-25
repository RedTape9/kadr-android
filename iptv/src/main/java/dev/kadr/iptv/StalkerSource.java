package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Stalker or Ministra portal. What is stored are the portal's commands; the address of a stream
 * is only valid for a short time and fetched right before playback.
 */
public final class StalkerSource implements IptvSource {
    private static final String SCHEME = "stalker:";
    private static final String GUIDE = SCHEME + "guide";
    private static final String MAC = "{mac}";
    private static final int MOST_PAGES = 1000;
    private static final int LONGEST_TEXT = 4000;
    private static final Pattern ADDRESS =
            Pattern.compile("(?:https?|rtsp|rtmp|rtp|udp|mms)://\\S+", Pattern.CASE_INSENSITIVE);
    private final StalkerSession session;

    /** Sessions are meant to be shared, so that not every request has to sign in. */
    public StalkerSource(StalkerSession session) {
        this.session = session;
    }

    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.LIVE, Capability.VOD, Capability.SERIES, Capability.EPG);
    }

    @Override
    public Account account(Task task) throws IOException {
        Map<String, Object> profile = session.signIn(task);
        boolean blocked = Json.number(profile, "blocked") == 1;
        if (Json.text(profile, "id").isEmpty() && !blocked)
            throw new IptvException(Reason.UNAUTHORIZED);
        Object info = session.ask("account_info", "get_main_info", task);
        // Many portals keep the end of the subscription in the field for the phone number.
        String end =
                Json.text(Json.object(info, "js"), "end_date", "expire_billing_date", "phone");
        if (end.isEmpty()) end = Json.text(profile, "expire_billing_date");
        return new Account(blocked ? "Blocked" : "Active", time(end), 0, 0);
    }

    /** Such as "2026-01-31 12:00:00"; 0 if it is something else. */
    private static long time(String text) {
        Matcher date = Pattern.compile("((?:19|20)\\d{2}-\\d{2}-\\d{2}).*").matcher(text);
        try {
            return date.matches()
                    ? LocalDate.parse(date.group(1))
                            .atStartOfDay(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                    : 0;
        } catch (DateTimeException impossible) {
            return 0;
        }
    }

    public int load(CatalogSink sink, Task task) throws IOException {
        int[] skipped = new int[1];
        groups(Group.Kind.CHANNEL, "itv", "get_genres", sink, task);
        boolean found =
                session.request(
                        "itv",
                        "get_all_channels",
                        task,
                        in ->
                                Json.nested(
                                        in,
                                        List.of("js", "data"),
                                        (name, value) -> {
                                            if (!channel(Json.object(value), sink)) skipped[0]++;
                                        },
                                        (name, value) -> {}));
        if (!found) throw new IptvException(Reason.WRONG_FORMAT);
        Map<String, String> categories =
                groups(Group.Kind.MOVIE, "vod", "get_categories", sink, task);
        skipped[0] +=
                pages(
                        "vod",
                        "",
                        entry -> {
                            String category = Json.text(entry, "category_id");
                            // The same categories hold films and series.
                            if (seasons(entry) && categories.containsKey(category))
                                sink.group(
                                        new Group(
                                                Group.Kind.SERIES,
                                                category,
                                                categories.remove(category)));
                            return video(entry, sink);
                        },
                        task);
        groups(Group.Kind.SERIES, "series", "get_categories", sink, task);
        skipped[0] += pages("series", "", entry -> series(entry, sink), task);
        sink.guide(GUIDE);
        return skipped[0];
    }

    private static boolean seasons(Map<String, Object> entry) {
        return !Json.entries(entry.get("series")).isEmpty();
    }

    /** Titles by key. */
    private Map<String, String> groups(Group.Kind kind, String type, String action, CatalogSink sink, Task task)
            throws IOException {
        Object answer = session.ask(type, action, task);
        Object list = answer instanceof Map<?, ?> map ? map.get("js") : null;
        Map<String, String> titles = new HashMap<>();
        for (Object each : Json.entries(list)) {
            Map<String, Object> entry = Json.object(each);
            String id = Json.text(entry, "id");
            // The star stands for everything.
            if (id.isEmpty() || id.equals("*")) continue;
            String title = text(entry, "title");
            if (kind == Group.Kind.SERIES && type.equals("series")) id = "s" + id;
            titles.put(id, title.isEmpty() ? id : title);
            sink.group(new Group(kind, id, titles.get(id)));
        }
        return titles;
    }

    private interface Entries {
        /**
         * @return whether the entry was usable
         */
        boolean accept(Map<String, Object> entry) throws IOException;
    }

    /** Portals only hand out a few entries at a time. */
    private int pages(String type, String filter, Entries entries, Task task) throws IOException {
        int skipped = 0;
        long read = 0;
        for (int page = 1; page <= MOST_PAGES; page++) {
            Object answer =
                    session.ask(
                            type,
                            "get_ordered_list" + filter + "&category=*&sortby=added&p=" + page,
                            task);
            Map<String, Object> js = Json.object(answer, "js");
            Collection<?> data = Json.entries(js.get("data"));
            for (Object each : data) if (!entries.accept(Json.object(each))) skipped++;
            read += data.size();
            if (data.isEmpty() || read >= Json.number(js, "total_items")) return skipped;
        }
        return skipped;
    }

    private boolean channel(Map<String, Object> entry, CatalogSink sink) throws IOException {
        String id = Json.text(entry, "id");
        String name = text(entry, "name");
        String command = Json.text(entry, "cmd");
        if (id.isEmpty() || name.isEmpty() || command.isEmpty()) return false;
        String genre = Json.text(entry, "tv_genre_id");
        sink.channel(
                new Channel(
                        id,
                        name,
                        genre.isEmpty() ? List.of() : List.of(genre),
                        logo(Json.text(entry, "logo")),
                        (int) Math.max(0, Math.min(99_999, Json.number(entry, "number"))),
                        false,
                        "stalker." + id,
                        name,
                        0,
                        null,
                        List.of(stream("itv", command, "", name))));
        return true;
    }

    private String logo(String logo) {
        if (logo.isEmpty() || logo.length() > 2000) return "";
        if (logo.matches("(?i)https?://.+")) return logo;
        return session.access().root() + "/misc/logos/320/" + AddressMask.encode(logo);
    }

    /** A film, or one season of a series. */
    private boolean video(Map<String, Object> entry, CatalogSink sink) throws IOException {
        String id = Json.text(entry, "id");
        String name = text(entry, "name");
        String command = Json.text(entry, "cmd");
        if (id.isEmpty() || name.isEmpty()) return false;
        if (seasons(entry)) {
            Series series = series(entry, "v" + id, Json.text(entry, "category_id"));
            sink.series(series);
            for (Episode episode : episodes(id, 1, command, Json.entries(entry.get("series"))))
                sink.episode(series.key(), episode);
            return true;
        }
        if (command.isEmpty()) return false;
        String category = Json.text(entry, "category_id");
        sink.movie(
                new Movie(
                        id,
                        name,
                        category.isEmpty() ? List.of() : List.of(category),
                        logo(Json.text(entry, "screenshot_uri", "pic")),
                        year(entry),
                        rating(entry),
                        plot(entry),
                        Math.max(0, Json.number(entry, "time")) * 60_000,
                        stream("vod", command, "", name),
                        time(Json.text(entry, "added"))));
        return true;
    }

    private boolean series(Map<String, Object> entry, CatalogSink sink) throws IOException {
        String id = Json.text(entry, "id");
        if (id.isEmpty() || text(entry, "name").isEmpty()) return false;
        String category = Json.text(entry, "category_id");
        sink.series(series(entry, "s" + id, category.isEmpty() ? "" : "s" + category));
        return true;
    }

    private Series series(Map<String, Object> entry, String key, String category) {
        return new Series(
                key,
                text(entry, "name"),
                category.isEmpty() ? List.of() : List.of(category),
                logo(Json.text(entry, "screenshot_uri", "pic")),
                year(entry),
                rating(entry),
                plot(entry),
                time(Json.text(entry, "added")));
    }

    @Override
    public List<Episode> episodes(String seriesKey, Task task) throws IOException {
        // The others came with the catalog.
        if (!seriesKey.startsWith("s")) return List.of();
        List<Episode> result = new ArrayList<>();
        String movie = AddressMask.encode(seriesKey.substring(1));
        pages(
                "series",
                "&movie_id=" + movie + "&season_id=0&episode_id=0",
                entry -> {
                    String id = Json.text(entry, "id");
                    String digits = text(entry, "name").replaceAll("\\D+", " ").trim();
                    int season =
                            digits.matches("\\d{1,4}")
                                    ? Integer.parseInt(digits)
                                    : result.isEmpty() ? 1 : result.get(result.size() - 1).season() + 1;
                    result.addAll(
                            episodes(
                                    id,
                                    season,
                                    Json.text(entry, "cmd"),
                                    Json.entries(entry.get("series"))));
                    return true;
                },
                task);
        return result;
    }

    private List<Episode> episodes(String id, int season, String command, Collection<?> numbers) {
        List<Episode> result = new ArrayList<>();
        for (Object each : numbers)
            if (each instanceof String number && number.matches("\\d{1,5}"))
                result.add(
                        new Episode(
                                id + "/" + number,
                                season,
                                Integer.parseInt(number),
                                "",
                                "",
                                "",
                                0,
                                stream("vod", command, number, "")));
        return result;
    }

    private static String text(Map<String, Object> entry, String name) {
        return Names.limit(Names.line(Json.text(entry, name)), M3uSource.LONGEST_NAME);
    }

    private static String plot(Map<String, Object> entry) {
        return Names.limit(Json.text(entry, "description", "descr"), LONGEST_TEXT);
    }

    private static String rating(Map<String, Object> entry) {
        return Names.limit(Json.text(entry, "rating_imdb", "rating_kinopoisk"), 20);
    }

    private static int year(Map<String, Object> entry) {
        String year = Json.text(entry, "year");
        return year.matches("(19|20)\\d{2}.*") ? Integer.parseInt(year.substring(0, 4)) : 0;
    }

    /**
     * @param episode number within the command, or empty
     */
    private Stream stream(String type, String command, String episode, String name) {
        String hidden =
                command.replace(session.access().mac(), MAC)
                        .replace(AddressMask.encode(session.access().mac()), MAC);
        return new Stream(
                SCHEME + type + "/" + episode + "/" + AddressMask.encode(hidden),
                Names.quality(name),
                Map.of(),
                Map.of());
    }

    @Override
    public boolean temporary(Stream stored) {
        return stored.address().startsWith(SCHEME);
    }

    @Override
    public Stream open(Stream stored, Task task) throws IOException {
        if (!temporary(stored)) return stored;
        String[] parts = stored.address().substring(SCHEME.length()).split("/", 3);
        String command =
                parts[2].replace(
                        AddressMask.encode(MAC), AddressMask.encode(session.access().mac()));
        Object answer =
                session.ask(
                        parts[0],
                        "create_link&cmd="
                                + command
                                + "&series="
                                + parts[1]
                                + "&forced_storage=0&disable_ad=0&download=0",
                        task);
        Matcher address = ADDRESS.matcher(Json.text(Json.object(answer, "js"), "cmd"));
        // Portals name a player in front of the address, and nothing if they refuse.
        if (!address.find()) throw new IptvException(Reason.SERVER_ERROR);
        return stored.withAddress(address.group());
    }

    @Override
    public void keepAlive(Task task) throws IOException {
        session.ask(
                "watchdog", "get_events&init=0&cur_play_type=1&event_active_id=0", task);
    }

    @Override
    public Guide guide(String address) {
        return address.equals(GUIDE) ? this::guide : null;
    }

    private int guide(GuideSink sink, Task task) throws IOException {
        int[] skipped = new int[1];
        boolean found =
                session.request(
                        "itv",
                        "get_epg_info&period=168",
                        task,
                        in ->
                                Json.nested(
                                        in,
                                        List.of("js", "data"),
                                        (channel, programmes) -> {
                                            for (Object each : Json.entries(programmes))
                                                if (!programme(channel, Json.object(each), sink))
                                                    skipped[0]++;
                                        },
                                        (name, value) -> {}));
        if (!found) throw new IptvException(Reason.WRONG_FORMAT);
        return skipped[0];
    }

    private static boolean programme(String channel, Map<String, Object> entry, GuideSink sink)
            throws IOException {
        long start = Json.number(entry, "start_timestamp") * 1000;
        long stop = Json.number(entry, "stop_timestamp") * 1000;
        String title = text(entry, "name");
        if (start <= 0 || title.isEmpty()) return false;
        sink.programme(
                new Programme(
                        "stalker." + channel,
                        start,
                        stop > start ? stop : 0,
                        title,
                        "",
                        plot(entry),
                        text(entry, "category"),
                        "",
                        ""));
        return true;
    }
}
