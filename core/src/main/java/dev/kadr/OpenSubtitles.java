package dev.kadr;

import static dev.kadr.Json.*;

import java.io.IOException;
import java.util.*;

/**
 * Searches and downloads subtitles, version 1 of the REST interface. The user's own key is needed
 * for everything, an account only for downloads.
 */
public final class OpenSubtitles {
    private static final String HOST = "api.opensubtitles.com";
    private static final int RESULTS = 60;

    /**
     * @param hash of the file, or empty
     * @param tmdb number of the film or, for an episode, of its series; 0 if unknown
     * @param season and episode are 0 for a film
     * @param languages tags, at least one
     */
    public record Query(
            String hash,
            String title,
            int year,
            long tmdb,
            int season,
            int episode,
            List<String> languages) {}

    /**
     * @param exact whether it was made for this very file
     * @param rating from 0 to 10; 0 without votes
     */
    public record Found(
            long file,
            String name,
            String language,
            boolean exact,
            double rating,
            long downloads,
            boolean hearing,
            boolean forced,
            boolean machine,
            double frames) {}

    /**
     * @param host the server for this account
     * @param daily downloads per day; 0 if unknown
     */
    public record Login(String token, String host, int daily) {
        @Override
        public String toString() {
            return "Login";
        }
    }

    /**
     * @param remaining downloads today, or -1 if unknown
     * @param reset when the limit starts over as the service says it, or empty
     */
    public record Download(String address, int remaining, String reset) {
        @Override
        public String toString() {
            return "Download";
        }
    }

    private final WebService web;
    private final String key;

    public OpenSubtitles(WebService web, String key) {
        this.web = web;
        this.key = key;
    }

    /** Exact matches first, then the best rated. */
    public List<Found> search(Query query) throws IOException {
        // The service redirects unless names are sorted and values are in lower case.
        TreeMap<String, String> values = new TreeMap<>();
        TreeSet<String> languages = new TreeSet<>();
        for (String language : query.languages()) languages.add(code(language));
        values.put("languages", String.join(",", languages));
        if (!query.hash().isEmpty()) values.put("moviehash", query.hash());
        boolean episode = query.episode() > 0;
        if (query.tmdb() > 0)
            values.put(episode ? "parent_tmdb_id" : "tmdb_id", Long.toString(query.tmdb()));
        else if (!query.title().isEmpty()) {
            values.put("query", query.title().toLowerCase(Locale.ROOT));
            if (query.year() > 0 && !episode) values.put("year", Integer.toString(query.year()));
        }
        if (episode) {
            values.put("season_number", Integer.toString(query.season()));
            values.put("episode_number", Integer.toString(query.episode()));
        }
        StringJoiner address = new StringJoiner("&", "https://" + HOST + "/api/v1/subtitles?", "");
        values.forEach((name, value) -> address.add(name + "=" + HttpWeb.escape(value)));
        Map<?, ?> reply = send("GET", address.toString(), null, null);
        List<Found> result = new ArrayList<>();
        for (Object item : list(reply.get("data"))) {
            Found found = found(map(map(item).get("attributes")));
            if (found != null) result.add(found);
        }
        result.sort(
                Comparator.comparing(Found::exact)
                        .thenComparing(found -> !found.machine())
                        .thenComparing(Found::rating)
                        .thenComparing(Found::downloads)
                        .reversed());
        return result.size() > RESULTS ? new ArrayList<>(result.subList(0, RESULTS)) : result;
    }

    private static Found found(Map<?, ?> attributes) {
        List<?> files = list(attributes.get("files"));
        // Subtitles split over several discs do not fit a single file.
        if (files.size() != 1) return null;
        Map<?, ?> file = map(files.get(0));
        long id = number(file.get("file_id"));
        if (id <= 0) return null;
        String name = string(attributes.get("release")).trim();
        if (name.isEmpty()) name = string(file.get("file_name")).trim();
        return new Found(
                id,
                name.isEmpty() ? Long.toString(id) : name.substring(0, Math.min(200, name.length())),
                Languages.tag(string(attributes.get("language"))),
                flag(attributes.get("moviehash_match")),
                decimal(attributes.get("ratings")),
                Math.max(
                        number(attributes.get("download_count")),
                        number(attributes.get("new_download_count"))),
                flag(attributes.get("hearing_impaired")),
                flag(attributes.get("foreign_parts_only")),
                flag(attributes.get("ai_translated")) || flag(attributes.get("machine_translated")),
                decimal(attributes.get("fps")));
    }

    private static double decimal(Object value) {
        return value instanceof Number number && Double.isFinite(number.doubleValue())
                ? Math.max(0, number.doubleValue())
                : 0;
    }

    /** The service tells these languages apart by country. */
    static String code(String language) {
        String lower = language.toLowerCase(Locale.ROOT);
        if (lower.equals("pt")) return "pt-pt";
        if (lower.equals("zh")) return "zh-cn";
        if (lower.equals("pt-br") || lower.equals("pt-pt") || lower.startsWith("zh-")) return lower;
        return lower.split("-")[0];
    }

    public Login login(String user, String password) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", user);
        body.put("password", password);
        Map<?, ?> reply = send("POST", "https://" + HOST + "/api/v1/login", null, write(body));
        String token = string(reply.get("token"));
        if (token.isEmpty()) throw new ServiceException(ServiceException.Reason.LOGIN);
        String host = string(reply.get("base_url"));
        int daily = (int) number(map(reply.get("user")).get("allowed_downloads"));
        return new Login(token, trusted(host) ? host : HOST, daily);
    }

    /** The key and the login must not go anywhere else, whatever a reply says. */
    private static boolean trusted(String host) {
        return host.matches("([a-z0-9-]+\\.)*opensubtitles\\.com");
    }

    /** Counts against the daily limit. */
    public Download download(Login login, long file) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("file_id", file);
        Map<?, ?> reply =
                send("POST", "https://" + login.host() + "/api/v1/download", login, write(body));
        String link = string(reply.get("link"));
        if (!link.startsWith("https://"))
            throw new ServiceException(ServiceException.Reason.LIMIT);
        return new Download(link, remaining(reply.get("remaining")), string(reply.get("reset_time")));
    }

    /** Downloads left today, or -1 if the service does not say. */
    public int remaining(Login login) throws IOException {
        Map<?, ?> reply =
                send("GET", "https://" + login.host() + "/api/v1/infos/user", login, null);
        return remaining(map(reply.get("data")).get("remaining_downloads"));
    }

    private static int remaining(Object value) {
        return value instanceof Number number ? Math.max(0, number.intValue()) : -1;
    }

    private Map<?, ?> send(String method, String address, Login login, String body)
            throws IOException {
        if (key.isEmpty()) throw new ServiceException(ServiceException.Reason.KEY);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Api-Key", key);
        headers.put("User-Agent", "Kadr v0.1");
        if (login != null) headers.put("Authorization", "Bearer " + login.token());
        WebService.Reply reply = web.send(new WebService.Request(method, address, headers, body));
        if (!reply.ok())
            throw new ServiceException(
                    switch (reply.status()) {
                        case 401 ->
                                login == null && body == null
                                        ? ServiceException.Reason.KEY
                                        : ServiceException.Reason.LOGIN;
                        case 403 -> ServiceException.Reason.KEY;
                        case 406, 429 -> ServiceException.Reason.LIMIT;
                        case 404 -> ServiceException.Reason.NOT_FOUND;
                        default -> ServiceException.Reason.SERVER;
                    });
        try {
            return map(read(reply.body()));
        } catch (IllegalArgumentException damaged) {
            throw new ServiceException(ServiceException.Reason.SERVER);
        }
    }
}
