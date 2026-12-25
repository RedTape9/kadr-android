package dev.kadr;

import dev.kadr.sources.*;

import java.util.*;
import java.util.function.BiConsumer;

/** Saves the library as before and also tells servers how far their videos have been watched. */
final class ProgressReports implements Library.Store {
    /** The rest may be credits, and progress is only saved from time to time. */
    private static final long REST = 15_000;

    private static final double REST_SHARE = .1;

    /** What has happened to one video. */
    record Report(long position, long duration, boolean finished) {}

    private final Library.Store store;
    private final BiConsumer<SourceAddress, Report> server;
    private final Map<String, Long> positions = new HashMap<>();
    private boolean quiet;

    ProgressReports(Library.Store store, BiConsumer<SourceAddress, Report> server) {
        this.store = store;
        this.server = server;
    }

    /** Videos of the library as it was saved. */
    void known(Collection<Video> videos) {
        for (Video video : videos) positions.putIfAbsent(video.uri(), video.position());
    }

    /** For changes that say nothing about watching, such as those from an old backup. */
    void quietly(Runnable changes) {
        quiet = true;
        try {
            changes.run();
        } finally {
            quiet = false;
        }
    }

    public void upsert(Collection<Video> videos) {
        store.upsert(videos);
        for (Video video : videos) {
            SourceAddress address = SourceAddress.parse(video.uri());
            if (address != null) changed(address, video);
        }
    }

    private void changed(SourceAddress address, Video video) {
        long before = positions.getOrDefault(video.uri(), 0L);
        positions.put(video.uri(), video.position());
        // Favourites and titles do not concern the server.
        if (quiet || before == video.position()) return;
        long rest = video.duration() - before;
        boolean finished =
                video.position() == 0
                        && video.duration() > 0
                        && rest <= Math.max(REST, video.duration() * REST_SHARE);
        server.accept(address, new Report(video.position(), video.duration(), finished));
    }

    public void mark(String uri, long time, boolean set) {
        store.mark(uri, time, set);
    }

    public void delete(String uri) {
        positions.remove(uri);
        store.delete(uri);
    }
}
