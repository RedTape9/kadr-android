package dev.kadr;

import android.content.Context;

import java.lang.reflect.*;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Gives streams from an archive a timeline. Servers often send them without length, and the
 * engine cannot move in them; then the address of another moment is opened instead. To the rest of
 * the app this looks like an ordinary video, because it stands between the app and the engine.
 *
 * <p>Everything else goes through a proxy to the engine, so this does not have to change with it.
 */
final class Timeshift implements InvocationHandler, MediaEngine.Listener {
    /** Streams that end earlier are not opened again, because something is wrong with them. */
    private static final long WORKING = 30_000;

    private static final long NEARLY = 60_000;

    /**
     * @param uri under which the player knows the programme
     * @param length in milliseconds
     * @param precision of the moments the server accepts, in milliseconds
     * @param address of the stream that starts so many milliseconds after the beginning
     * @param available how much there is already of a programme that is still running
     */
    record Window(
            String uri,
            long length,
            long precision,
            LongFunction<String> address,
            LongSupplier available) {}

    private final MediaEngine.Listener listener;
    private VideoEngine engine;
    private Window window;
    private MediaOptions options;
    private String relayed;
    private Supplier<String> relay;
    private String waiting;
    private long start;
    // Where the open stream begins within the window.
    private long base;
    private boolean open;

    private Timeshift(MediaEngine.Listener listener) {
        this.listener = listener;
    }

    /** The engine for the app, and how to control it. */
    record Shifted(VideoEngine engine, Timeshift timeshift) {}

    static Shifted create(
            VideoEngine.Factory factory, Context context, MediaEngine.Listener listener) {
        Timeshift shift = new Timeshift(listener);
        shift.engine = factory.create(context, shift);
        VideoEngine seen =
                (VideoEngine)
                        Proxy.newProxyInstance(
                                Timeshift.class.getClassLoader(),
                                new Class<?>[] {VideoEngine.class},
                                shift);
        return new Shifted(seen, shift);
    }

    /** Applies as long as the address of the window is played. Null plays everything as it is. */
    void show(Window value) {
        window = value;
        open = false;
        waiting = null;
    }

    /**
     * Plays something else whenever this address is opened. The stream has no length then.
     *
     * @param uri null to play everything as it is
     */
    void relay(String uri, Supplier<String> address) {
        relayed = uri;
        relay = address;
    }

    /** Lets the next playback of an address start later. */
    void startAt(String uri, long position) {
        waiting = uri;
        start = position;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
        switch (method.getName()) {
            case "load" -> {
                load((String) arguments[0], (long) arguments[1], (MediaOptions) arguments[2]);
                return null;
            }
            case "seek" -> {
                seek((long) arguments[0]);
                return null;
            }
            case "position" -> {
                return position();
            }
            case "duration" -> {
                return open ? Math.max(window.length(), position()) : engine.duration();
            }
            case "seekable" -> {
                return open || engine.seekable();
            }
            default -> {
                try {
                    return method.invoke(engine, arguments);
                } catch (InvocationTargetException failure) {
                    throw failure.getCause();
                }
            }
        }
    }

    private void load(String uri, long offset, MediaOptions wanted) {
        long from = offset == 0 && uri.equals(waiting) ? start : offset;
        waiting = null;
        options = wanted;
        open = window != null && uri.equals(window.uri());
        if (open) open(from);
        else if (uri.equals(relayed)) engine.load(relay.get(), 0, wanted);
        else engine.load(uri, from, wanted);
    }

    private void open(long from) {
        long last = Math.max(0, window.available().getAsLong() - window.precision());
        base = Math.max(0, Math.min(last, from)) / window.precision() * window.precision();
        engine.load(window.address().apply(base), 0, options);
    }

    private long position() {
        long inside = engine.position();
        return open ? base + Math.max(0, inside) : inside;
    }

    private void seek(long wanted) {
        if (!open) {
            engine.seek(wanted);
            return;
        }
        long inside = wanted - base;
        if (engine.seekable() && inside >= 0 && inside < engine.duration()) {
            engine.seek(inside);
            return;
        }
        // Rounding down would never get ahead with small steps.
        boolean ahead = wanted > position();
        open(ahead ? wanted + window.precision() - 1 : wanted);
    }

    /** Archives of a running programme end where it was when they were opened. */
    @Override
    public void ended() {
        long inside = engine.position();
        long reached = position();
        boolean more =
                open
                        && inside >= WORKING
                        && reached + NEARLY
                                < Math.min(window.length(), window.available().getAsLong());
        if (more) open(reached);
        else listener.ended();
    }

    @Override
    public void playing() {
        listener.playing();
    }

    @Override
    public void paused() {
        listener.paused();
    }

    @Override
    public void failed(Failure cause) {
        listener.failed(cause);
    }

    @Override
    public void recording(String file) {
        listener.recording(file);
    }
}
