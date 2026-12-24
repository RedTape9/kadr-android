package dev.kadr;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public final class Playlists {
    public interface Store {
        /** Replaces the playlist; an empty list removes it. */
        void save(String name, List<String> uris);
    }

    private final Store store;
    private final Predicate<String> known;
    private final Map<String, List<String>> saved = new HashMap<>();

    /**
     * @param known hides entries whose video is not in the library, without dropping them
     */
    public Playlists(Store store, Predicate<String> known) {
        this.store = store;
        this.known = known;
    }

    public void load(Map<String, List<String>> playlists) {
        playlists.forEach((name, uris) -> saved.put(name, new ArrayList<>(uris)));
    }

    public void add(String name, String uri) {
        String key = name.trim();
        if (key.isEmpty()) throw new IllegalArgumentException("Empty playlist name");
        List<String> entries = saved.computeIfAbsent(key, unused -> new ArrayList<>());
        if (entries.contains(uri)) return;
        entries.add(uri);
        store.save(key, new ArrayList<>(entries));
    }

    public void remove(String name, String uri) {
        List<String> entries = saved.get(name);
        if (entries == null || !entries.remove(uri)) return;
        if (entries.isEmpty()) saved.remove(name);
        store.save(name, new ArrayList<>(entries));
    }

    public void forget(String uri) {
        for (String name : new ArrayList<>(saved.keySet())) remove(name, uri);
    }

    public List<String> names() {
        return saved.keySet().stream()
                .filter(name -> saved.get(name).stream().anyMatch(known))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(Collectors.toList());
    }

    public List<String> items(String name) {
        return saved.getOrDefault(name, Collections.emptyList()).stream()
                .filter(known)
                .collect(Collectors.toList());
    }
}
