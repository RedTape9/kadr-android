package dev.kadr;

import android.content.Context;
import android.os.Handler;
import android.os.SystemClock;

import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Several channels at once. Belongs to the {@link PlaybackService}, which also asks for the audio
 * focus and passes on what happens to it.
 */
final class MultiPlayer {
    private static final long SECOND = 1000;

    /** Small pictures do not need more lines, and most devices could not decode them. */
    private static final int LINES = 720;

    private final Context context;
    private final Kadr app;
    private final VideoEngine.Factory engines;
    private final BooleanSupplier audio;
    private final Handler handler;
    private final AudioFocus focus = new AudioFocus();
    private final List<MultiTile> tiles = new ArrayList<>();
    private MultiTile selected;
    private boolean paused, closed;
    private final int most;
    Runnable listener = () -> {};

    /**
     * @param audio asks for the audio focus
     */
    MultiPlayer(
            Context context, VideoEngine.Factory engines, BooleanSupplier audio, Handler handler) {
        this.context = context;
        app = (Kadr) context.getApplicationContext();
        this.engines = engines;
        this.audio = audio;
        this.handler = handler;
        most = app.pictures.applyAsInt(context);
        paused = !audio.getAsBoolean();
        handler.postDelayed(tick, SECOND);
    }

    private final Runnable tick =
            new Runnable() {
                public void run() {
                    for (MultiTile each : List.copyOf(tiles)) each.tick(SystemClock.elapsedRealtime());
                    listener.run();
                    handler.postDelayed(this, SECOND);
                }
            };

    /** How many pictures this device can show. */
    int most() {
        return most;
    }

    List<MultiTile> tiles() {
        return List.copyOf(tiles);
    }

    MultiTile selected() {
        return selected;
    }

    boolean paused() {
        return paused;
    }

    int quality() {
        int limit = app.settings.get(IptvPreferences.LIMIT);
        return limit == 0 ? LINES : Math.min(limit, LINES);
    }

    VideoEngine create(MultiTile tile) {
        return engines.create(context, tile);
    }

    void changed() {
        listener.run();
    }

    /**
     * @return false if the device cannot show another one or it is there already
     */
    boolean add(IptvEntry channel) {
        if (tiles.size() >= most) return false;
        for (MultiTile each : tiles)
            if (each.channel.source() == channel.source()
                    && each.channel.key().equals(channel.key())) return false;
        MultiTile tile = new MultiTile(this, app.iptv, channel);
        tiles.add(tile);
        if (selected == null) select(tile);
        tile.open();
        return true;
    }

    /** Puts another channel where this one was. */
    void replace(MultiTile old, IptvEntry channel) {
        int place = tiles.indexOf(old);
        if (place < 0) return;
        boolean heard = old == selected;
        old.close();
        MultiTile next = new MultiTile(this, app.iptv, channel);
        tiles.set(place, next);
        if (heard) select(next);
        connected();
        next.open();
    }

    void remove(MultiTile tile) {
        tile.close();
        tiles.remove(tile);
        if (tile == selected) {
            selected = null;
            if (!tiles.isEmpty()) select(tiles.get(0));
        }
        connected();
        // There may be a free connection now.
        for (MultiTile each : tiles())
            if (each.state() == MultiTile.State.OCCUPIED) each.retry();
        changed();
    }

    void clear() {
        for (MultiTile each : tiles) each.close();
        tiles.clear();
        selected = null;
        connected();
        changed();
    }

    /** The sound belongs to one picture. */
    void select(MultiTile tile) {
        selected = tile;
        for (MultiTile each : tiles) each.audible(each == tile, focus.ducked());
        changed();
    }

    void swap(MultiTile a, MultiTile b) {
        Collections.swap(tiles, tiles.indexOf(a), tiles.indexOf(b));
        changed();
    }

    void toggle() {
        focus.clear();
        if (paused && !audio.getAsBoolean()) return;
        hold(!paused);
    }

    void pause() {
        focus.clear();
        if (!paused) hold(true);
    }

    boolean closed() {
        return closed;
    }

    private void hold(boolean on) {
        paused = on;
        for (MultiTile each : tiles) {
            if (each.state() != MultiTile.State.PLAYING) continue;
            if (on) each.engine().pause();
            else each.engine().play();
        }
        changed();
    }

    void focus(AudioFocus.Change change) {
        AudioFocus.Action action = focus.change(change, !paused);
        if (action == AudioFocus.Action.PAUSE) hold(true);
        if (action == AudioFocus.Action.RESUME) hold(false);
        if (selected != null) selected.audible(true, focus.ducked());
    }

    /**
     * Whether a source has a connection left.
     *
     * @param limit 0 if unknown
     */
    boolean room(MultiTile wanting, long source, int limit) {
        if (limit <= 0) return true;
        int used = app.recordings.recording(source);
        for (MultiTile each : tiles) if (each != wanting && each.source() == source) used++;
        return used < limit;
    }

    /** Recordings have to know about the connections used here. */
    void connected() {
        List<Long> sources = new ArrayList<>();
        for (MultiTile each : tiles) if (each.source() != 0) sources.add(each.source());
        app.recordings.watching(sources);
    }

    /** Gives a connection to a recording, but keeps the channel that is heard if possible. */
    void yieldTo(Recording recording) {
        MultiTile last = null;
        for (MultiTile each : tiles)
            if (each.source() == recording.source() && (last == null || each != selected))
                last = each;
        if (last != null) last.giveWay();
    }

    void close() {
        if (closed) return;
        closed = true;
        handler.removeCallbacks(tick);
        clear();
    }
}
