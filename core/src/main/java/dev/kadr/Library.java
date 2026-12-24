package dev.kadr;

import java.net.URI;
import java.util.*;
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
    private boolean ready;
    private long seen;

    public Library(Store store) {
        this.store = store;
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

    public void addAll(Map<String, String> titles) {
        whenReady(
                () -> {
                    List<Video> added = new ArrayList<>();
                    titles.forEach(
                            (uri, title) -> {
                                if (items.containsKey(uri)) return;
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
                    if (!added.isEmpty()) store.upsert(added);
                });
    }

    public Video get(String uri) {
        Entry entry = items.get(uri);
        return entry == null ? null : entry.video();
    }

    public void progress(String uri, long time, long length) {
        whenReady(
                () -> {
                    Entry entry = items.remove(uri);
                    if (entry == null) return;
                    Video v = entry.video();
                    long duration = length > 0 ? length : v.duration();
                    long resume = duration > 0 && time >= duration * .98 ? 0 : Math.max(0, time);
                    Video changed = v.withProgress(resume, duration, ++seen);
                    items.put(uri, entry.with(changed));
                    store.upsert(Collections.singletonList(changed));
                });
    }

    public void star(String uri) {
        whenReady(
                () -> {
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
                    if (items.remove(uri) != null) store.delete(uri);
                });
    }

    public List<Video> list(String query, boolean favorites) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Video> result =
                items.values().stream()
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
