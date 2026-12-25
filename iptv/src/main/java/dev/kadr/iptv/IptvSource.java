package dev.kadr.iptv;

import java.io.IOException;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/**
 * One provider or list. A new format only needs another implementation. All methods that take a
 * {@link Task} block and must not run on the main thread.
 */
public interface IptvSource {
    Set<Capability> capabilities();

    /**
     * Asks whether the access is valid. Fails if it is not; an expired account is no failure yet,
     * see {@link Account#check}.
     *
     * @return null if there are no accounts
     */
    default Account account(Task task) throws IOException {
        return null;
    }

    /**
     * Streams the whole catalog into the sink without keeping it in memory. Any exception means
     * that the catalog is incomplete and must be discarded.
     *
     * @return number of damaged entries that were left out
     */
    int load(CatalogSink sink, Task task) throws IOException;

    /** Episodes that {@link #load} left out because the provider only offers them per series. */
    default List<Episode> episodes(String seriesKey, Task task) throws IOException {
        return List.of();
    }

    /** Description and, for a series, episodes. Only called when the user wants to see them. */
    default Info info(Group.Kind kind, String key, Task task) throws IOException {
        return new Info(null, kind == Group.Kind.SERIES ? episodes(key, task) : List.of());
    }

    /** Time zone in which the provider names past programmes. */
    default ZoneId zone(Task task) throws IOException {
        return ZoneId.systemDefault();
    }

    /**
     * Turns a stored stream into a playable one. Stored addresses do not contain the credentials
     * of the source, so call this right before playback and never store or log the result.
     */
    default Stream resolve(Stream stored) {
        return stored;
    }

    /** Whether {@link #open} has to be asked for the address each time it is played. */
    default boolean temporary(Stream stored) {
        return false;
    }

    /** Like {@link #resolve}, but may ask the server. */
    default Stream open(Stream stored, Task task) throws IOException {
        return resolve(stored);
    }

    /** Called now and then during playback, for servers that end silent sessions. */
    default void keepAlive(Task task) throws IOException {}

    /**
     * A programme guide in a format of its own.
     *
     * @param address as passed to {@link CatalogSink#guide}
     * @return null if the address leads to an XMLTV file
     */
    default Guide guide(String address) {
        return null;
    }
}
