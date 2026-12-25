package dev.kadr;

import dev.kadr.iptv.Task;
import dev.kadr.sources.Entry;
import dev.kadr.sources.SourceAddress;
import dev.kadr.sources.SourceException;

import java.util.function.BooleanSupplier;

/** Finds out how to reach videos on servers right before the engine opens them. */
final class SourceEngine implements Session.Engine {
    private final VideoEngine engine;
    private final Network network;
    private final Library library;
    private final MediaEngine.Listener listener;
    private final BooleanSupplier resumes;
    private String opened;
    private Task search = new Task();
    private int attempt;
    private boolean pending;

    /**
     * @param resumes whether videos continue where they were left, here or on another device
     */
    SourceEngine(
            VideoEngine engine,
            Network network,
            Library library,
            MediaEngine.Listener listener,
            BooleanSupplier resumes) {
        this.engine = engine;
        this.network = network;
        this.library = library;
        this.listener = listener;
        this.resumes = resumes;
    }

    public void load(String uri, long offset, MediaOptions options) {
        search.cancel();
        int current = ++attempt;
        pending = false;
        boolean anew = !uri.equals(opened);
        opened = uri;
        SourceAddress video = SourceAddress.parse(uri);
        if (video == null) {
            engine.load(uri, offset, options);
            return;
        }
        // Without an entry its position could not be kept.
        if (library.get(uri) == null) library.visit(java.util.Map.of(uri, network.title(uri)));
        if (engine.playing()) engine.pause();
        pending = true;
        search =
                network.locate(
                        video,
                        new NetworkListener<>() {
                            public void done(Network.Playable playable) {
                                if (current != attempt) return;
                                pending = false;
                                engine.access(playable.access());
                                long start =
                                        anew ? start(playable.progress(), offset) : offset;
                                engine.load(playable.address(), start, options);
                            }

                            public void failed(SourceException failure) {
                                if (current != attempt) return;
                                pending = false;
                                listener.failed(cause(failure));
                            }
                        });
    }

    /** The video may have been watched on another device since. */
    private long start(Entry.Progress progress, long own) {
        if (progress == null || !resumes.getAsBoolean()) return own;
        return progress.finished() ? 0 : progress.position();
    }

    private static Failure cause(SourceException failure) {
        return switch (failure.reason()) {
            case UNAUTHORIZED, UNTRUSTED -> Failure.DENIED;
            case NOT_FOUND -> Failure.NOT_FOUND;
            case PROTECTED, WRONG_FORMAT -> Failure.FORMAT;
            default -> Failure.NETWORK;
        };
    }

    // Until then the engine still holds the previous video.

    public void play() {
        if (!pending) engine.play();
    }

    public void pause() {
        if (!pending) engine.pause();
    }

    public boolean playing() {
        return !pending && engine.playing();
    }

    public long position() {
        return pending ? -1 : engine.position();
    }

    public long duration() {
        return pending ? 0 : engine.duration();
    }

    public void seek(long value) {
        if (!pending) engine.seek(value);
    }

    public void duck(boolean value) {
        engine.duck(value);
    }
}
