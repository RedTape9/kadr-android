package dev.kadr;

import dev.kadr.iptv.Episode;
import dev.kadr.iptv.Programme;

import java.util.Objects;

/**
 * What to play from a TV source.
 *
 * @param filter the list to zap through, or null if there is none
 * @param index place of the entry in that list
 * @param episode only for series
 * @param programme a past one of the channel, or null to watch what is on
 * @param fresh from the beginning, even if it has been watched partly
 */
record LiveRequest(
        IptvFilter filter,
        int index,
        IptvEntry entry,
        Episode episode,
        Programme programme,
        boolean fresh) {
    LiveRequest(IptvFilter filter, int index, IptvEntry entry) {
        this(filter, index, entry, null);
    }

    LiveRequest(IptvFilter filter, int index, IptvEntry entry, Episode episode) {
        this(filter, index, entry, episode, null, false);
    }

    static LiveRequest replay(Broadcast broadcast, boolean fresh) {
        return new LiveRequest(null, 0, broadcast.channel(), null, broadcast.programme(), fresh);
    }

    LiveRequest fromStart() {
        return new LiveRequest(filter, index, entry, episode, programme, true);
    }

    /** Whether this is broadcast right now, so that it has neither beginning nor end. */
    boolean live() {
        return entry.kind() == IptvKind.CHANNEL && programme == null;
    }

    /** Tells apart what belongs to the same entry, see {@link IptvProgress}. */
    String part() {
        if (programme != null) return "" + programme.start();
        return episode == null ? "" : episode.key();
    }

    String title() {
        if (programme != null) return programme.title() + "  ·  " + entry.name();
        return episode == null || episode.title().isEmpty()
                ? entry.name()
                : entry.name() + "  ·  " + episode.title();
    }

    /** Stays the same after an update and contains no address. */
    String name() {
        String name = "iptv:" + entry.source() + "/" + entry.kind() + "/" + entry.key();
        return part().isEmpty() ? name : name + "/" + part();
    }

    boolean same(LiveRequest other) {
        return other != null && Objects.equals(name(), other.name());
    }
}
