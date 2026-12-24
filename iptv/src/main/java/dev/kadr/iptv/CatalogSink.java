package dev.kadr.iptv;

import java.io.IOException;

/**
 * Receives a catalog entry by entry, in the order of the provider. A group always precedes its
 * entries and a series its episodes.
 */
public interface CatalogSink {
    void group(Group group) throws IOException;

    /** A key that was delivered before in the same load adds further variants to that channel. */
    void channel(Channel channel) throws IOException;

    void movie(Movie movie) throws IOException;

    void series(Series series) throws IOException;

    void episode(String seriesKey, Episode episode) throws IOException;

    /** Address of a programme guide, to be resolved like a stream address. */
    void guide(String address) throws IOException;
}
