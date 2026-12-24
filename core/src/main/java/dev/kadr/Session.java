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

    /** Lets preferences take part in opening a video. */
    public interface Rules {
        /** Whether a video opened anew continues where it was left. */
        boolean resumes();

        /** Called right before the engine loads the video. */
        void opening(String uri);
    }

    private static final Rules DEFAULTS =
            new Rules() {
                public boolean resumes() {
                    return true;
                }

                public void opening(String uri) {}
            };

    private final Library library;
    private final Engine engine;
    private final Rules rules;
    private Playback policy;
    private boolean ended;

    public Session(Library library, Engine engine) {
        this(library, engine, DEFAULTS);
    }

    public Session(Library library, Engine engine, Rules rules) {
        this.library = library;
        this.engine = engine;
        this.rules = rules;
    }

    public void start(List<String> items, String uri) {
        checkpoint();
        policy = new Playback(items, uri);
        load(uri, rules.resumes());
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

    private void load(String uri, boolean resume) {
        ended = uri == null;
        if (!ended) {
            Video entry = library.get(uri);
            rules.opening(uri);
            engine.load(uri, resume && entry != null ? entry.position() : 0);
        }
    }

    public void checkpoint() {
        if (!ended && current() != null && engine.position() >= 0)
            library.progress(current(), engine.position(), engine.duration());
    }

    public void select(String uri) {
        checkpoint();
        boolean reload = uri.equals(current());
        load(policy.select(uri), reload || rules.resumes());
    }

    public void step(int direction, boolean automatic) {
        if (automatic) library.progress(current(), 0, engine.duration());
        else checkpoint();
        load(policy.advance(direction, automatic), rules.resumes());
    }

    public void seek(long time) {
        engine.seek(Playback.clamp(time, engine.duration()));
    }

    public void pause() {
        if (engine.playing()) engine.pause();
        checkpoint();
    }

    public void toggle() {
        if (ended) load(current(), true);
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
