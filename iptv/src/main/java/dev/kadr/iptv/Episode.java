package dev.kadr.iptv;

/**
 * @param key unique within the series and the same after an update
 * @param duration in milliseconds, or 0
 */
public record Episode(
        String key,
        int season,
        int number,
        String title,
        String plot,
        String logo,
        long duration,
        Stream stream) {}
