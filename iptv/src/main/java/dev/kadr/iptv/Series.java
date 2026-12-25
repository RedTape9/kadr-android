package dev.kadr.iptv;

import java.util.List;

/**
 * @param key unique within the series of the source and the same after an update
 * @param year 0 if unknown
 * @param added when the provider has last added something in milliseconds since 1970, or 0
 */
public record Series(
        String key,
        String name,
        List<String> groups,
        String logo,
        int year,
        String rating,
        String plot,
        long added) {
    public Series(
            String key,
            String name,
            List<String> groups,
            String logo,
            int year,
            String rating,
            String plot) {
        this(key, name, groups, logo, year, rating, plot, 0);
    }
}
