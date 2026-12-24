package dev.kadr;

/** Lets {@link PlaybackPreferences} control any engine. */
public final class EngineTarget implements PlaybackPreferences.Target {
    private final MediaEngine engine;

    public EngineTarget(MediaEngine engine) {
        this.engine = engine;
    }

    public void speed(float value) {
        engine.speed(value);
    }

    public void scale(Aspect value) {
        engine.aspect(value);
    }

    public boolean audioTrack(int id) {
        return select(Track.Kind.AUDIO, id);
    }

    public boolean subtitleTrack(int id) {
        return select(Track.Kind.SUBTITLE, id);
    }

    private boolean select(Track.Kind kind, int id) {
        boolean exists =
                id == Track.NONE || engine.tracks(kind).stream().anyMatch(t -> t.id() == id);
        return exists && engine.select(kind, id);
    }

    public boolean audioDelay(long millis) {
        return engine.audioDelay(millis);
    }

    public boolean subtitleDelay(long millis) {
        return engine.subtitleDelay(millis);
    }
}
