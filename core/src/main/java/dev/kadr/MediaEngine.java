package dev.kadr;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A complete video engine. Several may exist at once; none of them handles audio focus.
 *
 * <p>Volume, speed, equalizer, aspect and zoom are kept when other media is loaded. Tracks, delays,
 * chapters, statistics and recordings belong to the current media and are only available while it is
 * open. A feature missing from {@link #capabilities()} does nothing. All calls and events use the
 * main thread.
 */
public interface MediaEngine extends Session.Engine {
    int MAX_VOLUME = 200;
    float MAX_ZOOM = 4;

    enum Capability {
        TRACKS,
        EXTERNAL_SUBTITLES,
        SUBTITLE_DELAY,
        AUDIO_DELAY,
        EQUALIZER,
        VOLUME_BOOST,
        ASPECT,
        ZOOM,
        SPEED,
        CHAPTERS,
        STATISTICS,
        RECORDING,
        MEDIA_OPTIONS,
        /** Playing on another device. */
        RENDERER
    }

    interface Listener {
        void playing();

        void paused();

        void ended();

        /** The media is closed; it has to be loaded again. */
        void failed(Failure cause);

        /**
         * @param file the finished recording, or null when one has just started
         */
        default void recording(String file) {}
    }

    Set<Capability> capabilities();

    boolean seekable();

    float speed();

    void speed(float value);

    int volume();

    /**
     * @param percent 100 is the original level
     */
    void volume(int percent);

    List<Track> tracks(Track.Kind kind);

    /** The id of the selected track or {@link Track#NONE}. */
    int selected(Track.Kind kind);

    /**
     * @param id a track id or {@link Track#NONE} to turn this kind off
     */
    boolean select(Track.Kind kind, int id);

    boolean addSubtitles(String uri);

    long subtitleDelay();

    boolean subtitleDelay(long milliseconds);

    long audioDelay();

    boolean audioDelay(long milliseconds);

    /** Null while the equalizer is off. */
    Equalizer equalizer();

    void equalizer(Equalizer value);

    List<Equalizer.Preset> equalizerPresets();

    /** Center frequencies of the bands in hertz. */
    List<Float> equalizerFrequencies();

    Aspect aspect();

    void aspect(Aspect value);

    float zoom();

    void zoom(float factor);

    List<Chapter> chapters();

    /** Index of the running chapter or -1. */
    int chapter();

    void chapter(int index);

    Optional<Statistics> statistics();

    MediaInfo info();

    /**
     * Copies what is being played into a new file. Seeking is not possible meanwhile.
     *
     * @param directory an existing directory the app may write to
     */
    boolean startRecording(String directory);

    void stopRecording();

    boolean recording();

    /** Looks for devices that can play media, for as long as somebody wants to know. */
    default void findRenderers(boolean wanted) {}

    /** Devices found so far, which may change at any time while they are looked for. */
    default List<Renderer> renderers() {
        return List.of();
    }

    /** The device that plays instead of this one, or null. */
    default Renderer renderer() {
        return null;
    }

    /**
     * Takes effect when media is loaded the next time.
     *
     * @param value one of {@link #renderers} or null for this device
     */
    default void renderer(Renderer value) {}
}
