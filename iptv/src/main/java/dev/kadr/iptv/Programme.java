package dev.kadr.iptv;

/**
 * @param channel identifier of the channel in the programme guide
 * @param start in milliseconds since 1970
 * @param stop in milliseconds since 1970, or 0 if the guide does not tell
 * @param episode such as S1E2, or empty
 */
public record Programme(
        String channel,
        long start,
        long stop,
        String title,
        String subtitle,
        String description,
        String category,
        String logo,
        String episode) {}
