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

    /** Brings the entries into this order; hidden ones keep their places. */
    public void arrange(String name, List<String> order) {
        List<String> entries = saved.get(name);
        if (entries == null || !new HashSet<>(items(name)).equals(new HashSet<>(order))) return;
        Iterator<String> next = order.iterator();
        List<String> arranged =
                entries.stream()
                        .map(uri -> known.test(uri) ? next.next() : uri)
                        .collect(Collectors.toList());
        if (arranged.equals(entries)) return;
        saved.put(name, arranged);
        store.save(name, new ArrayList<>(arranged));
    }

    /** Whether the name is taken, also by a playlist whose videos are all hidden. */
    public boolean exists(String name) {
        return saved.containsKey(name.trim());
    }

    /** Replaces the entries; without any the playlist disappears. */
    public void put(String name, List<String> uris) {
        String key = name.trim();
        if (key.isEmpty()) throw new IllegalArgumentException("Empty playlist name");
        List<String> entries = new ArrayList<>(new LinkedHashSet<>(uris));
        if (entries.isEmpty()) saved.remove(key);
        else saved.put(key, entries);
        store.save(key, new ArrayList<>(entries));
    }

    /** Copies hidden entries too. */
    public void duplicate(String name, String copy) {
        put(copy, saved.getOrDefault(name, Collections.emptyList()));
    }

    /** Returns false if the new name is empty or taken. */
    public boolean rename(String name, String changed) {
        String key = changed.trim();
        if (key.equals(name)) return true;
        if (key.isEmpty() || !saved.containsKey(name) || saved.containsKey(key)) return false;
        duplicate(name, key);
        delete(name);
        return true;
    }

    public void delete(String name) {
        if (saved.remove(name) != null) store.save(name, new ArrayList<>());
    }

    /** All playlists with their hidden entries. */
    public Map<String, List<String>> all() {
        Map<String, List<String>> result = new TreeMap<>();
        saved.forEach((name, uris) -> result.put(name, new ArrayList<>(uris)));
        return result;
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
