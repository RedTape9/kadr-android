package dev.kadr;

import java.util.*;

/**
 * Reads the description files of media centres. Understands just enough XML for them: document
 * types are skipped and only the predefined entities are known, so a file can neither include
 * others nor blow itself up.
 */
public final class Nfo {
    public static final int MAX_BYTES = 1 << 20;
    private static final int MOST = 20_000, LONGEST = 20_000;

    /**
     * @param work film or series; for an episode only the title of its series, or null
     * @param episode null unless the file describes one
     */
    public record Description(MediaWork work, MediaWork.Episode episode) {}

    private final Map<String, List<String>> values = new HashMap<>();
    private String root = "";

    private Nfo(String text) {
        Deque<String> path = new ArrayDeque<>();
        StringBuilder content = new StringBuilder();
        String kind = "";
        int count = 0;
        for (int at = 0; at < text.length() && count < MOST; ) {
            int open = text.indexOf('<', at);
            if (open < 0) break;
            if (!path.isEmpty()) content.append(unescape(text.substring(at, open)));
            if (text.startsWith("<!--", open)) at = after(text, "-->", open);
            else if (text.startsWith("<![CDATA[", open)) {
                at = after(text, "]]>", open);
                content.append(text, open + 9, Math.max(open + 9, at - 3));
            } else if (text.startsWith("<?", open)) at = after(text, "?>", open);
            else if (text.startsWith("<!", open)) at = declaration(text, open);
            else {
                at = after(text, ">", open);
                String tag = text.substring(open + 1, Math.max(open + 1, at - 1));
                count++;
                if (tag.startsWith("/")) {
                    if (!path.isEmpty()) add(path, kind, content.toString());
                    if (path.pollLast() == null || path.isEmpty()) break;
                } else {
                    String name = tag.split("[\\s/]", 2)[0].toLowerCase(Locale.ROOT);
                    if (path.isEmpty()) root = name;
                    if (tag.endsWith("/")) continue;
                    if (path.size() > 20) break;
                    path.addLast(name);
                    kind = attribute(tag, "type");
                }
                content.setLength(0);
            }
        }
    }

    private void add(Deque<String> path, String kind, String content) {
        String name = String.join("/", path);
        name = name.substring(Math.min(name.length(), root.length() + 1));
        if (name.equals("uniqueid")) name += "/" + kind.toLowerCase(Locale.ROOT);
        String value = content.trim();
        if (value.isEmpty()) return;
        values.computeIfAbsent(name, unused -> new ArrayList<>())
                .add(value.substring(0, Math.min(LONGEST, value.length())));
    }

    private static int after(String text, String end, int from) {
        int found = text.indexOf(end, from);
        return found < 0 ? text.length() : found + end.length();
    }

    /** The subset of a document type contains declarations of its own. */
    private static int declaration(String text, int from) {
        int end = text.indexOf('>', from), subset = text.indexOf('[', from);
        if (subset >= 0 && subset < end) return after(text, ">", after(text, "]", subset) - 1);
        return end < 0 ? text.length() : end + 1;
    }

    private static String attribute(String tag, String name) {
        var found =
                java.util.regex.Pattern.compile(
                                "\\s" + name + "\\s*=\\s*[\"']([^\"']{0,40})[\"']",
                                java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(tag);
        return found.find() ? found.group(1) : "";
    }

    private static String unescape(String text) {
        if (text.indexOf('&') < 0) return text;
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int end = c == '&' ? text.indexOf(';', i) : -1;
            String value = end < 0 || end - i > 10 ? null : entity(text.substring(i + 1, end));
            if (value == null) result.append(c);
            else {
                result.append(value);
                i = end;
            }
        }
        return result.toString();
    }

    private static String entity(String name) {
        switch (name) {
            case "amp":
                return "&";
            case "lt":
                return "<";
            case "gt":
                return ">";
            case "quot":
                return "\"";
            case "apos":
                return "'";
            default:
                break;
        }
        try {
            if (!name.startsWith("#")) return null;
            boolean hex = name.startsWith("#x");
            int code = Integer.parseInt(name.substring(hex ? 2 : 1), hex ? 16 : 10);
            return code < ' ' || !Character.isValidCodePoint(code)
                    ? " "
                    : new String(Character.toChars(code));
        } catch (NumberFormatException damaged) {
            return null;
        }
    }

    private List<String> all(String name) {
        return values.getOrDefault(name, List.of());
    }

    private String first(String... names) {
        for (String name : names) if (!all(name).isEmpty()) return all(name).get(0);
        return "";
    }

    private static double number(String text) {
        try {
            double value = Double.parseDouble(text.replace(',', '.'));
            return Double.isFinite(value) ? value : 0;
        } catch (NumberFormatException none) {
            return 0;
        }
    }

    /** Null if the text describes no film, series or episode. */
    public static Description read(String text) {
        Nfo nfo = new Nfo(text);
        switch (nfo.root) {
            case "movie":
                return nfo.title().isEmpty()
                        ? null
                        : new Description(nfo.work(MediaWork.Kind.MOVIE), null);
            case "tvshow":
                return nfo.title().isEmpty()
                        ? null
                        : new Description(nfo.work(MediaWork.Kind.SERIES), null);
            case "episodedetails":
                return new Description(
                        null,
                        new MediaWork.Episode(
                                (int) number(nfo.first("season")),
                                (int) number(nfo.first("episode")),
                                nfo.title(),
                                nfo.first("plot", "outline"),
                                ""));
            default:
                return null;
        }
    }

    private String title() {
        return first("title");
    }

    private MediaWork work(MediaWork.Kind kind) {
        int year = Tmdb.year(first("year", "premiered", "releasedate", "aired"));
        long tmdb = (long) number(first("uniqueid/tmdb", "tmdbid"));
        String imdb = first("uniqueid/imdb", "imdbid", "imdb_id", "id");
        String id = tmdb > 0 ? "tmdb " + tmdb : SearchText.key(title()) + " " + year;
        double rating = number(first("ratings/rating/value", "rating"));
        return new MediaWork(
                new MediaWork.Ref(MediaWork.Origin.FILE, kind, id),
                title(),
                first("originaltitle"),
                year,
                first("plot", "outline"),
                Math.max(0, Math.min(10, rating)),
                limited(all("genre"), 6),
                limited(all("actor/name"), 8),
                "",
                "",
                tmdb,
                imdb.matches("tt\\d{5,12}") ? imdb : "");
    }

    private static List<String> limited(List<String> values, int most) {
        return values.subList(0, Math.min(most, values.size()));
    }
}
