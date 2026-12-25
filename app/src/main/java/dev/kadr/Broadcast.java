package dev.kadr;

import dev.kadr.iptv.Programme;

/** A programme together with the channel that shows it. */
record Broadcast(IptvEntry channel, Programme programme) {
    boolean over(long now) {
        return programme.stop() <= now;
    }

    boolean started(long now) {
        return programme.start() <= now;
    }

    /** Whether the provider keeps a recording of it. */
    boolean replayable(long now) {
        long reach = channel.catchupDays() * 24 * 3_600_000L;
        return reach > 0 && started(now) && programme.start() > now - reach;
    }

    /** Stays the same after an update of the source and the guide. */
    String name() {
        return name(channel.source(), channel.key(), programme.start());
    }

    static String name(long source, String key, long start) {
        return source + "/" + start + "/" + key;
    }
}
