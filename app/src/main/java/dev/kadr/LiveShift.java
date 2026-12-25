package dev.kadr;

import dev.kadr.iptv.*;

import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Pausing and rewinding what is broadcast now, with the help of a {@link LiveBuffer}. Past
 * programmes from the provider's archive are played by {@link Timeshift} instead.
 */
final class LiveShift {
    enum Mode {
        OFF,
        /** The buffer starts when the user pauses. */
        PAUSE,
        /** It is always possible to go back. */
        ALWAYS
    }

    static final Setting.Choice<Mode> MODE =
            Setting.choice("iptv.shift.mode", List.of(Mode.values()), Mode.PAUSE);

    static final Setting.Choice<Integer> MINUTES =
            Setting.choice("iptv.shift.minutes", List.of(15, 30, 60, 120, 240), 60);

    /** In megabytes. */
    static final Setting.Choice<Integer> SIZE =
            Setting.choice("iptv.shift.size", List.of(500, 1000, 2000, 4000, 8000), 2000);

    static final Setting<Boolean> CARD = Setting.toggle("iptv.shift.card", false);

    /** The buffer cannot hold these channels, but the engine may be able to play them. */
    private static final Set<IptvException.Reason> UNSUITABLE =
            EnumSet.of(
                    IptvException.Reason.WRONG_FORMAT,
                    IptvException.Reason.SEPARATE_SOUND,
                    IptvException.Reason.PROTECTED,
                    IptvException.Reason.STORAGE);

    private static final long LIVE = -1;

    /** Nobody notices less. */
    private static final long CLOSE = 3000;

    private final Kadr app;
    private final MediaEngine engine;
    private LiveBuffer buffer;
    private long target = LIVE, base, delay, played;

    LiveShift(Kadr app, MediaEngine engine) {
        this.app = app;
        this.engine = engine;
    }

    boolean on() {
        return buffer != null;
    }

    /**
     * @return whether the channel will come from the buffer
     */
    boolean begin(IptvEntry channel, RecordingRun.Origin origin, long grace) {
        end();
        Settings settings = app.settings;
        boolean card = settings.get(CARD);
        long most = settings.get(SIZE) * 1_000_000L;
        // Never uses more than half of what is free.
        most = Math.min(most, LiveBuffer.free(app, card) / 2);
        if (most < RecordingRun.RESERVE) return false;
        try {
            buffer =
                    new LiveBuffer(
                            app,
                            channel,
                            origin,
                            grace,
                            settings.get(MINUTES) * 60_000L,
                            most,
                            card);
        } catch (IOException full) {
            return false;
        }
        app.buffer = buffer;
        target = LIVE;
        base = played = 0;
        delay = Long.MAX_VALUE;
        return true;
    }

    void end() {
        if (buffer == null) return;
        app.buffer = null;
        buffer.close();
        buffer = null;
    }

    /** Asked whenever the engine opens the channel, also after an interruption. */
    String address() {
        long from = target != LIVE ? target : Math.max(0, buffer.end() - delay());
        StreamRing.Place place = buffer.at(from);
        base = place.time();
        // Goes on there if the engine has to open it again.
        if (target != LIVE) target = base;
        played = base;
        return buffer.address(place);
    }

    private long delay() {
        return delay == Long.MAX_VALUE ? 1000 : delay;
    }

    /** The user has paused here. */
    void hold() {
        target = played;
    }

    /** Called regularly while playing. */
    void check() {
        if (buffer == null || !engine.playing()) return;
        played = Math.min(buffer.end(), base + Math.max(0, engine.position()));
        if (target == LIVE) delay = Math.min(delay, buffer.end() - played);
        else target = played;
    }

    boolean unsuitable() {
        return buffer != null && UNSUITABLE.contains(buffer.failure());
    }

    /**
     * What is there, in milliseconds.
     *
     * @param behind how far the picture is behind the broadcast, or 0 if it is live
     */
    record State(long start, long end, long played, long behind) {}

    /** Null without a buffer. */
    State state() {
        if (buffer == null || buffer.empty()) return null;
        long end = Math.max(0, buffer.end() - delay());
        long behind = Math.max(0, end - played);
        return new State(
                Math.min(buffer.start(), end),
                end,
                Math.min(end, played),
                target == LIVE && engine.playing() || behind < CLOSE ? 0 : behind);
    }

    /**
     * Decides where the engine starts when it opens the channel the next time.
     *
     * @param time see {@link State}
     */
    void aim(long time) {
        State state = state();
        target = state == null || time >= state.end() - CLOSE ? LIVE : Math.max(state.start(), time);
    }
}
