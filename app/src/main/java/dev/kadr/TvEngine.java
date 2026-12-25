package dev.kadr;

import android.content.Context;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Supplier;

/**
 * Lets televisions play instead of the engine. To the rest of the app they are devices like those
 * the engine finds by itself, with less that can be set.
 */
final class TvEngine implements InvocationHandler, MediaEngine.Listener {
    private final Context context;
    private final MediaEngine.Listener listener;
    private final TvFinder finder;
    private final Supplier<String> title;
    private VideoEngine engine;
    private Renderer chosen;
    /** Null while the engine itself plays. */
    private TvPlayback playback;
    private Renderer used;

    private TvEngine(
            Context context, MediaEngine.Listener listener, TvFinder finder, Supplier<String> title) {
        this.context = context;
        this.listener = listener;
        this.finder = finder;
        this.title = title;
    }

    /**
     * @param title of what is playing, shown by the television
     */
    static VideoEngine.Factory over(
            VideoEngine.Factory factory, TvFinder.Factory finders, Supplier<String> title) {
        return (context, listener) -> {
            TvEngine result = new TvEngine(context, listener, finders.create(context), title);
            result.engine = factory.create(context, result);
            return (VideoEngine)
                    Proxy.newProxyInstance(
                            TvEngine.class.getClassLoader(),
                            new Class<?>[] {VideoEngine.class},
                            result);
        };
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] values) throws Throwable {
        switch (method.getName()) {
            case "findRenderers" -> {
                if ((boolean) values[0]) finder.start();
                else finder.stop();
            }
            case "renderers" -> {
                Set<Renderer> all = new LinkedHashSet<>(engine.renderers());
                all.addAll(finder.found());
                return new ArrayList<>(all);
            }
            case "renderer" -> {
                if (values == null) return chosen != null ? chosen : engine.renderer();
                choose((Renderer) values[0]);
                return null;
            }
            case "load" -> {
                if (load((String) values[0], (long) values[1], (MediaOptions) values[2])) return null;
            }
            case "release" -> {
                finder.stop();
                leave();
            }
            default -> {
                if (playback != null) {
                    Object[] answer = remote(method.getName(), values);
                    if (answer != null) return answer[0];
                }
            }
        }
        try {
            return method.invoke(engine, values);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }

    private void choose(Renderer value) {
        chosen = finder.get(value) == null ? null : value;
        engine.renderer(chosen == null ? value : null);
    }

    /** Returns false if the engine has to do it. */
    private boolean load(String address, long offset, MediaOptions options) {
        if (!Objects.equals(chosen, used)) leave();
        if (chosen == null) return false;
        engine.unload();
        if (playback == null) playback = new TvPlayback(context, finder.get(chosen), listener);
        used = chosen;
        playback.load(address, offset, options, title.get());
        return true;
    }

    private void leave() {
        if (playback != null) playback.close();
        playback = null;
        used = null;
    }

    /** The answer in an array, or null for everything the television has no part in. */
    private Object[] remote(String name, Object[] values) {
        Object answer = null;
        switch (name) {
            case "play" -> playback.play();
            case "pause" -> playback.pause();
            case "seek" -> playback.seek((long) values[0]);
            case "playing" -> answer = playback.playing();
            case "position" -> answer = playback.position();
            case "duration" -> answer = playback.duration();
            case "seekable" -> answer = playback.duration() > 0;
            case "speed" -> {
                if (values != null) return null;
                answer = 1f;
            }
            case "buffered" -> answer = 100;
            case "capabilities" -> answer = EnumSet.of(MediaEngine.Capability.RENDERER);
            case "remoteVolume" -> {
                if (values == null) answer = playback.volume();
                else playback.volume((int) values[0]);
            }
            default -> {
                return null;
            }
        }
        return new Object[] {answer};
    }

    // What the engine says while it is not in charge is about the video before.

    @Override
    public void playing() {
        if (playback == null) listener.playing();
    }

    @Override
    public void paused() {
        if (playback == null) listener.paused();
    }

    @Override
    public void ended() {
        if (playback == null) listener.ended();
    }

    @Override
    public void failed(Failure cause) {
        if (playback == null) listener.failed(cause);
    }

    @Override
    public void recording(String file) {
        listener.recording(file);
    }
}
