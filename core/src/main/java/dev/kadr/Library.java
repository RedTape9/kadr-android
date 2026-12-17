package dev.kadr;

import java.net.URI;
import java.util.*;
import java.util.stream.Collectors;

public final class Library {
    public interface Store {
        List<Video> read();

        void save(List<Video> items);
    }

    private final Store store;
    private final Map<String, Video> items = new LinkedHashMap<>();

    public Library(Store store) {
        this.store = store;
        for (Video item : store.read()) items.put(item.uri(), item);
    }

    private void save() {
        store.save(new ArrayList<>(items.values()));
    }

    public void add(String uri, String title) {
        addAll(Collections.singletonMap(uri, title));
    }

    public void addAll(Map<String, String> titles) {
        titles.forEach(
                (uri, title) ->
                        items.putIfAbsent(
                                uri, new Video(uri, title, 0, 0, false, Collections.emptyList())));
        save();
    }

    public Video get(String uri) {
        return items.get(uri);
    }

    public void progress(String uri, long time, long length) {
        Video v = items.remove(uri);
        if (v == null) return;
        long duration = length > 0 ? length : v.duration();
        long resume = duration > 0 && time >= duration * .98 ? 0 : Math.max(0, time);
        items.put(uri, new Video(uri, v.title(), resume, duration, v.favorite(), v.marks()));
        save();
    }

    public void star(String uri) {
        Video v = get(uri);
        items.put(
                uri,
                new Video(uri, v.title(), v.position(), v.duration(), !v.favorite(), v.marks()));
        save();
    }

    public void mark(String uri, long time) {
        Video v = get(uri);
        TreeSet<Long> marks = new TreeSet<>(v.marks());
        if (!marks.add(time)) marks.remove(time);
        items.put(
                uri,
                new Video(
                        uri,
                        v.title(),
                        v.position(),
                        v.duration(),
                        v.favorite(),
                        new ArrayList<>(marks)));
        save();
    }

    public void remove(String uri) {
        items.remove(uri);
        save();
    }

    public List<Video> list(String query, boolean favorites) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Video> result =
                items.values().stream()
                        .filter(
                                v ->
                                        (!favorites || v.favorite())
                                                && v.title().toLowerCase(Locale.ROOT).contains(q))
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
        try {
            URI uri = URI.create(url);
            return uri.getHost() != null
                    && uri.getUserInfo() == null
                    && Arrays.asList("https", "http", "rtsp")
                            .contains(uri.getScheme().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
