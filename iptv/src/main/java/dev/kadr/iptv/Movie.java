package dev.kadr.iptv;

/**
 * @param key unique within the movies of the source and the same after an update
 * @param year 0 if unknown
 * @param rating as the provider writes it, or empty
 * @param duration in milliseconds, or 0
 */
public record Movie(
        String key,
        String name,
        String group,
        String logo,
        int year,
        String rating,
        String plot,
        long duration,
        Stream stream) {}
