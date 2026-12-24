package dev.kadr;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceAddress;
import dev.kadr.sources.SourceException;

/** Finds out how to reach videos on servers right before the engine opens them. */
final class SourceEngine implements Session.Engine {
    private final VideoEngine engine;
    private final Network network;
    private final Library library;
    private final MediaEngine.Listener listener;
    private Task search = new Task();
    private int attempt;
    private boolean pending;

    SourceEngine(
            VideoEngine engine, Network network, Library library, MediaEngine.Listener listener) {
        this.engine = engine;
        this.network = network;
        this.library = library;
        this.listener = listener;
    }

    public void load(String uri, long offset, MediaOptions options) {
        search.cancel();
        int current = ++attempt;
        pending = false;
        SourceAddress video = SourceAddress.parse(uri);
        if (video == null) {
            engine.load(uri, offset, options);
            return;
        }
        // Without an entry its position could not be kept.
        if (library.get(uri) == null) library.add(uri, network.title(uri));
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
                                engine.load(playable.address(), offset, options);
                            }

                            public void failed(SourceException failure) {
                                if (current != attempt) return;
                                pending = false;
                                listener.failed(cause(failure));
                            }
                        });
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
