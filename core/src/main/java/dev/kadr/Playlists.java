package dev.kadr;

import java.util.*;

public final class Playlists {
    private final Map<String, List<String>> saved;

    public Playlists(Map<String, List<String>> saved) {
        this.saved = saved;
    }

    public void add(String name, String uri) {
        String key = name.trim();
        if (key.isEmpty()) throw new IllegalArgumentException("Empty playlist name");
        List<String> entries = saved.computeIfAbsent(key, unused -> new ArrayList<>());
        if (!entries.contains(uri)) entries.add(uri);
    }

    public void remove(String name, String uri) {
        List<String> entries = saved.get(name);
        if (entries == null) return;
        entries.remove(uri);
        if (entries.isEmpty()) saved.remove(name);
    }

    public void forget(String uri) {
        for (String name : names()) remove(name, uri);
    }

    public List<String> names() {
        List<String> result = new ArrayList<>(saved.keySet());
        result.sort(String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    public List<String> items(String name) {
        return new ArrayList<>(saved.getOrDefault(name, Collections.emptyList()));
    }
}
