package dev.kadr;

import android.content.Context;

import dev.kadr.iptv.*;
import dev.kadr.sources.Content;
import dev.kadr.sources.Relay;
import dev.kadr.sources.SourceException;

import java.io.File;
import java.io.IOException;

/**
 * The last part of the channel that is on. The player and a recording read from it, so that a
 * single connection to the provider is enough. That connection starts with the first reader, when
 * the player has closed the previous one.
 */
final class LiveBuffer {
    private static final Relay RELAY = new Relay();

    /** Only one channel is on at a time. */
    private static int count;

    private final StreamRing ring;
    private final LiveFeed feed;
    private final Task task = new Task();
    private boolean started;
    private volatile IptvException.Reason failure;
    final long source;
    final String key;

    /**
     * @param origin how to reach the channel
     * @param grace see {@link LiveFeed}
     */
    LiveBuffer(
            Context context,
            IptvEntry channel,
            RecordingRun.Origin origin,
            long grace,
            long longest,
            long most,
            boolean card)
            throws IOException {
        source = channel.source();
        key = channel.key();
        ring = new StreamRing(new File(folder(context, card), "" + ++count), longest, most);
        feed = new LiveFeed(origin, ring, grace);
    }

    private static File folder(Context context, boolean card) {
        File[] places = context.getExternalCacheDirs();
        File place = card && places.length > 1 && places[1] != null ? places[1] : null;
        return new File(place == null ? context.getCacheDir() : place, "live");
    }

    /** Whether there is a memory card to choose. */
    static boolean card(Context context) {
        File[] places = context.getExternalCacheDirs();
        return places.length > 1 && places[1] != null;
    }

    /** Free bytes where the buffer would be. */
    static long free(Context context, boolean card) {
        File place = folder(context, card).getParentFile();
        return place == null ? 0 : place.getUsableSpace();
    }

    /** Removes what is left from a crash. Blocks. */
    static void clean(Context context) {
        StreamRing.clean(folder(context, false));
        StreamRing.clean(folder(context, true));
    }

    boolean of(long source, String key) {
        return this.source == source && this.key.equals(key);
    }

    StreamRing.Place at(long time) {
        return ring.at(time);
    }

    long start() {
        return ring.start();
    }

    long end() {
        return ring.end();
    }

    /** Why nothing more arrives, or null. */
    IptvException.Reason failure() {
        return failure;
    }

    boolean empty() {
        return ring.empty();
    }

    /** Where this device hands out the channel from a moment on. */
    String address(StreamRing.Place from) {
        Content content =
                (offset, current) -> {
                    connect();
                    return new Content.Part(ring.read(from), 0, -1, "video/mp2t", "");
                };
        try {
            return RELAY.publish(content, "live.ts");
        } catch (SourceException impossible) {
            // Leads to an error of the player, like any other server that is gone.
            return "http://127.0.0.1:9/";
        }
    }

    private synchronized void connect() {
        if (started) return;
        started = true;
        new Thread(() -> failure = feed.run(task), "live-buffer").start();
    }

    void close() {
        task.cancel();
        // Deleting large files takes a moment.
        new Thread(ring::close, "live-buffer-end").start();
    }
}
