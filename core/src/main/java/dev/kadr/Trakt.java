package dev.kadr;

import static dev.kadr.Json.*;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Trakt, version 2 of its interface, with an application of the user's own. */
public final class Trakt {
    private static final String ROOT = "https://api.trakt.tv";
    private static final String REDIRECT = "urn:ietf:wg:oauth:2.0:oob";
    private static final int BATCH = 500;

    public record Client(String id, String secret) {
        @Override
        public String toString() {
            return "Client";
        }
    }

    /**
     * @param expires in milliseconds
     */
    public record Access(String token, String refresh, long expires) {
        @Override
        public String toString() {
            return "Access";
        }
    }

    /**
     * @param user what has to be typed at the address
     * @param seconds how long it is valid
     * @param interval seconds between two questions
     */
    public record Code(String device, String user, String address, int seconds, int interval) {}

    /** A film, or an episode of a series. Ids are those of the film or the series. */
    public record Item(
            MediaWork.Kind kind,
            String title,
            int year,
            long tmdb,
            String imdb,
            int season,
            int episode) {
        /** Names under which the same thing can be found, the best first. */
        public List<String> names() {
            String place = kind == MediaWork.Kind.SERIES ? " " + season + "x" + episode : "";
            List<String> result = new ArrayList<>();
            if (tmdb > 0) result.add(kind + " tmdb " + tmdb + place);
            if (!imdb.isEmpty()) result.add(kind + " " + imdb + place);
            if (year > 0) result.add(kind + " " + SearchText.key(title) + " " + year + place);
            return result;
        }
    }

    /**
     * @param time in milliseconds
     */
    public record Watched(Item item, long time) {}

    /**
     * @param percent from 0 to 100
     */
    public record Paused(Item item, double percent, long time) {}

    private final WebService web;
    private final Client client;

    public Trakt(WebService web, Client client) {
        this.web = web;
        this.client = client;
    }

    public Code code() throws IOException {
        Map<?, ?> reply =
                map(read(post("/oauth/device/code", null, Map.of("client_id", client.id()))));
        String address = string(reply.get("verification_url"));
        Code code =
                new Code(
                        string(reply.get("device_code")),
                        string(reply.get("user_code")),
                        address.matches("https://([a-z]+\\.)?trakt\\.tv/.*")
                                ? address
                                : "https://trakt.tv/activate",
                        (int) Math.max(60, Math.min(3600, number(reply.get("expires_in")))),
                        (int) Math.max(1, Math.min(60, number(reply.get("interval")))));
        if (code.device().isEmpty() || code.user().isEmpty())
            throw new ServiceException(ServiceException.Reason.SERVER);
        return code;
    }

    /**
     * Asks whether the user has typed the code. Null means not yet.
     *
     * @throws ServiceException with {@link ServiceException.Reason#LIMIT} for asking too fast and
     *     {@link ServiceException.Reason#LOGIN} if it was refused or took too long
     */
    public Access poll(Code code, long now) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code.device());
        body.put("client_id", client.id());
        body.put("client_secret", client.secret());
        WebService.Reply reply = send("POST", "/oauth/device/token", null, write(body));
        return switch (reply.status()) {
            case 400 -> null;
            case 404, 409, 410, 418 -> throw new ServiceException(ServiceException.Reason.LOGIN);
            default -> access(checked(reply), now);
        };
    }

    public Access refresh(Access old, long now) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("refresh_token", old.refresh());
        body.put("client_id", client.id());
        body.put("client_secret", client.secret());
        body.put("redirect_uri", REDIRECT);
        body.put("grant_type", "refresh_token");
        WebService.Reply reply = send("POST", "/oauth/token", null, write(body));
        if (reply.status() == 400) throw new ServiceException(ServiceException.Reason.LOGIN);
        return access(checked(reply), now);
    }

    private static Access access(String text, long now) throws ServiceException {
        Map<?, ?> reply = map(read(text));
        String token = string(reply.get("access_token"));
        if (token.isEmpty()) throw new ServiceException(ServiceException.Reason.SERVER);
        long seconds = Math.max(3600, number(reply.get("expires_in")));
        return new Access(token, string(reply.get("refresh_token")), now + seconds * 1000);
    }

    /** Ends the access at the service. */
    public void revoke(Access access) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("token", access.token());
        body.put("client_id", client.id());
        body.put("client_secret", client.secret());
        post("/oauth/revoke", null, body);
    }

    public void addWatched(Access access, List<Watched> watched) throws IOException {
        for (int from = 0; from < watched.size(); from += BATCH) {
            List<Object> movies = new ArrayList<>(), shows = new ArrayList<>();
            for (Watched each : watched.subList(from, Math.min(watched.size(), from + BATCH))) {
                Item item = each.item();
                String time = Instant.ofEpochMilli(each.time()).toString();
                Map<String, Object> entry = work(item);
                if (item.kind() == MediaWork.Kind.MOVIE) {
                    entry.put("watched_at", time);
                    movies.add(entry);
                } else {
                    Map<String, Object> episode = new LinkedHashMap<>();
                    episode.put("number", item.episode());
                    episode.put("watched_at", time);
                    Map<String, Object> season = new LinkedHashMap<>();
                    season.put("number", item.season());
                    season.put("episodes", List.of(episode));
                    entry.put("seasons", List.of(season));
                    shows.add(entry);
                }
            }
            Map<String, Object> body = new LinkedHashMap<>();
            if (!movies.isEmpty()) body.put("movies", movies);
            if (!shows.isEmpty()) body.put("shows", shows);
            post("/sync/history", access, body);
        }
    }

    /** Remembers how far something was watched. */
    public void pause(Access access, Item item, double percent) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        if (item.kind() == MediaWork.Kind.MOVIE) body.put("movie", work(item));
        else {
            Map<String, Object> episode = new LinkedHashMap<>();
            episode.put("season", item.season());
            episode.put("number", item.episode());
            body.put("show", work(item));
            body.put("episode", episode);
        }
        body.put("progress", Math.round(percent * 100) / 100.0);
        post("/scrobble/pause", access, body);
    }

    private static Map<String, Object> work(Item item) {
        Map<String, Object> ids = new LinkedHashMap<>();
        if (item.tmdb() > 0) ids.put("tmdb", item.tmdb());
        if (!item.imdb().isEmpty()) ids.put("imdb", item.imdb());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("title", item.title());
        if (item.year() > 0) result.put("year", item.year());
        if (!ids.isEmpty()) result.put("ids", ids);
        return result;
    }

    /** Everything that was ever watched. */
    public List<Watched> watched(Access access) throws IOException {
        List<Watched> result = new ArrayList<>();
        for (Object entry : list(read(get("/sync/watched/movies", access)))) {
            Map<?, ?> movie = map(entry);
            result.add(
                    new Watched(
                            item(MediaWork.Kind.MOVIE, map(movie.get("movie")), 0, 0),
                            time(movie.get("last_watched_at"))));
        }
        for (Object entry : list(read(get("/sync/watched/shows", access)))) {
            Map<?, ?> show = map(entry);
            for (Object each : list(show.get("seasons"))) {
                Map<?, ?> season = map(each);
                for (Object one : list(season.get("episodes"))) {
                    Map<?, ?> episode = map(one);
                    result.add(
                            new Watched(
                                    item(
                                            MediaWork.Kind.SERIES,
                                            map(show.get("show")),
                                            (int) number(season.get("number")),
                                            (int) number(episode.get("number"))),
                                    time(episode.get("last_watched_at"))));
                }
            }
        }
        return result;
    }

    /** What was started but not finished. */
    public List<Paused> paused(Access access) throws IOException {
        List<Paused> result = new ArrayList<>();
        for (Object entry : list(read(get("/sync/playback", access)))) {
            Map<?, ?> paused = map(entry);
            Map<?, ?> episode = map(paused.get("episode"));
            boolean movie = string(paused.get("type")).equals("movie");
            if (!(paused.get("progress") instanceof Number percent)) continue;
            result.add(
                    new Paused(
                            movie
                                    ? item(MediaWork.Kind.MOVIE, map(paused.get("movie")), 0, 0)
                                    : item(
                                            MediaWork.Kind.SERIES,
                                            map(paused.get("show")),
                                            (int) number(episode.get("season")),
                                            (int) number(episode.get("number"))),
                            Math.max(0, Math.min(100, percent.doubleValue())),
                            time(paused.get("paused_at"))));
        }
        return result;
    }

    private static Item item(MediaWork.Kind kind, Map<?, ?> work, int season, int episode) {
        Map<?, ?> ids = map(work.get("ids"));
        return new Item(
                kind,
                string(work.get("title")),
                (int) number(work.get("year")),
                number(ids.get("tmdb")),
                string(ids.get("imdb")),
                season,
                episode);
    }

    private static long time(Object text) {
        try {
            return Instant.parse(string(text)).toEpochMilli();
        } catch (DateTimeParseException unknown) {
            return 0;
        }
    }

    private String get(String path, Access access) throws IOException {
        return checked(send("GET", path, access, null));
    }

    private String post(String path, Access access, Object body) throws IOException {
        return checked(send("POST", path, access, write(body)));
    }

    private WebService.Reply send(String method, String path, Access access, String body)
            throws IOException {
        if (client.id().isEmpty()) throw new ServiceException(ServiceException.Reason.KEY);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("trakt-api-version", "2");
        headers.put("trakt-api-key", client.id());
        headers.put("User-Agent", "Kadr/0.1");
        if (access != null) headers.put("Authorization", "Bearer " + access.token());
        return web.send(new WebService.Request(method, ROOT + path, headers, body));
    }

    private static String checked(WebService.Reply reply) throws ServiceException {
        if (!reply.ok())
            throw new ServiceException(
                    switch (reply.status()) {
                        case 401 -> ServiceException.Reason.LOGIN;
                        case 403 -> ServiceException.Reason.KEY;
                        case 404, 422 -> ServiceException.Reason.NOT_FOUND;
                        case 420, 429 -> ServiceException.Reason.LIMIT;
                        default -> ServiceException.Reason.SERVER;
                    });
        try {
            if (!reply.body().trim().isEmpty()) read(reply.body());
        } catch (IllegalArgumentException damaged) {
            throw new ServiceException(ServiceException.Reason.SERVER);
        }
        return reply.body().trim().isEmpty() ? "null" : reply.body();
    }
}
