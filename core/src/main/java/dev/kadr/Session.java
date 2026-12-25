package dev.kadr;

import java.util.List;
import java.util.function.Function;

/** Plays a queue and keeps it going. The caller supplies the time in milliseconds. */
public final class Session {
    public interface Engine {
        /** Opens and plays the media. */
        void load(String uri, long offset, MediaOptions options);

        void pause();

        void play();

        boolean playing();

        /** -1 while nothing is open. */
        long position();

        /** 0 for live streams and while unknown. */
        long duration();

        void seek(long value);

        /** Lowers the volume for an announcement without changing the chosen volume. */
        void duck(boolean value);
    }

    /** The system's permission to be heard. */
    public interface Audio {
        boolean request();
    }

    /** Someone who limits how much is watched. */
    public interface Allowance {
        void tick(boolean playing, long now);

        /** Asked before the queue moves on; returns whether it may. */
        boolean next();

        /** While this holds nothing plays. */
        boolean expired();
    }

    /** Lets preferences take part in opening a video. */
    public interface Rules {
        /** Whether a video opened anew continues where it was left. */
        boolean resumes();

        /** Whether to ask before continuing. */
        default boolean asks() {
            return false;
        }

        /** Called right before the engine loads the video, also when it reconnects. */
        void opening(String uri);
    }

    private static final Rules DEFAULTS =
            new Rules() {
                public boolean resumes() {
                    return true;
                }

                public void opening(String uri) {}
            };

    private static final Allowance UNLIMITED =
            new Allowance() {
                public void tick(boolean playing, long now) {}

                public boolean next() {
                    return true;
                }

                public boolean expired() {
                    return false;
                }
            };

    private final Library library;
    private final Engine engine;
    private final Audio audio;
    private final Function<String, MediaOptions> options;
    private final Rules rules;
    private final AudioFocus focus = new AudioFocus();
    private final StallDetector stall = new StallDetector();
    private Reconnect reconnect = new Reconnect();
    private Playback policy;
    private boolean ended, active, open, connected, played;
    private long resume, length, network, question;
    private boolean last;
    private Allowance allowance = UNLIMITED;
    private Failure failure;

    public Session(Library library, Engine engine) {
        this(library, engine, () -> true, uri -> MediaOptions.DEFAULT);
    }

    public Session(
            Library library, Engine engine, Audio audio, Function<String, MediaOptions> options) {
        this(library, engine, audio, options, DEFAULTS);
    }

    public Session(
            Library library,
            Engine engine,
            Audio audio,
            Function<String, MediaOptions> options,
            Rules rules) {
        this.library = library;
        this.engine = engine;
        this.audio = audio;
        this.options = options;
        this.rules = rules;
    }

    public void allowance(Allowance value) {
        allowance = value;
    }

    /** Applies from the next lost connection on. */
    public void reconnect(int attempts, long firstDelay) {
        reconnect = new Reconnect(attempts, firstDelay);
    }

    /** Applies at once, without disturbing a running reconnection. */
    public void attempts(int count) {
        reconnect.limit(count);
    }

    public void start(List<String> items, String uri) {
        checkpoint();
        Playback previous = policy;
        policy = new Playback(items, uri);
        if (previous != null) policy.keepTimer(previous);
        load(uri, rules.resumes(), rules.asks());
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

    /** Whether playback is wanted, even while the media is still opening or reconnecting. */
    public boolean active() {
        return active;
    }

    /** Whether the system has to keep telling this app about other sounds. */
    public boolean needsAudio() {
        return active || focus.interrupted();
    }

    /** A stream without a known length. */
    public boolean live() {
        String uri = current();
        if (uri == null || !Protocols.network(uri) || length > 0) return false;
        Video entry = library.get(uri);
        return entry == null || entry.duration() <= 0;
    }

    /** Null unless playback was given up. */
    public Failure failure() {
        return failure;
    }

    /** Whether the current video has run since it was opened, even if it is lost by now. */
    public boolean played() {
        return played;
    }

    public boolean reconnecting() {
        return active && reconnect.attempt() > 0 && !connected;
    }

    public Reconnect reconnect() {
        return reconnect;
    }

    /**
     * The position a video was left at, while it waits for {@link #answer} whether to go on
     * there; otherwise 0.
     */
    public long question() {
        return question;
    }

    public void answer(boolean goOn) {
        if (question == 0) return;
        question = 0;
        if (!goOn) resume = 0;
        open();
    }

    /** Whether the queue ends with the current video. */
    public void stopAfterThis(boolean value) {
        last = value;
    }

    private void load(String uri, boolean keep) {
        load(uri, keep, false);
    }

    private void load(String uri, boolean keep, boolean ask) {
        ended = uri == null;
        active = false;
        close();
        length = resume = question = 0;
        last = false;
        failure = null;
        focus.clear();
        if (ended) return;
        Video entry = library.get(uri);
        if (keep && entry != null && !live()) resume = entry.position();
        if (ask && resume > 0) question = resume;
        else open();
    }

    /** Opens the current media at the last known position. */
    private void open() {
        failure = null;
        played = false;
        reconnect.reset();
        active = requestAudio();
        if (active) connect();
        else failure = Failure.AUDIO_BUSY;
    }

    private boolean requestAudio() {
        if (!audio.request()) return false;
        focus.granted();
        engine.duck(false);
        return true;
    }

    private void connect() {
        stall.reset();
        open = true;
        connected = false;
        rules.opening(current());
        engine.load(current(), live() ? 0 : resume, options.apply(current()));
    }

    public void checkpoint() {
        if (ended || !open || current() == null) return;
        track();
        if (!live() && engine.position() >= 0) library.progress(current(), resume, length);
    }

    private void track() {
        length = Math.max(length, engine.duration());
        if (engine.position() >= 0) resume = engine.position();
    }

    /** Leaves the current media, which can be continued later like any other. */
    public void leave() {
        checkpoint();
        close();
        focus.clear();
        reconnect.reset();
        active = false;
        ended = true;
        policy = null;
        failure = null;
    }

    public void select(String uri) {
        checkpoint();
        boolean reload = uri.equals(current());
        load(policy.select(uri), reload || rules.resumes(), !reload && rules.asks());
    }

    /** Opens the current media again at its position, for example on another device. */
    public void reload() {
        if (ended || current() == null) return;
        checkpoint();
        close();
        focus.clear();
        open();
    }

    public void step(int direction, boolean automatic) {
        if (!automatic) checkpoint();
        else if (!live()) {
            long end = Math.max(length, engine.duration());
            library.progress(current(), end, end);
        }
        boolean stop =
                automatic && last && policy.repeat != Playback.Repeat.ONE || !allowance.next();
        load(
                stop ? null : policy.advance(direction, automatic),
                rules.resumes(),
                !automatic && rules.asks());
    }

    public void seek(long time) {
        engine.seek(Playback.clamp(time, engine.duration()));
    }

    public void pause() {
        focus.clear();
        hold();
    }

    private void hold() {
        active = false;
        reconnect.reset();
        if (engine.playing()) engine.pause();
        checkpoint();
    }

    public void toggle() {
        if (allowance.expired() && !active) return;
        if (question > 0) answer(true);
        else if (ended) load(current(), true);
        else if (active) pause();
        else if (!open) open();
        else if (requestAudio()) play();
    }

    private void play() {
        active = true;
        engine.play();
    }

    /** Another app or a call wants to be heard, or has finished. */
    public void focus(AudioFocus.Change change) {
        AudioFocus.Action action = focus.change(change, active);
        engine.duck(focus.ducked());
        if (action == AudioFocus.Action.PAUSE) hold();
        if (action != AudioFocus.Action.RESUME) return;
        if (open) play();
        else {
            active = true;
            connect();
        }
    }

    /** The engine has started or continued. */
    public void playing(long now) {
        if (!open) return;
        connected = played = true;
        reconnect.connected(now);
        if (live()) library.progress(current(), 0, 0);
        if (!active) engine.pause();
    }

    /** The engine reached the end, or the server closed the stream. */
    public void completed(long now) {
        if (!open) return;
        length = Math.max(length, engine.duration());
        if (live() || !active) lost(Failure.NETWORK, now);
        else step(1, true);
    }

    public void failed(Failure cause, long now) {
        if (open) lost(cause, now);
    }

    private void lost(Failure cause, long now) {
        if (!live() && resume > 0) library.progress(current(), resume, length);
        close();
        if (!active) return;
        boolean retry = cause == Failure.NETWORK && Protocols.network(current());
        if (!retry || !reconnect.lost(now)) giveUp(cause);
    }

    private void close() {
        open = connected = false;
    }

    private void giveUp(Failure cause) {
        active = false;
        focus.clear();
        failure = cause;
    }

    /**
     * Replaces the engine's vague network error with the result of a closer look at the address.
     * Sources that never played are given up if the reason is not going to change.
     */
    public void diagnosed(String uri, Failure cause) {
        if (cause == Failure.NETWORK || !uri.equals(current())) return;
        if (failure == Failure.NETWORK) failure = cause;
        boolean certain = cause != Failure.FORMAT || reconnect.attempt() > 1;
        if (active && reconnect.waiting() && !played && certain) giveUp(cause);
    }

    /** The device's connection; streams do not survive a change of network. */
    public void network(long id, long now) {
        boolean changed = network != 0 && network != id;
        network = id;
        if (!changed || !active) return;
        if (open && live()) close();
        else if (!reconnect.waiting()) return;
        reconnect.now(now);
    }

    public void tick(long now) {
        if (policy == null || ended) return;
        allowance.tick(engine.playing(), now);
        if (active && allowance.expired()) pause();
        if (policy.sleepDue(now)) {
            pause();
            return;
        }
        if (active && reconnect.due(now)) connect();
        if (!open) return;
        track();
        if (active
                && Protocols.network(current())
                && stall.stalled(engine.position(), engine.playing(), now)) {
            lost(Failure.NETWORK, now);
            return;
        }
        long target = policy.loopTarget(engine.position());
        if (target >= 0 && engine.playing()) seek(target);
    }
}
