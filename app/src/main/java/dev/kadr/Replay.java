package dev.kadr;

import dev.kadr.iptv.*;

import java.time.ZoneId;

/** How to fetch a past programme of a channel, starting at any moment. */
record Replay(IptvPlayable live, Catchup catchup, ZoneId zone) {
    /**
     * @return null if the provider's way is unknown
     */
    String address(long start, long stop, long now) {
        return CatchupAddress.of(catchup, live.stream().address(), start, stop, now, zone);
    }

    @Override
    public String toString() {
        return "Replay";
    }
}
