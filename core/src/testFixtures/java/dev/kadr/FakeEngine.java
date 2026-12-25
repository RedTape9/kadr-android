package dev.kadr;

import java.util.*;

/** Behaves like a real engine; {@link #advance} stands for the passing of time. */
public class FakeEngine implements MediaEngine {
    public static final String MISSING = "https://example.org/missing";
    private final Listener listener;
    private final Deque<Runnable> events = new ArrayDeque<>();
    private final Map<Track.Kind, Integer> selected = new EnumMap<>(Track.Kind.class);
    public final List<String> loaded = new ArrayList<>();
    public final List<Long> offsets = new ArrayList<>();
    public MediaOptions options;
    /** What every media contains. */
    public final List<Track> tracks =
            new ArrayList<>(
                    List.of(
                            new Track(Track.Kind.VIDEO, 0, "Video"),
                            new Track(Track.Kind.AUDIO, 1, "One"),
                            new Track(Track.Kind.AUDIO, 2, "Two"),
                            new Track(Track.Kind.SUBTITLE, 3, "Text")));
    private final List<Track> added = new ArrayList<>();
    public long length = 60_000, time;
    /** Of the video track, or 0 if the media does not say. */
    public float frames;
    public int pictures = 10;
    public boolean ducked;
    private boolean open, running, recording;
    private float speed = 1;
    private Zoom zoom = Zoom.NONE;
    private Look look = Look.PLAIN;
    private float ratio;
    public PictureSize size = new PictureSize(1920, 1080);
    private int volume = 100;
    private long subtitleDelay, audioDelay;
    private Equalizer equalizer;
    private Sound sound = Sound.PLAIN;
    private Processing processing = Processing.NONE;
    private Aspect aspect = Aspect.FIT;

    public FakeEngine(Listener listener) {
        this.listener = listener;
    }

    /** Delivers waiting events and plays on for the given time. */
    public void advance(long milliseconds) {
        for (int count = events.size(); count > 0; count--) events.remove().run();
        if (!playing()) return;
        time += milliseconds;
        if (length > 0 && time >= length) end();
    }

    /** The media ends or the server closes the connection. */
    public void end() {
        running = false;
        listener.ended();
    }

    public void fail(Failure cause) {
        close();
        listener.failed(cause);
    }

    @Override
    public void close() {
        open = running = recording = false;
        subtitleDelay = audioDelay = time = 0;
        events.clear();
        added.clear();
    }

    @Override
    public void load(String uri, long offset, MediaOptions options) {
        close();
        loaded.add(uri);
        offsets.add(offset);
        this.options = options;
        if (uri.equals(MISSING)) {
            events.add(() -> fail(Failure.NETWORK));
            return;
        }
        events.add(
                () -> {
                    open = running = true;
                    time = offset;
                    selected.put(Track.Kind.AUDIO, 1);
                    selected.put(Track.Kind.VIDEO, 0);
                    selected.put(Track.Kind.SUBTITLE, Track.NONE);
                    listener.playing();
                });
    }

    @Override
    public void play() {
        if (!open || running) return;
        running = true;
        events.add(listener::playing);
    }

    @Override
    public void pause() {
        if (!running) return;
        running = false;
        events.add(listener::paused);
    }

    @Override
    public boolean playing() {
        return running;
    }

    @Override
    public long position() {
        return open ? time : -1;
    }

    @Override
    public long duration() {
        return open ? length : 0;
    }

    @Override
    public void seek(long value) {
        if (seekable()) time = value;
    }

    @Override
    public void duck(boolean value) {
        ducked = value;
    }

    @Override
    public Set<Capability> capabilities() {
        return EnumSet.allOf(Capability.class);
    }

    public final List<Renderer> renderers = new ArrayList<>();
    public boolean searching;
    private Renderer renderer;

    @Override
    public void findRenderers(boolean wanted) {
        searching = wanted;
    }

    @Override
    public List<Renderer> renderers() {
        return List.copyOf(renderers);
    }

    @Override
    public Renderer renderer() {
        return renderer;
    }

    @Override
    public void renderer(Renderer value) {
        renderer = value;
    }

    @Override
    public boolean seekable() {
        return open && length > 0;
    }

    @Override
    public float speed() {
        return speed;
    }

    @Override
    public void speed(float value) {
        speed = Playback.speed(value);
    }

    @Override
    public int volume() {
        return volume;
    }

    @Override
    public void volume(int percent) {
        volume = Math.max(0, Math.min(MAX_VOLUME, percent));
    }

    @Override
    public List<Track> tracks(Track.Kind kind) {
        if (!open) return List.of();
        List<Track> result = new ArrayList<>(tracks);
        result.addAll(added);
        result.removeIf(track -> track.kind() != kind);
        if (kind == Track.Kind.VIDEO)
            result.replaceAll(
                    track ->
                            new Track(kind, track.id(), track.name(), "", "", 0, 0, 0, 0, 0, frames));
        return result;
    }

    @Override
    public int selected(Track.Kind kind) {
        return open ? selected.get(kind) : Track.NONE;
    }

    @Override
    public boolean select(Track.Kind kind, int id) {
        if (id != Track.NONE && tracks(kind).stream().noneMatch(track -> track.id() == id))
            return false;
        if (open) selected.put(kind, id);
        return open;
    }

    @Override
    public boolean addSubtitles(String uri) {
        if (!open) return false;
        added.add(new Track(Track.Kind.SUBTITLE, 100 + added.size(), uri));
        return select(Track.Kind.SUBTITLE, 99 + added.size());
    }

    @Override
    public long subtitleDelay() {
        return subtitleDelay;
    }

    @Override
    public boolean subtitleDelay(long milliseconds) {
        if (open) subtitleDelay = milliseconds;
        return open;
    }

    @Override
    public long audioDelay() {
        return audioDelay;
    }

    @Override
    public boolean audioDelay(long milliseconds) {
        if (open) audioDelay = milliseconds;
        return open;
    }

    @Override
    public Equalizer equalizer() {
        return equalizer;
    }

    @Override
    public void equalizer(Equalizer value) {
        equalizer = value;
    }

    @Override
    public List<Equalizer.Preset> equalizerPresets() {
        return List.of(new Equalizer.Preset("Flat", Equalizer.flat()));
    }

    @Override
    public List<Float> equalizerFrequencies() {
        return List.of(31f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f);
    }

    @Override
    public Sound sound() {
        return sound;
    }

    @Override
    public void sound(Sound value) {
        sound = value;
    }

    @Override
    public Processing processing() {
        return processing;
    }

    @Override
    public void processing(Processing value) {
        processing = value;
    }

    @Override
    public Aspect aspect() {
        return aspect;
    }

    @Override
    public void aspect(Aspect value) {
        aspect = value;
    }

    @Override
    public float ratio() {
        return ratio;
    }

    @Override
    public void ratio(float value) {
        ratio = value;
    }

    @Override
    public Look look() {
        return look;
    }

    @Override
    public void look(Look value) {
        look = value;
    }

    @Override
    public PictureSize size() {
        return open ? size : PictureSize.UNKNOWN;
    }

    @Override
    public Zoom zoom() {
        return zoom;
    }

    @Override
    public void zoom(Zoom value) {
        zoom = value;
    }

    @Override
    public List<Chapter> chapters() {
        if (!open || length <= 0) return List.of();
        return List.of(new Chapter("One", 0, 5000), new Chapter("", 5000, length - 5000));
    }

    @Override
    public int chapter() {
        return chapters().isEmpty() ? -1 : time < 5000 ? 0 : 1;
    }

    @Override
    public void chapter(int index) {
        List<Chapter> chapters = chapters();
        if (index >= 0 && index < chapters.size()) time = chapters.get(index).start();
    }

    @Override
    public Optional<Statistics> statistics() {
        return open
                ? Optional.of(new Statistics(1_000_000, 900_000, pictures, 10, pictures, 0, 0, 0, 0))
                : Optional.empty();
    }

    @Override
    public int buffered() {
        return open ? 100 : 0;
    }

    @Override
    public MediaInfo info() {
        List<Track> tracks = new ArrayList<>();
        for (Track.Kind kind : Track.Kind.values()) tracks.addAll(tracks(kind));
        return new MediaInfo("", "", "", tracks);
    }

    @Override
    public boolean startRecording(String directory) {
        if (!open || recording) return false;
        recording = true;
        events.add(() -> listener.recording(null));
        return true;
    }

    @Override
    public void stopRecording() {
        if (!recording) return;
        recording = false;
        events.add(() -> listener.recording("recording.ts"));
    }

    @Override
    public boolean recording() {
        return recording;
    }
}
