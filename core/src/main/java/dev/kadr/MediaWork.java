package dev.kadr;

import java.util.List;

/**
 * A film or series as a catalogue or a description file knows it. Used for files as well as for
 * films and series of TV sources.
 *
 * @param year 0 if unknown
 * @param rating from 0 to 10; 0 if unknown
 * @param poster web or content address, or empty
 * @param trailer web address, or empty
 * @param tmdb number at The Movie Database, or 0
 * @param imdb such as tt0133093, or empty
 */
public record MediaWork(
        Ref ref,
        String title,
        String original,
        int year,
        String plot,
        double rating,
        List<String> genres,
        List<String> cast,
        String poster,
        String trailer,
        long tmdb,
        String imdb) {
    public enum Kind {
        MOVIE,
        SERIES
    }

    /** Where the information came from. */
    public enum Origin {
        FILE,
        TMDB
    }

    public record Ref(Origin origin, Kind kind, String id) {}

    /** An episode of a series; season 0 holds specials. */
    public record Episode(int season, int number, String title, String plot, String picture) {}

    public MediaWork {
        genres = List.copyOf(genres);
        cast = List.copyOf(cast);
    }
}
