package dev.kadr;

import android.os.SystemClock;
import android.view.ViewGroup;

import dev.kadr.iptv.*;

import java.util.List;

/** One of several channels that are shown at once, with an engine of its own. */
final class MultiTile implements MediaEngine.Listener {
    enum State {
        LOADING,
        PLAYING,
        /** Given up after several attempts. */
        FAILED,
        /** Recordings or other pictures use every connection of the source. */
        OCCUPIED,
        /** Not for the active profile. */
        LOCKED
    }

    private static final long GUIDE = 60_000;
    final IptvEntry channel;
    private final MultiPlayer player;
    private final Iptv iptv;
    private final Reconnect reconnect = new Reconnect();
    private VideoEngine engine;
    private ViewGroup container;
    private List<IptvPlayable> variants = List.of();
    private Fallback fallback = new Fallback(0);
    private State state = State.LOADING;
    private boolean audible, ducked, closed, tired;
    private long checked;
    private int shown, lost;
    /** The source it is connected to, or 0. */
    private long source;

    MultiTile(MultiPlayer player, Iptv iptv, IptvEntry channel) {
        this.player = player;
        this.iptv = iptv;
        this.channel = channel;
    }

    State state() {
        return state;
    }

    /** Whether the device loses many pictures of it. */
    boolean tired() {
        return tired;
    }

    long source() {
        return source;
    }

    VideoEngine engine() {
        return engine;
    }

    void open() {
        if (iptv.parental.refuses(new LiveRequest(null, 0, channel))) {
            change(State.LOCKED);
            return;
        }
        change(State.LOADING);
        guide();
        iptv.locked(
                channel,
                locked -> {
                    if (closed || state != State.LOADING) return;
                    if (locked) change(State.LOCKED);
                    else iptv.streams(channel, player.quality(), this::found);
                });
    }

    /** The programme that is on may be too much for the active profile. */
    private void guide() {
        checked = SystemClock.elapsedRealtime();
        long now = System.currentTimeMillis();
        iptv.<List<Programme>>guides(
                guides -> guides.unlimited().programmes(channel, now, now + 1),
                List.of(),
                found -> {
                    if (closed || found.isEmpty() || !iptv.parental.refuses(found.get(0))) return;
                    stop();
                    change(State.LOCKED);
                });
    }

    private void found(List<IptvPlayable> found) {
        if (closed || state != State.LOADING) return;
        variants = found;
        fallback = new Fallback(found.size());
        if (found.isEmpty()) change(State.FAILED);
        else connect();
    }

    private void connect() {
        IptvPlayable chosen = variants.get(fallback.current());
        source = 0;
        if (!player.room(this, chosen.source(), chosen.connections())) {
            stop();
            change(State.OCCUPIED);
            return;
        }
        source = chosen.source();
        player.connected();
        if (!chosen.temporary()) {
            load(chosen);
            return;
        }
        iptv.fresh(
                chosen,
                new IptvListener<>() {
                    public void done(IptvPlayable found) {
                        if (!closed && state == State.LOADING) load(found);
                    }

                    public void failed(IptvException failure) {
                        if (!closed) lost();
                    }
                });
    }

    private void load(IptvPlayable chosen) {
        if (engine == null) {
            engine = player.create(this);
            if (container != null) engine.attach(container);
        }
        String address = Protocols.relayed(chosen.stream().address(), chosen.options().udpxy());
        shown = lost = 0;
        engine.load(
                address,
                0,
                LiveTv.options(iptv.settings, chosen, player.quality())
                        .withHardware(iptv.settings.get(Preferences.HARDWARE)));
        listen();
    }

    private void change(State next) {
        state = next;
        player.changed();
    }

    /** Only one channel can be heard. */
    void audible(boolean on, boolean ducked) {
        audible = on;
        this.ducked = ducked;
        listen();
    }

    private void listen() {
        if (engine == null) return;
        engine.volume(audible ? 100 : 0);
        engine.duck(audible && ducked);
    }

    void attach(ViewGroup view) {
        container = view;
        if (engine != null) engine.attach(view);
    }

    void resized() {
        if (engine != null) engine.resized();
    }

    @Override
    public void playing() {
        if (closed) return;
        reconnect.connected(SystemClock.elapsedRealtime());
        fallback.playing(SystemClock.elapsedRealtime());
        listen();
        if (player.paused()) engine.pause();
        change(State.PLAYING);
    }

    @Override
    public void paused() {}

    @Override
    public void ended() {
        if (!closed) lost();
    }

    @Override
    public void failed(Failure cause) {
        if (!closed) lost();
    }

    private void lost() {
        long now = SystemClock.elapsedRealtime();
        if (state == State.LOCKED || state == State.OCCUPIED) return;
        change(State.LOADING);
        if (fallback.next(now)) connect();
        else if (!reconnect.lost(now)) {
            stop();
            change(State.FAILED);
        }
    }

    /** Called about once per second. */
    void tick(long now) {
        if (reconnect.due(now)) connect();
        if (now - checked > GUIDE && state == State.PLAYING) {
            guide();
            measure();
        }
    }

    private void measure() {
        engine.statistics()
                .ifPresent(
                        now -> {
                            int late = now.lostPictures() - lost;
                            int good = now.displayedPictures() - shown;
                            lost = now.lostPictures();
                            shown = now.displayedPictures();
                            tired = MultiLimit.overloaded(good, late);
                        });
    }

    /** Tries again after the user has asked for it. */
    void retry() {
        reconnect.reset();
        open();
    }

    private void stop() {
        reconnect.reset();
        source = 0;
        if (engine != null) engine.close();
        player.connected();
    }

    /** Makes room for a recording. */
    void giveWay() {
        stop();
        change(State.OCCUPIED);
    }

    void close() {
        closed = true;
        source = 0;
        if (engine != null) engine.release();
        engine = null;
    }
}
