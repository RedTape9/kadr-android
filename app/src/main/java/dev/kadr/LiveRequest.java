package dev.kadr;

import dev.kadr.iptv.Episode;

import java.util.Objects;

/**
 * What to play from a TV source.
 *
 * @param filter the list to zap through, or null if there is none
 * @param index place of the entry in that list
 * @param episode only for series
 */
record LiveRequest(IptvFilter filter, int index, IptvEntry entry, Episode episode) {
    LiveRequest(IptvFilter filter, int index, IptvEntry entry) {
        this(filter, index, entry, null);
    }

    String title() {
        return episode == null || episode.title().isEmpty()
                ? entry.name()
                : entry.name() + "  ·  " + episode.title();
    }

    /** Stays the same after an update and contains no address. */
    String name() {
        String name = "iptv:" + entry.source() + "/" + entry.kind() + "/" + entry.key();
        return episode == null ? name : name + "/" + episode.key();
    }

    boolean same(LiveRequest other) {
        return other != null && Objects.equals(name(), other.name());
    }
}
