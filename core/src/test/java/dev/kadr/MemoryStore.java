package dev.kadr;

import java.util.*;

final class MemoryStore implements Library.Store, Playlists.Store {
    final Map<String, Video> videos = new LinkedHashMap<>();
    final Map<String, List<String>> playlists = new HashMap<>();
    final List<String> writes = new ArrayList<>();

    Library open() {
        Library library = new Library(this);
        library.load(contents());
        return library;
    }

    List<Video> contents() {
        return videos.values().stream().sorted(Comparator.comparingLong(Video::seen)).toList();
    }

    public void upsert(Collection<Video> changed) {
        writes.add("upsert " + changed.stream().map(Video::uri).toList());
        for (Video video : changed) {
            Video old = videos.get(video.uri());
            videos.put(video.uri(), video.withMarks(old == null ? List.of() : old.marks()));
        }
    }

    public void mark(String uri, long time, boolean set) {
        writes.add((set ? "mark " : "unmark ") + uri + " " + time);
        Video video = videos.get(uri);
        TreeSet<Long> marks = new TreeSet<>(video.marks());
        if (set) marks.add(time);
        else marks.remove(time);
        videos.put(uri, video.withMarks(new ArrayList<>(marks)));
    }

    public void delete(String uri) {
        writes.add("delete " + uri);
        videos.remove(uri);
    }

    public void save(String name, List<String> uris) {
        writes.add("save " + name + " " + uris);
        if (uris.isEmpty()) playlists.remove(name);
        else playlists.put(name, List.copyOf(uris));
    }
}
