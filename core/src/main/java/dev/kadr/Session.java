package dev.kadr;

import java.util.List;

public final class Session {
    public interface Engine {
        void load(String uri, long offset);

        void pause();

        void play();

        boolean playing();

        long position();

        long duration();

        void seek(long value);
    }

    private final Library library;
    private final Engine engine;
    private Playback policy;
    private boolean ended;

    public Session(Library library, Engine engine) {
        this.library = library;
        this.engine = engine;
    }

    public void start(List<String> items, String uri) {
        checkpoint();
        policy = new Playback(items, uri);
        load(uri);
    }

    public Playback policy() {
        return policy;
    }

    public String current() {
        return policy == null ? null : policy.current();
    }

    public boolean ended() {
        return ended;
    }

    private void load(String uri) {
        ended = uri == null;
        if (!ended) {
            Video entry = library.get(uri);
            engine.load(uri, entry == null ? 0 : entry.position());
        }
    }

    public void checkpoint() {
        if (!ended && current() != null && engine.position() >= 0)
            library.progress(current(), engine.position(), engine.duration());
    }

    public void select(String uri) {
        checkpoint();
        load(policy.select(uri));
    }

    public void step(int direction, boolean automatic) {
        if (automatic) library.progress(current(), 0, engine.duration());
        else checkpoint();
        load(policy.advance(direction, automatic));
    }

    public void seek(long time) {
        engine.seek(Playback.clamp(time, engine.duration()));
    }

    public void pause() {
        if (engine.playing()) engine.pause();
        checkpoint();
    }

    public void toggle() {
        if (ended) load(current());
        else if (engine.playing()) pause();
        else engine.play();
    }

    public void tick(long now) {
        if (policy == null || ended) return;
        if (policy.sleepDue(now)) {
            pause();
            return;
        }
        long target = policy.loopTarget(engine.position());
        if (target >= 0 && engine.playing()) seek(target);
    }
}
