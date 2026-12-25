package dev.kadr;

import dev.kadr.iptv.Stream;

/**
 * One way to play an entry. The address contains credentials, so it is never stored or logged.
 *
 * @param options of the source it comes from
 * @param connections the source allows at the same time, or 0 if unknown
 * @param source its id
 * @param temporary whether {@link Iptv#fresh} has to be asked for the address before playback
 */
record IptvPlayable(
        Stream stream, IptvOptions options, int connections, long source, boolean temporary) {
    @Override
    public String toString() {
        return "IptvPlayable";
    }

    IptvPlayable at(Stream address) {
        return new IptvPlayable(
                stream.withAddress(address.address()), options, connections, source, false);
    }
}
