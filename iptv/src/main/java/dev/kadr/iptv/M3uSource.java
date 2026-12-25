package dev.kadr.iptv;

import java.io.IOException;
import java.io.InputStream;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A channel list in any known format, which may also contain films and episodes. */
public final class M3uSource implements IptvSource {
    /** Enough for lists with some hundred thousand entries. */
    public static final long LIMIT = 512L << 20;

    static final int LONGEST_NAME = 300;
    private static final int MOST_GROUPS = 20;
    private static final int LONGEST_LOGO = 2048;
    private static final Pattern EPISODE =
            Pattern.compile(
                    "(.{1,200}?)[\\s._\\-(\\[]*\\b(?:s(\\d{1,3})[\\s._-]{0,3}e(\\d{1,4})|(\\d{1,2})x(\\d{2,3}))\\b"
                            + "[)\\]]?[\\s._:-]*(.*)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR = Pattern.compile(".*\\(((?:19|20)\\d{2})\\).*");
    private static final Pattern FILE =
            Pattern.compile(".*\\.(mp4|mkv|avi|mov|wmv|m4v|mpg|mpeg|webm)", Pattern.CASE_INSENSITIVE);
    private final Content content;
    private final String address;
    private final AddressMask mask;
    private final Http http;
    private final Map<String, String> headers;

    /**
     * @param address where the content comes from, or empty for files and pasted text
     */
    public M3uSource(Content content, String address) {
        this(content, address, null, Map.of());
    }

    /** A list on a server. */
    public M3uSource(Http http, String address, Map<String, String> headers) {
        this(http.content(address, headers, LIMIT), address, http, headers);
    }

    private M3uSource(
            Content content, String address, Http http, Map<String, String> headers) {
        this.http = http;
        this.headers = headers;
        this.content = content;
        this.address = address;
        mask = AddressMask.of(address);
    }

    public Set<Capability> capabilities() {
        return EnumSet.allOf(Capability.class);
    }

    /** Lists of an account name its server, which knows the zone. */
    @Override
    public ZoneId zone(Task task) throws IOException {
        XtreamAccess account = XtreamAccess.parse(address).orElse(null);
        return account == null || http == null
                ? ZoneId.systemDefault()
                : new XtreamSource(http, account, headers, XtreamSource.Format.TS).zone(task);
    }

    public Stream resolve(Stream stored) {
        return stored.withAddress(mask.reveal(stored.address()));
    }

    public int load(CatalogSink sink, Task task) throws IOException {
        try (InputStream in = Unpacked.open(content, LIMIT, task)) {
            return ListFormats.read(in, address, new Interpreter(sink));
        }
    }

    /** Gives the attributes their meaning. */
    private final class Interpreter implements M3uReader.Handler {
        private final CatalogSink sink;
        private final StableKeys channels = new StableKeys();
        private final StableKeys movies = new StableKeys();
        private final StableKeys episodes = new StableKeys();
        private final Set<Group> groups = new HashSet<>();
        private final Set<String> series = new HashSet<>();
        private Map<String, String> defaults = Map.of();

        Interpreter(CatalogSink sink) {
            this.sink = sink;
        }

        public void header(Map<String, String> attributes) throws IOException {
            defaults = attributes;
            String guides = first(attributes, "url-tvg", "x-tvg-url", "tvg-url");
            for (String guide : guides.split(","))
                if (guide.trim().matches("(?i)https?://.+")) sink.guide(mask.hide(guide.trim()));
        }

        public void entry(M3uReader.Entry entry) throws IOException {
            String name = name(entry);
            String path = path(entry.address());
            boolean radio = entry.attributes().getOrDefault("radio", "").matches("(?i)true|1|yes");
            boolean file = path.contains("/series/") || path.contains("/movie/") || FILE.matcher(path).matches();
            Matcher episode = EPISODE.matcher(name);
            if (radio || !file) channel(entry, name, radio);
            else if (!path.contains("/movie/") && episode.matches()) episode(entry, episode);
            else movie(entry, name);
        }

        private void channel(M3uReader.Entry entry, String name, boolean radio) throws IOException {
            Map<String, String> attributes = entry.attributes();
            List<String> groups = groups(Group.Kind.CHANNEL, entry);
            String guide = Names.limit(attributes.getOrDefault("tvg-id", ""), LONGEST_NAME);
            String guideName = attributes.getOrDefault("tvg-name", "");
            sink.channel(
                    new Channel(
                            channels.channel(guide, name, String.join(";", groups)),
                            name,
                            groups,
                            logo(attributes),
                            number(first(attributes, "tvg-chno", "channel-number", "ch-number")),
                            radio,
                            guide,
                            guideName.isEmpty() ? name : Names.limit(guideName, LONGEST_NAME),
                            shift(attributes),
                            catchup(attributes),
                            List.of(stream(entry, name))));
        }

        private void movie(M3uReader.Entry entry, String name) throws IOException {
            Matcher year = YEAR.matcher(name);
            sink.movie(
                    new Movie(
                            movies.unique("", name),
                            name,
                            groups(Group.Kind.MOVIE, entry),
                            logo(entry.attributes()),
                            year.matches() ? Integer.parseInt(year.group(1)) : 0,
                            "",
                            "",
                            duration(entry),
                            stream(entry, name)));
        }

        private void episode(M3uReader.Entry entry, Matcher parts) throws IOException {
            String title = parts.group(1).trim();
            String key = Names.search(title);
            String logo = logo(entry.attributes());
            if (series.add(key))
                sink.series(
                        new Series(key, title, groups(Group.Kind.SERIES, entry), logo, 0, "", ""));
            boolean letters = parts.group(2) != null;
            int season = Integer.parseInt(parts.group(letters ? 2 : 4));
            int number = Integer.parseInt(parts.group(letters ? 3 : 5));
            sink.episode(
                    key,
                    new Episode(
                            episodes.unique(key, season + "x" + number),
                            season,
                            number,
                            parts.group(6).trim(),
                            "",
                            logo,
                            duration(entry),
                            stream(entry, parts.group())));
        }

        /** Several groups are separated by semicolons. */
        private List<String> groups(Group.Kind kind, M3uReader.Entry entry) throws IOException {
            String titles = entry.attributes().getOrDefault("group-title", "");
            if (titles.isEmpty()) titles = entry.group();
            Set<String> keys = new LinkedHashSet<>();
            for (String part : titles.split(";")) {
                String title = Names.limit(part.trim(), LONGEST_NAME);
                if (title.isEmpty() || keys.size() == MOST_GROUPS) continue;
                Group group = new Group(kind, Names.search(title), title);
                if (keys.add(group.key()) && groups.add(new Group(kind, group.key(), "")))
                    sink.group(group);
            }
            return List.copyOf(keys);
        }

        private Stream stream(M3uReader.Entry entry, String name) {
            return new Stream(
                    mask.hide(entry.address()),
                    Names.quality(name),
                    entry.headers(),
                    entry.options());
        }

        private Catchup catchup(Map<String, String> own) {
            String mode = first(own, "catchup", "catchup-type");
            if (mode.isEmpty()) mode = first(defaults, "catchup", "catchup-type");
            String days = first(own, "catchup-days", "timeshift", "tvg-rec");
            if (days.isEmpty()) days = first(defaults, "catchup-days", "timeshift", "tvg-rec");
            String source = first(own, "catchup-source");
            if (source.isEmpty()) source = first(defaults, "catchup-source");
            // Older lists only name the days, which always meant this notation.
            if (mode.isEmpty() && number(days) > 0) mode = "shift";
            mode = mode.toLowerCase(Locale.ROOT);
            boolean none = mode.isEmpty() || Set.of("0", "false", "none", "no").contains(mode);
            return none
                    ? null
                    : new Catchup(Names.limit(mode, 40), mask.hide(source), Math.max(1, number(days)));
        }

        /** Hours, possibly with a fraction. */
        private int shift(Map<String, String> attributes) {
            String hours = first(attributes, "tvg-shift");
            if (hours.isEmpty()) hours = first(defaults, "tvg-shift");
            try {
                double value = hours.isEmpty() ? 0 : Double.parseDouble(hours.replace(',', '.'));
                return Math.abs(value) <= 24 ? (int) Math.round(value * 60) : 0;
            } catch (NumberFormatException damaged) {
                return 0;
            }
        }
    }

    private static String name(M3uReader.Entry entry) {
        String name = entry.title();
        if (name.isEmpty()) name = entry.attributes().getOrDefault("tvg-name", "");
        if (name.isEmpty()) {
            String path = path(entry.address());
            name = path.substring(path.lastIndexOf('/') + 1);
        }
        return Names.limit(Names.line(name), LONGEST_NAME);
    }

    private static String path(String address) {
        int end = address.length();
        for (char c : new char[] {'?', '#'}) {
            int at = address.indexOf(c);
            if (at >= 0) end = Math.min(end, at);
        }
        return address.substring(0, end);
    }

    private static String logo(Map<String, String> attributes) {
        String logo = first(attributes, "tvg-logo", "logo");
        return logo.length() <= LONGEST_LOGO && logo.matches("(?i)https?://.+") ? logo : "";
    }

    private static long duration(M3uReader.Entry entry) {
        return entry.seconds() > 0 && entry.seconds() < 1e6 ? (long) (entry.seconds() * 1000) : 0;
    }

    private static int number(String text) {
        try {
            return Math.max(0, Integer.parseInt(text));
        } catch (NumberFormatException other) {
            return 0;
        }
    }

    private static String first(Map<String, String> attributes, String... names) {
        for (String name : names) {
            String value = attributes.get(name);
            if (value != null && !value.isEmpty()) return value;
        }
        return "";
    }
}
