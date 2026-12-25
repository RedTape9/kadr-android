package dev.kadr;

import static dev.kadr.Json.*;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/**
 * The Movie Database, version 3 of its interface. Takes both kinds of keys: the short one as part
 * of the address, the long one as a token in a header.
 */
public final class Tmdb implements WorkSource {
    private static final String ROOT = "https://api.themoviedb.org/3";
    private static final String PICTURES = "https://image.tmdb.org/t/p/w342";
    private static final int CAST = 8, RESULTS = 20;
    private final WebService web;
    private final Supplier<String> key;

    /**
     * @param key null or empty if there is none
     */
    public Tmdb(WebService web, Supplier<String> key) {
        this.web = web;
        this.key = key;
    }

    @Override
    public List<MediaWork> search(MediaWork.Kind kind, String title, int year, String language)
            throws IOException {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("query", title);
        query.put("include_adult", "false");
        query.put("language", language);
        if (year > 0)
            query.put(
                    kind == MediaWork.Kind.MOVIE ? "year" : "first_air_date_year",
                    Integer.toString(year));
        List<MediaWork> result = new ArrayList<>();
        for (Object item : list(get("/search/" + path(kind), query).get("results"))) {
            MediaWork work = work(kind, map(item));
            if (work != null && result.size() < RESULTS) result.add(work);
        }
        return result;
    }

    @Override
    public MediaWork details(MediaWork.Ref ref, String language) throws IOException {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("language", language);
        query.put("append_to_response", "credits,videos,external_ids");
        query.put("include_video_language", language.split("-")[0] + ",en,null");
        String path = "/" + path(ref.kind()) + "/" + checked(ref.id());
        Map<?, ?> found = get(path, query);
        MediaWork work = work(ref.kind(), found);
        if (work == null) throw new ServiceException(ServiceException.Reason.NOT_FOUND);
        if (!work.plot().isEmpty() || language.startsWith("en")) return work;
        // Better a description in English than none.
        String plot = string(get(path, Map.of("language", "en-US")).get("overview"));
        return new MediaWork(
                work.ref(),
                work.title(),
                work.original(),
                work.year(),
                plot,
                work.rating(),
                work.genres(),
                work.cast(),
                work.poster(),
                work.trailer(),
                work.tmdb(),
                work.imdb());
    }

    @Override
    public List<MediaWork.Episode> season(MediaWork.Ref series, int season, String language)
            throws IOException {
        Map<?, ?> found =
                get(
                        "/tv/" + checked(series.id()) + "/season/" + season,
                        Map.of("language", language));
        List<MediaWork.Episode> result = new ArrayList<>();
        for (Object item : list(found.get("episodes"))) {
            Map<?, ?> episode = map(item);
            int number = (int) number(episode.get("episode_number"));
            if (number <= 0) continue;
            result.add(
                    new MediaWork.Episode(
                            season,
                            number,
                            string(episode.get("name")),
                            string(episode.get("overview")),
                            picture(episode.get("still_path"))));
        }
        return result;
    }

    private static String path(MediaWork.Kind kind) {
        return kind == MediaWork.Kind.MOVIE ? "movie" : "tv";
    }

    private static long checked(String id) throws ServiceException {
        if (id.matches("\\d{1,12}")) return Long.parseLong(id);
        throw new ServiceException(ServiceException.Reason.NOT_FOUND);
    }

    private Map<?, ?> get(String path, Map<String, String> query) throws IOException {
        String secret = key.get();
        if (secret == null || secret.isEmpty())
            throw new ServiceException(ServiceException.Reason.KEY);
        boolean token = secret.length() > 40;
        StringJoiner address = new StringJoiner("&", ROOT + path + "?", "");
        query.forEach((name, value) -> address.add(name + "=" + HttpWeb.escape(value)));
        if (!token) address.add("api_key=" + HttpWeb.escape(secret));
        WebService.Reply reply =
                web.send(
                        new WebService.Request(
                                "GET",
                                address.toString(),
                                token ? Map.of("Authorization", "Bearer " + secret) : Map.of(),
                                null));
        if (!reply.ok())
            throw new ServiceException(
                    switch (reply.status()) {
                        case 401, 403 -> ServiceException.Reason.KEY;
                        case 404 -> ServiceException.Reason.NOT_FOUND;
                        case 429 -> ServiceException.Reason.LIMIT;
                        default -> ServiceException.Reason.SERVER;
                    });
        try {
            return map(read(reply.body()));
        } catch (IllegalArgumentException damaged) {
            throw new ServiceException(ServiceException.Reason.SERVER);
        }
    }

    private static MediaWork work(MediaWork.Kind kind, Map<?, ?> found) {
        long id = number(found.get("id"));
        boolean movie = kind == MediaWork.Kind.MOVIE;
        String title = string(found.get(movie ? "title" : "name"));
        String original = string(found.get(movie ? "original_title" : "original_name"));
        if (title.isEmpty()) title = original;
        if (id <= 0 || title.isEmpty()) return null;
        String imdb = string(found.get("imdb_id"));
        if (imdb.isEmpty()) imdb = string(map(found.get("external_ids")).get("imdb_id"));
        return new MediaWork(
                new MediaWork.Ref(MediaWork.Origin.TMDB, kind, Long.toString(id)),
                title,
                original,
                year(string(found.get(movie ? "release_date" : "first_air_date"))),
                string(found.get("overview")).trim(),
                found.get("vote_average") instanceof Number rating
                        ? Math.max(0, Math.min(10, rating.doubleValue()))
                        : 0,
                names(found.get("genres"), 6),
                names(map(found.get("credits")).get("cast"), CAST),
                picture(found.get("poster_path")),
                trailer(list(map(found.get("videos")).get("results"))),
                id,
                imdb.matches("tt\\d{5,12}") ? imdb : "");
    }

    static int year(String date) {
        return date.matches("\\d{4}.*") ? Integer.parseInt(date.substring(0, 4)) : 0;
    }

    private static List<String> names(Object items, int most) {
        List<String> result = new ArrayList<>();
        for (Object item : list(items)) {
            String name = string(map(item).get("name"));
            if (!name.isEmpty() && result.size() < most) result.add(name);
        }
        return result;
    }

    private static String picture(Object path) {
        String name = string(path);
        return name.matches("/[\\w.-]{1,100}") ? PICTURES + name : "";
    }

    private static String trailer(List<?> videos) {
        for (Object item : videos) {
            Map<?, ?> video = map(item);
            String key = string(video.get("key"));
            if (string(video.get("site")).equals("YouTube")
                    && string(video.get("type")).equals("Trailer")
                    && key.matches("[\\w-]{5,20}")) return "https://www.youtube.com/watch?v=" + key;
        }
        return "";
    }
}
