package dev.kadr.iptv;

import java.util.List;

/**
 * @param key unique within the movies of the source and the same after an update
 * @param year 0 if unknown
 * @param rating as the provider writes it, or empty
 * @param duration in milliseconds, or 0
 * @param added when the provider has added it in milliseconds since 1970, or 0
 */
public record Movie(
        String key,
        String name,
        List<String> groups,
        String logo,
        int year,
        String rating,
        String plot,
        long duration,
        Stream stream,
        long added) {
    public Movie(
            String key,
            String name,
            List<String> groups,
            String logo,
            int year,
            String rating,
            String plot,
            long duration,
            Stream stream) {
        this(key, name, groups, logo, year, rating, plot, duration, stream, 0);
    }
}
