package dev.kadr.iptv;

/**
 * @param key unique within the series of the source and the same after an update
 * @param year 0 if unknown
 */
public record Series(
        String key,
        String name,
        String group,
        String logo,
        int year,
        String rating,
        String plot) {}
