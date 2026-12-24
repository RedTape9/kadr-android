package dev.kadr.iptv;

/**
 * @param key unique per kind and source, and the same after an update
 */
public record Group(Kind kind, String key, String title) {
    public enum Kind {
        CHANNEL,
        MOVIE,
        SERIES
    }
}
