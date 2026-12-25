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
 * the app itself, so that two can run at once and be moved without opening the video again. The same
 * goes for text inside files on this device. Pictures, streams and rare formats stay with the
 * engine.
 */
final class CaptionControl implements Session.Rules {
    /** Tracks can show up shortly after playback has started. */
    private static final int PATIENCE = 20, SETTLED = 2;

    /** Files without an index have to be searched from start to end. */
    private static final long LONGEST = 180_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Workers.single(), searches = Workers.single();
    private final Kadr app;
    private final VideoEngine engine;
    private final PlaybackPreferences preferences;
    private final UnaryOperator<String> names;
    private final CaptionClock clock = new CaptionClock();
    private final Set<CaptionDeck.Source> reading = new HashSet<>(), unreadable = new HashSet<>();
    final CaptionDeck deck;
    /** Files with a look of their own that the engine draws. */
    private CaptionDeck.Source drawn;
    private String current, address;
    /** Subtitle tracks of the file, and those of the engine that are the same. */
    private List<TextTracks.Info> infos = List.of();
    private List<Integer> twins = List.of();
    /** Rises with every opened video, so that older results are dropped. */
    private volatile int generation;
    private boolean decided, secret, looking;
    private int waited, seen;

    /**
     * @param names turns an address into a name that is safe to be remembered
     */
    CaptionControl(
            Kadr app,
            VideoEngine engine,
            PlaybackPreferences preferences,
            UnaryOperator<String> names) {
        this.app = app;
        this.engine = engine;
        this.preferences = preferences;
        this.names = names;
        deck = app.captions;
    }

    void close() {
        generation++;
        worker.shutdownNow();
        searches.shutdownNow();
    }

    public boolean resumes() {
        return preferences.resumes();
    }

    @Override
    public boolean asks() {
        return preferences.asks();
    }

    public void opening(String uri) {
        preferences.opening(uri);
        current = names.apply(uri);
        secret = app.privacy.secret(uri);
        decided = false;
        waited = seen = 0;
        unreadable.clear();
        reading.clear();
        drawn = null;
        address = uri;
        style();
        deck.open(current, beside(uri), remembers());
        look(uri);
        read();
    }

    private void look(String uri) {
        int opened = ++generation;
        infos = List.of();
        twins = List.of();
        looking = InsideTracks.possible(uri);
        if (!looking) return;
        searches.execute(
                () -> {
                    List<TextTracks.Info> found = InsideTracks.list(app, uri);
                    main.post(
                            () -> {
                                if (opened != generation) return;
                                infos = found;
                                looking = false;
                            });
                });
    }

    /** Text inside the file is offered if it surely is what the engine calls the same track. */
    private void compare() {
        List<Track> tracks = engine.tracks(Track.Kind.SUBTITLE);
        if (infos.size() != tracks.size()) return;
        List<Integer> same = new ArrayList<>();
        List<CaptionDeck.Source> inside = new ArrayList<>();
        for (TextTracks.Info info : infos) {
            Track track = tracks.get(info.index());
            String language = Languages.tag(track.language());
            boolean differs = !language.isEmpty() && !info.language().isEmpty()
                    && !language.equals(info.language());
            if (differs) return;
            same.add(info.text() ? track.id() : Track.NONE);
            if (info.text())
                inside.add(
                        new CaptionDeck.Source(
                                InsideTracks.name(info.index()),
                                name(info),
                                info.language(),
                                false));
        }
        twins = same;
        deck.offer(inside);
    }

    private String name(TextTracks.Info info) {
        String language = info.language().isEmpty() ? "" : CaptionSettings.name(app, info.language());
        StringJoiner name = new StringJoiner("  ·  ");
        if (!language.isEmpty()) name.add(language);
        if (!info.name().isEmpty() && !info.name().equalsIgnoreCase(language)) name.add(info.name());
        if (name.length() == 0) name.add(app.getString(R.string.track_number, info.index() + 1));
        if (info.forced()) name.add(app.getString(R.string.subtitles_forced));
        return name.toString();
    }

    /** Whether a track of the engine is offered as text already. */
    boolean covers(int track) {
        return twins.contains(track);
    }

    /** Whether this is what can be seen, no matter who draws it. */
    boolean shows(CaptionDeck.Source source) {
        CaptionDeck.Source first = deck.source(CaptionDeck.FIRST);
        int index = InsideTracks.index(source);
        return source.equals(first)
                || first == null
                        && index >= 0
                        && twins.get(index) == engine.selected(Track.Kind.SUBTITLE);
    }

    /** The video everything here belongs to. */
    String video() {
        return current;
    }

    boolean remembers() {
        return !secret
                && app.settings.get(Preferences.REMEMBER)
                && !app.settings.get(HistoryPreferences.INCOGNITO);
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
        if ((seen < SETTLED || looking) && waited < PATIENCE) return;
        decided = true;
        compare();
        decide();
    }

    private void decide() {
        if (deck.decided() && deck.source(CaptionDeck.FIRST) != null) {
            engine.select(Track.Kind.SUBTITLE, Track.NONE);
            read();
            return;
        }
        List<TrackRule.Option> sounds = options(Track.Kind.AUDIO);
        List<TrackRule.Option> subtitles = options(Track.Kind.SUBTITLE);
        subtitles.removeIf(option -> covers(Integer.parseInt(option.id())));
        for (CaptionDeck.Source source : deck.sources()) {
            int index = InsideTracks.index(source);
            boolean forced = index >= 0 && infos.get(index).forced();
            subtitles.add(
                    new TrackRule.Option(
                            source.uri(),
                            source.language(),
                            forced ? source.name() + " forced" : source.name(),
                            index < 0));
        }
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
        drawn = null;
        deck.choose(CaptionDeck.FIRST, null);
        preferences.chooseSubtitleTrack(track);
    }

    /**
     * @param source null for none
     */
    void choose(int slot, CaptionDeck.Source source) {
        deck.choose(slot, source);
        if (slot == CaptionDeck.FIRST) {
            drawn = null;
            engine.select(Track.Kind.SUBTITLE, Track.NONE);
        }
        unreadable.remove(source);
        read();
    }

    /** Adds a file and shows it, unless another video is running by now. */
    void add(String video, CaptionDeck.Source source) {
        deck.add(video, source, source.kept());
        if (video.equals(current)) choose(CaptionDeck.FIRST, source);
    }

    private void style() {
        engine.captions(
                CaptionStyle.of(app.settings), app.settings.get(CaptionPreferences.ENCODING));
    }

    /** The settings may have changed. Files follow at once, the rest when a video is opened. */
    void restyle(boolean encoding) {
        style();
        if (encoding) {
            deck.reload();
            unreadable.clear();
        }
        if (current != null) read();
    }

    /** Whether the engine draws the first subtitles, so that a new look needs a fresh start. */
    boolean needsReload() {
        return deck.source(CaptionDeck.FIRST) == null
                && engine.selected(Track.Kind.SUBTITLE) != Track.NONE;
    }

    /** Whether a file is drawn by the engine, which knows every effect of such files. */
    private boolean original(CaptionDeck.Source source) {
        int index = InsideTracks.index(source);
        boolean styled = index < 0 ? Captions.styled(source.name()) : infos.get(index).styled();
        return styled
                && app.settings.get(CaptionPreferences.ORIGINAL)
                && source.equals(deck.source(CaptionDeck.FIRST));
    }

    /** Hands files over that keep their look, and takes them back. */
    private void divide() {
        CaptionDeck.Source first = deck.source(CaptionDeck.FIRST);
        boolean wanted = first != null && original(first);
        if (!decided || wanted == (drawn != null)) return;
        if (!wanted) {
            drawn = null;
            engine.select(Track.Kind.SUBTITLE, Track.NONE);
            return;
        }
        drawn = first;
        if (InsideTracks.index(first) >= 0) {
            engine.select(Track.Kind.SUBTITLE, twins.get(InsideTracks.index(first)));
            delay();
            return;
        }
        String video = current;
        worker.execute(
                () -> {
                    String address = null;
                    try {
                        // The engine cannot open files of other apps by their address.
                        address =
                                first.uri().startsWith("file:")
                                        ? first.uri()
                                        : CaptionFiles.borrow(
                                                        app,
                                                        first.name(),
                                                        "",
                                                        CaptionFiles.read(app, first.uri()))
                                                .uri();
                    } catch (IOException gone) {
                        /* Then the app shows that it cannot be read. */
                    }
                    String file = address;
                    main.post(() -> draw(video, first, file));
                });
    }

    private void draw(String video, CaptionDeck.Source source, String file) {
        if (!video.equals(current) || !source.equals(drawn)) return;
        if (file == null) unreadable.add(source);
        else if (!engine.addSubtitles(file)) drawn = null;
        else delay();
    }

    private void delay() {
        long delay = deck.timing(CaptionDeck.FIRST).delay();
        if (delay != 0) engine.subtitleDelay(delay);
    }

    private void search(CaptionDeck.Source source) {
        int opened = generation;
        String uri = address;
        long near = Math.max(0, engine.position());
        long end = SystemClock.uptimeMillis() + LONGEST;
        searches.execute(
                () -> {
                    InsideTracks.read(
                            app,
                            uri,
                            InsideTracks.index(source),
                            near,
                            () -> opened == generation && SystemClock.uptimeMillis() < end,
                            found -> {
                                main.post(
                                        () -> {
                                            if (opened == generation) deck.loaded(source, found);
                                        });
                                return true;
                            });
                    main.post(
                            () -> {
                                if (opened == generation) reading.remove(source);
                            });
                });
    }

    /** Loads what is to be shown. */
    private void read() {
        divide();
        String encoding = app.settings.get(CaptionPreferences.ENCODING);
        for (CaptionDeck.Source source : deck.missing()) {
            if (unreadable.contains(source) || !reading.add(source)) continue;
            if (InsideTracks.index(source) >= 0) {
                search(source);
                continue;
            }
            int opened = generation;
            String language = source.language().isEmpty() ? language() : source.language();
            worker.execute(
                    () -> {
                        Captions captions = null;
                        try {
                            byte[] data = CaptionFiles.read(app, source.uri());
                            captions = Captions.parse(TextEncoding.decode(data, encoding, language));
                        } catch (IOException | RuntimeException gone) {
                            /* Reported by its absence. */
                        }
                        Captions found = captions;
                        main.post(
                                () -> {
                                    if (opened == generation) loaded(source, found);
                                });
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
        if (slot == CaptionDeck.FIRST && drawn != null) return List.of();
        if (!deck.active() || engine.position() < 0) return List.of();
        long time =
                clock.time(
                        engine.position(),
                        engine.playing(),
                        engine.speed(),
                        SystemClock.uptimeMillis());
        return deck.at(slot, time);
    }

    /** The first subtitles of the moment as plain text, or empty. */
    String text() {
        StringJoiner result = new StringJoiner("\n");
        for (Cue cue : now(CaptionDeck.FIRST)) result.add(cue.text());
        return result.toString();
    }

    /** Whether the engine draws the first file, which leaves its frame rate alone. */
    boolean drawn() {
        return drawn != null;
    }

    Timing timing(int slot) {
        if (slot == CaptionDeck.FIRST && deck.source(slot) == null)
            return Timing.NONE.withDelay(engine.subtitleDelay());
        return deck.timing(slot);
    }

    void timing(int slot, Timing timing) {
        if (slot == CaptionDeck.FIRST && deck.source(slot) == null)
            preferences.chooseSubtitleDelay(timing.delay());
        else {
            deck.timing(slot, timing);
            if (slot == CaptionDeck.FIRST && drawn != null) engine.subtitleDelay(timing.delay());
        }
    }
}
