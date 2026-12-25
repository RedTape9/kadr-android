package dev.kadr;

import java.net.URI;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * In-memory catalogue that writes every change through to its store. Confined to one thread.
 *
 * <p>Changes made before {@link #load} wait for the saved videos and are applied on top of them.
 */
public final class Library {
    public interface Store {
        /** Inserts or updates videos, leaving their bookmarks alone. */
        void upsert(Collection<Video> videos);

        void mark(String uri, long time, boolean set);

        void delete(String uri);
    }

    /** Learns about changes to which videos there are and how far they were watched. */
    public interface Listener {
        void added(Collection<String> uris);

        /** The video was played to its end. */
        void finished(String uri);

        void removed(String uri);

        /** The video was watched up to a time. Both times are 0 for a stream without an end. */
        default void progressed(String uri, long time, long length, boolean finished) {}
    }

    private record Entry(Video video, String key) {
        Entry(Video video) {
            this(video, video.title().toLowerCase(Locale.ROOT));
        }

        Entry with(Video changed) {
            return new Entry(changed, key);
        }
    }

    private final Store store;
    private final Map<String, Entry> items = new LinkedHashMap<>();
    private final List<Runnable> waiting = new ArrayList<>();
    private final List<Listener> listeners = new ArrayList<>();
    /** Opened without being recorded: played like others, but neither listed nor saved. */
    private final Set<String> guests = new HashSet<>();
    private boolean ready, quiet;
    private long seen;

    private Predicate<String> excluded = uri -> false, concealed = uri -> false;

    public Library(Store store) {
        this.store = store;
    }

    /** Addresses that are never taken in, whether imported, found in a folder or restored. */
    public void exclude(Predicate<String> value) {
        excluded = value;
    }

    /** Addresses that are left out of lists at the moment. They stay in the library. */
    public void conceal(Predicate<String> value) {
        concealed = value;
    }

    public void listen(Listener listener) {
        listeners.add(listener);
    }

    /** Takes over the saved videos, least recent first. */
    public void load(List<Video> saved) {
        for (Video video : saved) {
            items.put(video.uri(), new Entry(video));
            seen = Math.max(seen, video.seen());
        }
        ready = true;
        waiting.forEach(Runnable::run);
        waiting.clear();
    }

    public boolean ready() {
        return ready;
    }

    /** Runs the action now or, if the saved videos are still loading, right after that. */
    public void whenReady(Runnable action) {
        if (ready) action.run();
        else waiting.add(action);
    }

    public void add(String uri, String title) {
        addAll(Collections.singletonMap(uri, title));
    }

    /** While quiet, nothing about what is watched is recorded. */
    public void quiet(boolean value) {
        quiet = value;
    }

    /** Makes videos known that are only opened, not added on purpose. */
    public void visit(Map<String, String> titles) {
        if (!quiet) {
            addAll(titles);
            return;
        }
        whenReady(
                () ->
                        titles.forEach(
                                (uri, title) -> {
                                    if (items.containsKey(uri) || excluded.test(uri)) return;
                                    guests.add(uri);
                                    items.put(
                                            uri,
                                            new Entry(
                                                    new Video(
                                                            uri,
                                                            title,
                                                            0,
                                                            0,
                                                            false,
                                                            Collections.emptyList(),
                                                            0)));
                                }));
    }

    /** Somebody wants to keep a guest after all. */
    private void settle(String uri) {
        if (!guests.contains(uri)) return;
        String title = items.get(uri).video().title();
        items.remove(uri);
        guests.remove(uri);
        add(uri, title);
    }

    public void addAll(Map<String, String> titles) {
        whenReady(
                () -> {
                    List<Video> added = new ArrayList<>();
                    for (String uri : titles.keySet()) if (guests.remove(uri)) items.remove(uri);
                    titles.forEach(
                            (uri, title) -> {
                                if (items.containsKey(uri) || excluded.test(uri)) return;
                                Video video =
                                        new Video(
                                                uri,
                                                title,
                                                0,
                                                0,
                                                false,
                                                Collections.emptyList(),
                                                ++seen);
                                items.put(uri, new Entry(video));
                                added.add(video);
                            });
                    if (added.isEmpty()) return;
                    store.upsert(added);
                    List<String> uris =
                            added.stream().map(Video::uri).collect(Collectors.toList());
                    listeners.forEach(listener -> listener.added(uris));
                });
    }

    public Video get(String uri) {
        Entry entry = items.get(uri);
        return entry == null ? null : entry.video();
    }

    public void progress(String uri, long time, long length) {
        whenReady(
                () -> {
                    if (quiet || !items.containsKey(uri)) return;
                    settle(uri);
                    Entry entry = items.remove(uri);
                    if (entry == null) return;
                    Video v = entry.video();
                    long duration = length > 0 ? length : v.duration();
                    boolean finished = duration > 0 && time >= duration * .98;
                    long resume = finished ? 0 : Math.max(0, time);
                    Video changed = v.withProgress(resume, duration, ++seen);
                    items.put(uri, entry.with(changed));
                    store.upsert(Collections.singletonList(changed));
                    if (finished) listeners.forEach(listener -> listener.finished(uri));
                    listeners.forEach(
                            listener -> listener.progressed(uri, time, duration, finished));
                });
    }

    /** Takes over a position from elsewhere, which is not the same as watching. */
    public void resume(String uri, long time) {
        whenReady(
                () -> {
                    Entry entry = items.get(uri);
                    if (entry == null || guests.contains(uri)) return;
                    Video v = entry.video();
                    Video changed = v.withProgress(Math.max(0, time), v.duration(), v.seen());
                    if (changed.equals(v)) return;
                    items.put(uri, entry.with(changed));
                    store.upsert(Collections.singletonList(changed));
                });
    }

    /** Takes over what was watched last on another device, but nothing was watched here. */
    public void follow(String uri, long time, long length) {
        whenReady(
                () -> {
                    if (guests.contains(uri)) return;
                    Entry entry = items.remove(uri);
                    if (entry == null) return;
                    Video v = entry.video();
                    long duration = length > 0 ? length : v.duration();
                    Video changed = v.withProgress(Math.max(0, time), duration, ++seen);
                    items.put(uri, entry.with(changed));
                    store.upsert(Collections.singletonList(changed));
                });
    }

    /** Sets the length of a video that was never played. */
    public void length(String uri, long length) {
        whenReady(
                () -> {
                    Entry entry = items.get(uri);
                    if (entry == null || entry.video().duration() > 0 || length <= 0) return;
                    if (guests.contains(uri)) return;
                    Video v = entry.video();
                    Video changed = v.withProgress(v.position(), length, v.seen());
                    items.put(uri, entry.with(changed));
                    store.upsert(Collections.singletonList(changed));
                });
    }

    public void star(String uri) {
        whenReady(
                () -> {
                    settle(uri);
                    Entry entry = items.get(uri);
                    if (entry == null) return;
                    Video changed = entry.video().withFavorite(!entry.video().favorite());
                    items.put(uri, entry.with(changed));
                    store.upsert(Collections.singletonList(changed));
                });
    }

    public void mark(String uri, long time) {
        whenReady(
                () -> {
                    settle(uri);
                    Entry entry = items.get(uri);
                    if (entry == null) return;
                    TreeSet<Long> marks = new TreeSet<>(entry.video().marks());
                    boolean set = marks.add(time);
                    if (!set) marks.remove(time);
                    items.put(uri, entry.with(entry.video().withMarks(new ArrayList<>(marks))));
                    store.mark(uri, time, set);
                });
    }

    public void remove(String uri) {
        whenReady(
                () -> {
                    if (items.remove(uri) == null || guests.remove(uri)) return;
                    store.delete(uri);
                    listeners.forEach(listener -> listener.removed(uri));
                });
    }

    public void clear() {
        for (String uri : new ArrayList<>(items.keySet())) remove(uri);
    }

    /**
     * Adds videos from a backup, least recent first. What is known about a present video is only
     * completed.
     */
    public void restore(List<Video> videos) {
        whenReady(
                () -> {
                    Map<String, Video> changed = new LinkedHashMap<>();
                    List<String> added = new ArrayList<>();
                    for (Video video : videos) {
                        if (excluded.test(video.uri())) continue;
                        Entry entry = items.get(video.uri());
                        Video result =
                                entry == null
                                        ? video.withProgress(
                                                video.position(), video.duration(), ++seen)
                                        : complete(entry.video(), video);
                        if (entry != null && result.equals(entry.video())) continue;
                        if (entry == null) added.add(video.uri());
                        items.put(video.uri(), new Entry(result));
                        changed.put(video.uri(), result);
                    }
                    if (changed.isEmpty()) return;
                    store.upsert(changed.values());
                    changed.forEach(
                            (uri, video) -> {
                                for (long time : video.marks()) store.mark(uri, time, true);
                            });
                    if (!added.isEmpty()) listeners.forEach(listener -> listener.added(added));
                });
    }

    private static Video complete(Video present, Video saved) {
        TreeSet<Long> marks = new TreeSet<>(present.marks());
        marks.addAll(saved.marks());
        return present.withProgress(
                        present.position() > 0 ? present.position() : saved.position(),
                        present.duration() > 0 ? present.duration() : saved.duration(),
                        present.seen())
                .withFavorite(present.favorite() || saved.favorite())
                .withMarks(new ArrayList<>(marks));
    }

    /** Also what is concealed, for backups. */
    public List<Video> everything() {
        return list("", false, uri -> false);
    }

    public List<Video> list(String query, boolean favorites) {
        return list(query, favorites, concealed);
    }

    private List<Video> list(String query, boolean favorites, Predicate<String> left) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Video> result =
                items.values().stream()
                        .filter(e -> !guests.contains(e.video().uri()))
                        .filter(e -> !left.test(e.video().uri()))
                        .filter(e -> (!favorites || e.video().favorite()) && e.key().contains(q))
                        .map(Entry::video)
                        .collect(Collectors.toList());
        Collections.reverse(result);
        return result;
    }

    private static final Set<String> EXTENSIONS =
            new HashSet<>(
                    Arrays.asList(
                            ("mp4 mkv avi webm flv m4v mov 3gp mpg mpeg m2ts ts vob wmv ogv divx"
                                 + " asf 3g2 mts f4v rmvb mxf hevc h264 h265 m2v mpeg4 mk3d mka rm"
                                 + " dv mpegts m2t ogm qt av1 m4s")
                                    .split(" ")));

    public static boolean isVideo(String name, String mime) {
        if (mime != null && mime.startsWith("video/")) return true;
        int dot = name.lastIndexOf('.');
        return dot >= 0 && EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    public static boolean stream(String url) {
        if (!Protocols.playable(url)) return false;
        if (Protocols.multicast(url)) return true;
        try {
            URI uri = URI.create(url);
            // Without a login, because addresses in the library are not encrypted.
            return uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
