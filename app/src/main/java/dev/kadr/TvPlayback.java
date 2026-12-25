package dev.kadr;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;
import dev.kadr.sources.SourceException.Reason;

import java.util.concurrent.*;

/**
 * One television that plays for this device. It tells nothing by itself, so it is asked every
 * second. Main thread only; everything slow happens in the background, in order.
 */
final class TvPlayback {
    private static final long EVERY = 1000, OPENING = 20_000, NEARLY = 10_000;
    private static final int LOST = 4;

    private interface Command {
        void run(Task task) throws SourceException;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Workers.single();
    private final Context context;
    private final Television television;
    private final MediaEngine.Listener listener;
    private final WifiManager.WifiLock wifi;
    // Only used by the worker.
    private Relay relay;
    private Task task = new Task();
    private boolean open, started, playing, asking;
    private long offset, position, measured, duration, opened;
    private int silent, stopped, volume = -1;

    TvPlayback(Context context, Television television, MediaEngine.Listener listener) {
        this.context = context;
        this.television = television;
        this.listener = listener;
        wifi =
                context.getApplicationContext()
                        .getSystemService(WifiManager.class)
                        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Kadr:Television");
        wifi.setReferenceCounted(false);
    }

    void load(String address, long start, MediaOptions options, String title) {
        forget();
        Task current = task = new Task();
        open = true;
        offset = start;
        opened = SystemClock.elapsedRealtime();
        wifi.acquire();
        worker.execute(
                () -> {
                    try {
                        TvContent video = TvContent.of(context, address, options, current);
                        String type = television.type(video.type(), current);
                        if (relay == null) relay = television.relay();
                        String name = video.name().isEmpty() ? "video" : video.name();
                        String there =
                                relay.publish(new TypedContent(video.content(), type), name);
                        current.check();
                        television.open(there, type, title, current);
                        int level = volume(current);
                        main.post(
                                () -> {
                                    if (current != task) return;
                                    volume = level;
                                    main.postDelayed(poll, EVERY / 4);
                                });
                    } catch (SourceException failure) {
                        main.post(() -> failed(current, cause(failure)));
                    } catch (java.io.IOException | RuntimeException failure) {
                        main.post(() -> failed(current, Failure.REMOTE_LOST));
                    }
                });
    }

    private int volume(Task current) {
        try {
            return television.volume(current);
        } catch (SourceException unknown) {
            return -1;
        }
    }

    private static Failure cause(SourceException failure) {
        return switch (failure.reason()) {
            case NOT_FOUND -> Failure.NOT_FOUND;
            case UNAUTHORIZED, UNTRUSTED -> Failure.DENIED;
            case WRONG_FORMAT, UNSUPPORTED -> Failure.REMOTE_FORMAT;
            default -> Failure.REMOTE_LOST;
        };
    }

    private void failed(Task current, Failure cause) {
        if (current != task || !open) return;
        forget();
        listener.failed(cause);
    }

    /** The video is over here; the television may still show it. */
    private void forget() {
        task.cancel();
        main.removeCallbacksAndMessages(null);
        open = started = playing = asking = false;
        position = duration = 0;
        silent = stopped = 0;
        if (wifi.isHeld()) wifi.release();
    }

    /** Gives the television back. */
    void close() {
        boolean showing = open;
        forget();
        worker.execute(
                () -> {
                    try {
                        if (showing) television.stop(new Task());
                    } catch (SourceException gone) {
                        // Then it shows nothing anyway.
                    }
                    if (relay != null) relay.close();
                });
        worker.shutdown();
    }

    private final Runnable poll =
            new Runnable() {
                public void run() {
                    main.postDelayed(this, EVERY);
                    // A slow device must not collect questions.
                    if (asking) return;
                    asking = true;
                    Task current = task;
                    worker.execute(
                            () -> {
                                Television.Status status = null;
                                try {
                                    status = television.status(current);
                                } catch (SourceException silent) {
                                    /* Counted below. */
                                }
                                Television.Status result = status;
                                main.post(
                                        () -> {
                                            if (current != task || !open) return;
                                            asking = false;
                                            if (result == null) unanswered();
                                            else answered(result);
                                        });
                            });
                }
            };

    private void unanswered() {
        if (++silent >= LOST) failed(task, Failure.REMOTE_LOST);
    }

    private void answered(Television.Status status) {
        silent = 0;
        long before = position();
        if (status.state() == Television.State.STOPPED) {
            stopped(before);
            return;
        }
        stopped = 0;
        if (status.duration() > 0) duration = status.duration();
        if (status.state() == Television.State.LOADING) {
            hold(before);
            return;
        }
        boolean plays = status.state() == Television.State.PLAYING;
        // Most devices refuse to jump before they play.
        if (!started && plays && offset > 0) {
            long target = offset;
            offset = 0;
            started = true;
            jump(target);
            playing = true;
            listener.playing();
            return;
        }
        measure(status.position());
        boolean changed = plays != playing || plays && !started;
        started |= plays;
        playing = plays;
        if (!changed) return;
        if (plays) listener.playing();
        else listener.paused();
    }

    private void stopped(long before) {
        if (!started) {
            if (SystemClock.elapsedRealtime() - opened > OPENING) failed(task, Failure.REMOTE_FORMAT);
            return;
        }
        // Some devices stop for a moment when they jump.
        if (++stopped < 2) return;
        if (duration > 0 && before >= duration - NEARLY) {
            hold(duration);
            listener.ended();
        } else failed(task, Failure.REMOTE_LOST);
    }

    private void measure(long value) {
        position = value;
        measured = SystemClock.elapsedRealtime();
    }

    private void hold(long value) {
        measure(value);
        playing = false;
    }

    private void command(Command command, Runnable done) {
        if (!open) return;
        Task current = task;
        worker.execute(
                () -> {
                    try {
                        command.run(current);
                        main.post(
                                () -> {
                                    if (current == task && open) done.run();
                                });
                    } catch (SourceException refused) {
                        // The next answer tells what the device really does.
                    }
                });
    }

    void play() {
        command(television::play, () -> {});
    }

    void pause() {
        command(
                television::pause,
                () -> {
                    hold(position());
                    listener.paused();
                });
    }

    void seek(long value) {
        if (!started) offset = value;
        else jump(value);
    }

    private void jump(long value) {
        measure(value);
        command(current -> television.seek(value, current), () -> measure(value));
    }

    boolean playing() {
        return open && playing;
    }

    /** -1 until the television has started. */
    long position() {
        if (!open || !started) return -1;
        long now = position + (playing ? SystemClock.elapsedRealtime() - measured : 0);
        return duration > 0 ? Math.min(duration, now) : now;
    }

    long duration() {
        return open ? duration : 0;
    }

    /** In percent, or -1 if it can only be set there. */
    int volume() {
        return open ? volume : -1;
    }

    void volume(int percent) {
        if (volume < 0) return;
        int level = volume = Math.max(0, Math.min(100, percent));
        command(current -> television.volume(level, current), () -> {});
    }
}
