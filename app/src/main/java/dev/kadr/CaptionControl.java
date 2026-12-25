package dev.kadr;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.UnaryOperator;

/**
 * Decides which tracks and subtitle files belong to the running video. Files are read and shown by
 * the app itself, so that two can run at once and be moved without opening the video again; what is
 * inside the video, also as pictures, stays with the engine.
 */
final class CaptionControl implements Session.Rules {
    /** Tracks can show up shortly after playback has started. */
    private static final int PATIENCE = 20, SETTLED = 2;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Workers.single();
    private final Kadr app;
    private final MediaEngine engine;
    private final PlaybackPreferences preferences;
    private final UnaryOperator<String> names;
    private final CaptionClock clock = new CaptionClock();
    private final Set<CaptionDeck.Source> reading = new HashSet<>(), unreadable = new HashSet<>();
    final CaptionDeck deck;
    private String current;
    private boolean decided;
    private int waited, seen;

    /**
     * @param names turns an address into a name that is safe to be remembered
     */
    CaptionControl(
            Kadr app,
            MediaEngine engine,
            PlaybackPreferences preferences,
            UnaryOperator<String> names) {
        this.app = app;
        this.engine = engine;
        this.preferences = preferences;
        this.names = names;
        deck = app.captions;
    }

    void close() {
        worker.shutdownNow();
    }

    public boolean resumes() {
        return preferences.resumes();
    }

    public void opening(String uri) {
        preferences.opening(uri);
        current = names.apply(uri);
        decided = false;
        waited = seen = 0;
        unreadable.clear();
        deck.open(current, beside(uri), remembers());
        read();
    }

    /** The video everything here belongs to. */
    String video() {
        return current;
    }

    boolean remembers() {
        return app.settings.get(Preferences.REMEMBER);
    }

    private List<CaptionDeck.Source> beside(String uri) {
        Video video = app.library.get(uri);
        List<CaptionDeck.Source> result = new ArrayList<>();
        if (video == null) return result;
        for (SideFile side : app.metadata.subtitles(video))
            result.add(
                    new CaptionDeck.Source(
                            side.uri(),
                            side.name(),
                            TrackRule.languageOf(side.name(), video.title()),
                            false));
        return result;
    }

    /** Call repeatedly while the video is playing. */
    void playing() {
        if (decided) return;
        waited++;
        if (!engine.tracks(Track.Kind.AUDIO).isEmpty()) seen++;
        if (seen < SETTLED && waited < PATIENCE) return;
        decided = true;
        decide();
    }

    private void decide() {
        if (deck.decided() && deck.source(CaptionDeck.FIRST) != null) {
            engine.select(Track.Kind.SUBTITLE, Track.NONE);
            return;
        }
        List<TrackRule.Option> sounds = options(Track.Kind.AUDIO);
        List<TrackRule.Option> subtitles = options(Track.Kind.SUBTITLE);
        for (CaptionDeck.Source source : deck.sources())
            subtitles.add(
                    new TrackRule.Option(source.uri(), source.language(), source.name(), true));
        String playing = Integer.toString(engine.selected(Track.Kind.AUDIO));
        boolean heard = preferences.chosen(Track.Kind.AUDIO);
        TrackRule.Choice choice =
                TrackRule.choose(
                        sounds,
                        sounds.stream().filter(o -> o.id().equals(playing)).findFirst().orElse(null),
                        subtitles,
                        heard
                                ? List.of()
                                : TrackRule.languages(
                                        app.settings.get(CaptionPreferences.AUDIO_LANGUAGES)),
                        understood(),
                        app.settings.get(CaptionPreferences.MODE));
        if (choice.audio() != null && !choice.audio().id().equals(playing))
            engine.select(Track.Kind.AUDIO, Integer.parseInt(choice.audio().id()));
        if (!preferences.chosen(Track.Kind.SUBTITLE) && !deck.decided()) show(choice.subtitle());
    }

    private void show(TrackRule.Option option) {
        CaptionDeck.Source file = null;
        for (CaptionDeck.Source source : deck.sources())
            if (option != null && source.uri().equals(option.id())) file = source;
        deck.suggest(file);
        int track = option == null || file != null ? Track.NONE : Integer.parseInt(option.id());
        if (engine.selected(Track.Kind.SUBTITLE) != track)
            engine.select(Track.Kind.SUBTITLE, track);
        read();
    }

    private List<String> understood() {
        List<String> chosen = TrackRule.languages(app.settings.get(CaptionPreferences.LANGUAGES));
        return chosen.isEmpty() ? List.of(language()) : chosen;
    }

    private String language() {
        return app.getResources().getConfiguration().getLocales().get(0).getLanguage();
    }

    private List<TrackRule.Option> options(Track.Kind kind) {
        List<TrackRule.Option> result = new ArrayList<>();
        for (Track track : engine.tracks(kind)) {
            String language = Languages.tag(track.language());
            result.add(
                    new TrackRule.Option(
                            Integer.toString(track.id()), language, track.name(), false));
        }
        return result;
    }

    /** A track inside the video, or {@link Track#NONE}. */
    void choose(int track) {
        deck.choose(CaptionDeck.FIRST, null);
        preferences.chooseSubtitleTrack(track);
    }

    /**
     * @param source null for none
     */
    void choose(int slot, CaptionDeck.Source source) {
        deck.choose(slot, source);
        if (slot == CaptionDeck.FIRST) engine.select(Track.Kind.SUBTITLE, Track.NONE);
        unreadable.remove(source);
        read();
    }

    /** Adds a file and shows it, unless another video is running by now. */
    void add(String video, CaptionDeck.Source source) {
        deck.add(video, source, source.kept());
        if (video.equals(current)) choose(CaptionDeck.FIRST, source);
    }

    /** Loads what is to be shown. */
    private void read() {
        for (CaptionDeck.Source source : deck.missing()) {
            if (unreadable.contains(source) || !reading.add(source)) continue;
            String language = source.language().isEmpty() ? language() : source.language();
            worker.execute(
                    () -> {
                        Captions captions = null;
                        try {
                            byte[] data = CaptionFiles.read(app, source.uri());
                            captions = Captions.parse(TextEncoding.decode(data, "", language));
                        } catch (IOException | RuntimeException gone) {
                            /* Reported by its absence. */
                        }
                        Captions found = captions;
                        main.post(() -> loaded(source, found));
                    });
        }
    }

    private void loaded(CaptionDeck.Source source, Captions captions) {
        reading.remove(source);
        if (captions == null || captions.cues().isEmpty()) unreadable.add(source);
        else deck.loaded(source, captions);
    }

    /** Whether a chosen file turned out to hold no subtitles that can be read. */
    boolean failed(CaptionDeck.Source source) {
        return unreadable.contains(source);
    }

    /** What is to be seen right now. */
    List<Cue> now(int slot) {
        if (!deck.active() || engine.position() < 0) return List.of();
        long time =
                clock.time(
                        engine.position(),
                        engine.playing(),
                        engine.speed(),
                        SystemClock.uptimeMillis());
        return deck.at(slot, time);
    }

    Timing timing(int slot) {
        if (slot == CaptionDeck.FIRST && deck.source(slot) == null)
            return Timing.NONE.withDelay(engine.subtitleDelay());
        return deck.timing(slot);
    }

    void timing(int slot, Timing timing) {
        if (slot == CaptionDeck.FIRST && deck.source(slot) == null)
            preferences.chooseSubtitleDelay(timing.delay());
        else deck.timing(slot, timing);
    }
}
